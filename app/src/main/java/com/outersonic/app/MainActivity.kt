package com.outersonic.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.outersonic.app.ui.OuterSonicApp
import com.outersonic.app.ui.theme.OuterSonicTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            OuterSonicTheme {
                OuterSonicApp()
            }
        }
    }
}
