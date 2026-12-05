package com.example

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.AegisApp
import com.example.ui.state.AegisCommandViewModel
import com.example.ui.theme.AegisTheme

class MainActivity : ComponentActivity() {
    private val viewModel: AegisCommandViewModel by viewModels()

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_RUNNING_LOW) viewModel.handleMemoryPressure()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()

            LaunchedEffect(state.flagSecureEnabled) {
                if (state.flagSecureEnabled && !com.example.agent.DeviceCapabilityInspector.isEmulator()) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }

            AegisTheme(
                nightRedMode = state.nightRedMode,
                appLanguage = state.appLanguage,
            ) {
                AegisApp(
                    viewModel = viewModel,
                    state = state,
                    onFinishAfterPanicWipe = { finishAndRemoveTask() },
                )
            }
        }
    }
}
