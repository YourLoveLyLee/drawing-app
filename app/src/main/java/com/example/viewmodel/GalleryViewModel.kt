package com.example.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppDatabase
import com.example.data.ProjectRepository
import com.example.data.ProjectWithLayers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class GalleryViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = ProjectRepository(
        application.applicationContext,
        AppDatabase.getInstance(application).projectDao()
    )

    val projects: StateFlow<List<ProjectWithLayers>> = repository.allProjects
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    fun createProject(
        title: String,
        width: Int,
        height: Int,
        backgroundColor: Int,
        onCreated: (Long) -> Unit
    ) {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val id = repository.createProject(title, width, height, backgroundColor, null)
                onCreated(id)
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun importPhotoAsProject(
        uri: Uri,
        onCreated: (Long) -> Unit,
        onError: () -> Unit
    ) {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val bmp = repository.decodeBitmapFromUri(uri, maxDim = 1920)
                if (bmp == null) {
                    onError()
                    return@launch
                }
                val id = repository.createProject(
                    title = "IMPORT // ${(System.currentTimeMillis() % 1000).toString().padStart(3, '0')}",
                    width = bmp.width,
                    height = bmp.height,
                    backgroundColor = android.graphics.Color.WHITE,
                    importedBitmap = bmp
                )
                bmp.recycle()
                onCreated(id)
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun duplicateProject(projectId: Long) {
        viewModelScope.launch {
            repository.duplicateProject(projectId)
        }
    }

    fun renameProject(projectId: Long, newTitle: String) {
        viewModelScope.launch {
            repository.renameProject(projectId, newTitle)
        }
    }

    fun deleteProject(projectId: Long) {
        viewModelScope.launch {
            repository.deleteProject(projectId)
        }
    }
}
