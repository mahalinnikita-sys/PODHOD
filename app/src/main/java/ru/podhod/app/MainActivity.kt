package ru.podhod.app

import android.content.Intent
import android.os.Bundle
import androidx.compose.runtime.mutableStateOf
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import ru.podhod.app.core.data.settings.PodhodSettingsDataStore
import ru.podhod.app.core.data.local.PodhodApplication
import ru.podhod.app.core.design.PodhodTheme
import ru.podhod.app.core.design.PodhodThemeOption
import ru.podhod.app.core.timer.RestTimerNotifications
import ru.podhod.app.feature.navigation.PodhodNavigation

class MainActivity : ComponentActivity() {
    private val openRest = mutableStateOf(false)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openRest.value = intent.action == RestTimerNotifications.ACTION_OPEN
    }

    override fun onResume() {
        super.onResume()
        (application as PodhodApplication).refreshRestAlarm()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        openRest.value = intent.action == RestTimerNotifications.ACTION_OPEN
        setContent {
            val context = LocalContext.current.applicationContext
            val settings = remember(context) { PodhodSettingsDataStore(context) }
            val selectedTheme by settings.theme.collectAsState(initial = PodhodThemeOption.LOCKER)
            SideEffect {
                val lightBars = selectedTheme.isLight
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = lightBars
                    isAppearanceLightNavigationBars = lightBars
                }
            }
            PodhodTheme(selectedTheme) {
                Surface(
                    modifier = androidx.compose.ui.Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    PodhodNavigation(
                        settings = settings, selectedTheme = selectedTheme, openRest = openRest.value,
                        onRestOpened = { openRest.value = false; intent.action = null },
                    )
                }
            }
        }
    }
}
