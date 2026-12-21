package com.example.ortakgaleri.presentation

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.example.ortakgaleri.presentation.theme.OrtakGaleriTheme
import dagger.hilt.android.AndroidEntryPoint

/** Single-activity entry point hosting the demo flows via [AppNavigation]. */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            OrtakGaleriTheme {
                AppNavigation()
            }
        }
    }
}
