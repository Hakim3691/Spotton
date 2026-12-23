package com.daemonlogic.spotton

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.daemonlogic.spotton.ui.session.SessionRoute
import com.daemonlogic.spotton.ui.theme.SpottonTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            SpottonTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    SessionRoute()
                }
            }
        }
    }
}
