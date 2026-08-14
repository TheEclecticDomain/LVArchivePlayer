@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package theeclecticdomain.lvarchiveplayer.core

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import theeclecticdomain.lvarchiveplayer.data.catalog.CatalogReadiness
import theeclecticdomain.lvarchiveplayer.navigation.AppRoot
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        WindowCompat.setDecorFitsSystemWindows(window, false)

        setContent {
            AppRoot(
                activity = this@MainActivity,
                startInDownloads = intent?.getBooleanExtra("open_downloads", false) == true,
            )
        }

        // Prewarm the bundled catalog databases after the Compose content is attached.
        // This keeps first-frame startup from synchronously copying/opening the large DB assets.
        val appContext = applicationContext
        lifecycleScope.launch {
            CatalogReadiness.prepare(appContext)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra("open_downloads", false)) {
            recreate()
        }
    }
}
