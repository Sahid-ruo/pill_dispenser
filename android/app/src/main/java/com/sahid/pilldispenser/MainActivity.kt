package com.sahid.pilldispenser

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.sahid.pilldispenser.ui.DispenserApp
import com.sahid.pilldispenser.ui.PillDispenserTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PillDispenserTheme {
                DispenserApp()
            }
        }
    }
}
