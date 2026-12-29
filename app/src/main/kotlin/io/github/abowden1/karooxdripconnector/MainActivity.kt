package io.github.abowden1.karooxdripconnector

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import io.github.abowden1.karooxdripconnector.screens.MainScreen
import io.github.abowden1.karooxdripconnector.theme.AppTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            AppTheme {
                val settings = remember { Settings.get(this) }
                val limits by settings.limits.collectAsState()
                val units by settings.units.collectAsState()
                MainScreen(limits, units, onChange = settings::setLimits, onClose = ::finish)
            }
        }
    }
}
