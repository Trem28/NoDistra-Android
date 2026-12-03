package com.example.nodistra

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.nodistra.presentation.navigation.MainScreen
import com.example.nodistra.ui.theme.NoDistraTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            NoDistraTheme {
                MainScreen()
            }
        }
    }
}