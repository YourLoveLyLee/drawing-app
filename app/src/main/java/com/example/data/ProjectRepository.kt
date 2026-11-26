package com.example.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.engine.CanvasLayer
import com.example.engine.LayerBlendMode
import com.example.engine.LayerCompositor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

enum class ExportFormat(val label: String, val extension: String, val mimeType: String) {
    PNG_TRANSPARENT("PNG (Transparent)", "png", "image/png"),
    PNG_SOLID("PNG (Solid)", "png", "image/png"),
    JPEG_HIGH("JPEG (95%)", "jpg", "image/jpeg")
}

data class LoadedProject(
    val project: ProjectEntity,
    val layers: List<CanvasLayer>
)

class ProjectRepository(
    private val context: Context,
    private val dao: ProjectDao
) {
    val allProjects: Flow<List<ProjectWithLayers>> = dao.observeAllProjects()

    private fun projectDir(projectId: Long): File =
        File(context.filesDir, "projects/tape_$projectId").apply { mkdirs() }

    suspend fun createProject(
        title: String,
        width: Int,
        height: Int,
        backgroundColor: Int,
        importedBitmap: Bitmap? = null
    ): Long = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val safeW = width.coerceIn(64, 2400)
        val safeH = height.coerceIn(64, 2400)
        val projectId = dao.insertProject(
            ProjectEntity(
                title = title.ifBlank { "TAPE // ${(now % 1000).toString().padStart(3, '0')}" },
                width = safeW,
                height = safeH,
                backgroundColor = backgroundColor,
                createdAt = now,
                updatedAt = now
            )
        )

        val dir = projectDir(projectId)
        val layers = mutableListOf<CanvasLayer>()

        // Layer 1: Base drawing layer (or imported photo)
        val layer1Bmp = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
        if (importedBitmap != null) {
            val canvas = Canvas(layer1Bmp)
            val scaled = scaleToFitCenter(importedBitmap, safeW, safeH)
            val left = (safeW - scaled.width) * 0.5f
            val top = (safeH - scaled.height) * 0.5f
            canvas.drawBitmap(scaled, left, top, null)
            if (scaled !== importedBitmap) scaled.recycle()
        }
        layers.add(
            CanvasLayer(
                id = 1L,
                name = if (importedBitmap != null) "Imported Layer" else "Sketch Layer",
                bitmap = layer1Bmp
            )
        )

        if (importedBitmap != null) {
            // Add an empty ink layer on top ready for drawing over the photo
            layers.add(
                CanvasLayer(
                    id = 2L,
                    name = "Ink Layer",
                    bitmap = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
                )
            )
        }

        val compositor = LayerCompositor()
        val thumbBmp = compositor.createThumbnail(layers, safeW, safeH, backgroundColor)
        compositor.release()

        val thumbFile = File(dir, "thumb.png")
        writePng(thumbBmp, thumbFile)
        thumbBmp.recycle()

        val layerEntities = layers.mapIndexed { index, layer ->
            val file = File(dir, "layer_${layer.id}.png")
            writePng(layer.bitmap, file)
            layer.bitmap.recycle()
            LayerEntity(
                projectId = projectId,
                name = layer.name,
                orderIndex = index,
                opacity = layer.opacity,
                blendModeName = layer.blendMode.name,
                isVisible = layer.isVisible,
                isLocked = layer.isLocked,
                isAlphaLocked = layer.isAlphaLocked,
                isClipped = layer.isClipped,
                isReference = layer.isReference,
                filePath = file.absolutePath
            )
        }

        dao.replaceProjectLayers(
            ProjectEntity(
                id = projectId,
                title = title.ifBlank { "TAPE // ${(now % 1000).toString().padStart(3, '0')}" },
                width = safeW,
                height = safeH,
                backgroundColor = backgroundColor,
                createdAt = now,
                updatedAt = now,
                thumbnailPath = thumbFile.absolutePath
            ),
            layerEntities
        )
        projectId
    }

    suspend fun loadProject(projectId: Long): LoadedProject? = withContext(Dispatchers.IO) {
        val data = dao.getProjectWithLayers(projectId) ?: return@withContext null
        val project = data.project
        val sortedEntities = data.layers.sortedBy { it.orderIndex }

        val canvasLayers = sortedEntities.mapIndexed { idx, entity ->
            val bmp = decodeMutableLayerBitmap(entity.filePath, project.width, project.height)
            val blend = runCatching { LayerBlendMode.valueOf(entity.blendModeName) }
                .getOrDefault(LayerBlendMode.NORMAL)
            CanvasLayer(
                id = if (entity.id > 0L) entity.id else (idx + 1).toLong(),
                name = entity.name,
                bitmap = bmp,
                opacity = entity.opacity.coerceIn(0f, 1f),
                blendMode = blend,
                isVisible = entity.isVisible,
                isLocked = entity.isLocked,
                isAlphaLocked = entity.isAlphaLocked,
                isClipped = entity.isClipped,
                isReference = entity.isReference
            )
        }.ifEmpty {
            listOf(
                CanvasLayer(
                    id = 1L,
                    name = "Layer 1",
                    bitmap = Bitmap.createBitmap(project.width, project.height, Bitmap.Config.ARGB_8888)
                )
            )
        }
        LoadedProject(project, canvasLayers)
    }

    suspend fun saveProjectState(
        project: ProjectEntity,
        layers: List<CanvasLayer>,
        thumbnailBitmap: Bitmap
    ) = withContext(Dispatchers.IO) {
        val dir = projectDir(project.id)
        val thumbFile = File(dir, "thumb.png")
        writePng(thumbnailBitmap, thumbFile)

        val validPaths = mutableSetOf<String>()
        val entities = layers.mapIndexed { index, layer ->
            val layerFile = File(dir, "layer_${layer.id}.png")
            validPaths.add(layerFile.absolutePath)
            // Copy pixels safely before writing in case UI thread is idle
            writePng(layer.bitmap, layerFile)
            LayerEntity(
                projectId = project.id,
                name = layer.name,
                orderIndex = index,
                opacity = layer.opacity,
                blendModeName = layer.blendMode.name,
                isVisible = layer.isVisible,
                isLocked = layer.isLocked,
                isAlphaLocked = layer.isAlphaLocked,
                isClipped = layer.isClipped,
                isReference = layer.isReference,
                filePath = layerFile.absolutePath
            )
        }

        // Remove stale layer PNGs
        dir.listFiles()?.forEach { f ->
            if (f.name.startsWith("layer_") && f.absolutePath !in validPaths) {
                f.delete()
            }
        }

        dao.replaceProjectLayers(
            project.copy(
                updatedAt = System.currentTimeMillis(),
                thumbnailPath = thumbFile.absolutePath
            ),
            entities
        )
    }

    suspend fun renameProject(projectId: Long, newTitle: String) = withContext(Dispatchers.IO) {
        if (newTitle.isNotBlank()) {
            dao.renameProject(projectId, newTitle.trim(), System.currentTimeMillis())
        }
    }

    suspend fun duplicateProject(projectId: Long): Long? = withContext(Dispatchers.IO) {
        val loaded = loadProject(projectId) ?: return@withContext null
        val orig = loaded.project
        val now = System.currentTimeMillis()
        val newId = dao.insertProject(
            orig.copy(
                id = 0L,
                title = "${orig.title} (COPY)",
                createdAt = now,
                updatedAt = now,
                thumbnailPath = ""
            )
        )
        val dir = projectDir(newId)
        val thumbSrc = File(orig.thumbnailPath)
        val thumbDst = File(dir, "thumb.png")
        if (thumbSrc.exists()) thumbSrc.copyTo(thumbDst, overwrite = true)

        val newLayers = loaded.layers.mapIndexed { idx, layer ->
            val file = File(dir, "layer_${layer.id}.png")
            writePng(layer.bitmap, file)
            layer.bitmap.recycle()
            LayerEntity(
                projectId = newId,
                name = layer.name,
                orderIndex = idx,
                opacity = layer.opacity,
                blendModeName = layer.blendMode.name,
                isVisible = layer.isVisible,
                isLocked = layer.isLocked,
                isAlphaLocked = layer.isAlphaLocked,
                isClipped = layer.isClipped,
                isReference = layer.isReference,
                filePath = file.absolutePath
            )
        }
        dao.replaceProjectLayers(
            orig.copy(
                id = newId,
                title = "${orig.title} (COPY)",
                createdAt = now,
                updatedAt = now,
                thumbnailPath = thumbDst.absolutePath
            ),
            newLayers
        )
        newId
    }

    suspend fun deleteProject(projectId: Long) = withContext(Dispatchers.IO) {
        dao.deleteProjectById(projectId)
        projectDir(projectId).deleteRecursively()
    }

    suspend fun decodeBitmapFromUri(uri: Uri, maxDim: Int = 2048): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.isMutableRequired = true
                    val w = info.size.width
                    val h = info.size.height
                    if (w > maxDim || h > maxDim) {
                        val scale = maxDim.toFloat() / maxOf(w, h)
                        decoder.setTargetSize(
                            (w * scale).toInt().coerceAtLeast(1),
                            (h * scale).toInt().coerceAtLeast(1)
                        )
                    }
                }
            } else {
                val optsBounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, optsBounds)
                }
                var sample = 1
                while (optsBounds.outWidth / sample > maxDim || optsBounds.outHeight / sample > maxDim) {
                    sample *= 2
                }
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inMutable = true
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, opts)
                }
            }
        }.getOrNull()
    }

    suspend fun exportToGallery(
        bitmap: Bitmap,
        title: String,
        format: ExportFormat
    ): Uri? = withContext(Dispatchers.IO) {
        val cleanName = title.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "cassette_ink" }
        val fileName = "${cleanName}_${System.currentTimeMillis()}.${format.extension}"

        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, format.mimeType)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/CassetteInk")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }

        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return@withContext null

        val success = runCatching {
            resolver.openOutputStream(uri)?.use { out ->
                val compressFormat = if (format == ExportFormat.JPEG_HIGH) {
                    Bitmap.CompressFormat.JPEG
                } else {
                    Bitmap.CompressFormat.PNG
                }
                val quality = if (format == ExportFormat.JPEG_HIGH) 95 else 100
                bitmap.compress(compressFormat, quality, out)
            } ?: false
        }.getOrDefault(false)

        if (!success) {
            resolver.delete(uri, null, null)
            return@withContext null
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }
        uri
    }

    suspend fun writeBitmapToUri(
        uri: Uri,
        bitmap: Bitmap,
        format: ExportFormat
    ): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                val compressFormat = if (format == ExportFormat.JPEG_HIGH) {
                    Bitmap.CompressFormat.JPEG
                } else {
                    Bitmap.CompressFormat.PNG
                }
                val quality = if (format == ExportFormat.JPEG_HIGH) 95 else 100
                bitmap.compress(compressFormat, quality, out)
            } ?: false
        }.getOrDefault(false)
    }

    suspend fun createShareUri(
        bitmap: Bitmap,
        title: String,
        format: ExportFormat
    ): Uri? = withContext(Dispatchers.IO) {
        runCatching {
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val cleanName = title.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "cassette_ink" }
            val file = File(exportDir, "${cleanName}_share.${format.extension}")
            FileOutputStream(file).use { out ->
                val compressFormat = if (format == ExportFormat.JPEG_HIGH) {
                    Bitmap.CompressFormat.JPEG
                } else {
                    Bitmap.CompressFormat.PNG
                }
                val quality = if (format == ExportFormat.JPEG_HIGH) 95 else 100
                bitmap.compress(compressFormat, quality, out)
            }
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.getOrNull()
    }

    private fun decodeMutableLayerBitmap(path: String, width: Int, height: Int): Bitmap {
        val file = File(path)
        if (file.exists()) {
            val opts = BitmapFactory.Options().apply {
                inMutable = true
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeFile(path, opts)
            if (decoded != null) {
                if (decoded.width == width && decoded.height == height && decoded.isMutable) {
                    return decoded
                }
                val resized = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                Canvas(resized).drawBitmap(decoded, 0f, 0f, null)
                decoded.recycle()
                return resized
            }
        }
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    }

    private fun writePng(bitmap: Bitmap, file: File) {
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }

    private fun scaleToFitCenter(src: Bitmap, targetW: Int, targetH: Int): Bitmap {
        val scale = minOf(targetW.toFloat() / src.width, targetH.toFloat() / src.height)
        val w = (src.width * scale).toInt().coerceAtLeast(1)
        val h = (src.height * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, w, h, true)
    }
}
