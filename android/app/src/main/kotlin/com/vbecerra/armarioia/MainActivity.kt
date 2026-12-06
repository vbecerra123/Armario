package com.vbecerra.armarioia

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.vbecerra.armarioia.navegacion.AppArmario
import com.vbecerra.armarioia.ui.theme.ArmarioIATheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ArmarioIATheme { AppArmario() }
        }
    }
}
