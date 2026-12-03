package com.ojitos369.lumaloop.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import com.ojitos369.lumaloop.BuildConfig
import com.ojitos369.lumaloop.actualizar.Actualizador
import com.ojitos369.lumaloop.ui.theme.SlideshowWallpaperTheme
import com.ojitos369.lumaloop.ui.utils.WatchRepo
import kotlinx.coroutines.launch

class ComposeMainActivity : ComponentActivity() {
    // Solo la variante de Google Play avisa de actualizaciones por Play; la personal (release) usa el Actualizador propio.
    private val actualizacionPlay = if (BuildConfig.BUILD_TYPE == "play") com.ojitos369.lumaloop.actualizar.ActualizacionPlay(this) else null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Revisa en segundo plano si hay una versión nueva publicada en botlery y se actualiza sola
        if (savedInstanceState == null && BuildConfig.BUILD_TYPE == "release") {
            Actualizador.revisar(this, "https://botlery.ojitos3695.com")
        }
        if (savedInstanceState == null) actualizacionPlay?.revisar()

        // Reconcile the LumaLoopWatch album (picks up files added externally)
        // and push manifest + config to the watch on startup
        if (WatchRepo.isEnabled(this)) {
            lifecycleScope.launch { WatchRepo.pushAll(this@ComposeMainActivity) }
        }
        
        // Handle shared media from gallery
        val sharedUris = when (intent?.action) {
            Intent.ACTION_SEND -> {
                intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)?.let { listOf(it) }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
            }
            else -> null
        }
        
        setContent {
            SlideshowWallpaperTheme {
                MainScreen(sharedUris = sharedUris, activity = this)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        actualizacionPlay?.retomar()
    }
}
