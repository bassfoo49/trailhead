package com.trailhead.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.trailhead.app.ui.TrailheadApp
import com.trailhead.app.ui.theme.TrailheadTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { TrailheadTheme { TrailheadApp() } }
    }
}
