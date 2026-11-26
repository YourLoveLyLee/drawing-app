package com.example

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.gallery.GalleryScreen
import com.example.ui.studio.StudioScreen
import com.example.ui.theme.CassetteInkTheme
import com.example.viewmodel.GalleryViewModel
import com.example.viewmodel.StudioViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        setContent {
            CassetteInkTheme {
                var activeProjectId by rememberSaveable { mutableStateOf<Long?>(null) }
                val galleryViewModel: GalleryViewModel = viewModel()
                val studioViewModel: StudioViewModel = viewModel()

                AnimatedContent(
                    targetState = activeProjectId,
                    transitionSpec = {
                        fadeIn(animationSpec = tween(220)) togetherWith fadeOut(animationSpec = tween(180))
                    },
                    label = "screenTransition"
                ) { projectId ->
                    if (projectId == null) {
                        GalleryScreen(
                            viewModel = galleryViewModel,
                            onOpenProject = { id -> activeProjectId = id }
                        )
                    } else {
                        StudioScreen(
                            projectId = projectId,
                            viewModel = studioViewModel,
                            onNavigateBack = { activeProjectId = null }
                        )
                    }
                }
            }
        }
    }
}
