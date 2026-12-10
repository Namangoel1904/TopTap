package com.example

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.TapLogNavHost
import com.example.ui.TapLogViewModel
import com.example.ui.theme.TapLogTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )

        val appContainer = (application as TapLogApplication).container

        setContent {
            TapLogTheme {
                val viewModel: TapLogViewModel = viewModel(
                    factory = TapLogViewModel.provideFactory(appContainer)
                )
                TapLogNavHost(viewModel = viewModel)
            }
        }
    }
}
