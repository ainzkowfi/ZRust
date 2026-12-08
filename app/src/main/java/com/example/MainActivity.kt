package com.example

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.ZRustScreen
import com.example.ui.theme.ZRustTheme
import com.example.viewmodel.ZRustViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        setContent {
            ZRustTheme {
                val zRustViewModel: ZRustViewModel = viewModel()
                ZRustScreen(
                    viewModel = zRustViewModel,
                    onExitApp = { finish() }
                )
            }
        }
    }
}
