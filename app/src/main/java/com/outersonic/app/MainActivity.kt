package com.outersonic.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.media3.common.util.UnstableApi
import com.outersonic.app.ui.OuterSonicApp
import com.outersonic.app.ui.theme.OuterSonicTheme

@UnstableApi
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
