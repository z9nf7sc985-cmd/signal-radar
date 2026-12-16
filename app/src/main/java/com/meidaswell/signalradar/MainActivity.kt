package com.meidaswell.signalradar

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.meidaswell.signalradar.ui.SignalRadarRoot
import com.meidaswell.signalradar.ui.theme.SignalRadarTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            SignalRadarTheme {
                SignalRadarRoot()
            }
        }
    }
}
