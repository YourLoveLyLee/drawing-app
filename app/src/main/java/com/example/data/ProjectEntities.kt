package com.example.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val width: Int,
    val height: Int,
    val backgroundColor: Int,
    val createdAt: Long,
    val updatedAt: Long,
    val thumbnailPath: String = ""
)

@Entity(
    tableName = "layers",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("projectId")]
)
data class LayerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val projectId: Long,
    val name: String,
    val orderIndex: Int,
    val opacity: Float,
    val blendModeName: String,
    val isVisible: Boolean,
    val isLocked: Boolean,
    val isAlphaLocked: Boolean,
    val isClipped: Boolean,
    val isReference: Boolean,
    val filePath: String
)

data class ProjectWithLayers(
    @Embedded val project: ProjectEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "projectId"
    )
    val layers: List<LayerEntity>
)
