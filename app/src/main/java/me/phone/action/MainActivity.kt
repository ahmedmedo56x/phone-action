package me.phone.action

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.res.Configuration
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import me.phone.action.core.execution.TaskOrchestrator
import me.phone.action.data.datastore.SettingsDataStore
import me.phone.action.data.datastore.CredentialStore
import me.phone.action.service.ScreenCaptureService
import me.phone.action.service.ScreenCaptureState
import me.phone.action.ui.navigation.PhoneActionNavHost
import me.phone.action.ui.theme.PhoneActionTheme
import java.util.Locale
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var settings: SettingsDataStore
    @Inject lateinit var credentials: CredentialStore
    @Inject lateinit var orchestrator: TaskOrchestrator

    private val mediaProjectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            ScreenCaptureState.markCapturing()
            val svc = Intent(this, ScreenCaptureService::class.java).apply {
                putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, result.data)
            }
            ContextCompat.startForegroundService(this, svc)
        } else {
            ScreenCaptureState.onError("Screen capture permission was declined.")
        }
    }

    fun requestScreenCaptureConsent() {
        ScreenCaptureState.clearSession()
        val pm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        try {
            mediaProjectionLauncher.launch(pm.createScreenCaptureIntent())
        } catch (e: Exception) {
            ScreenCaptureState.onError("Cannot request screen capture: ${e.message}")
        }
    }

    private val deepLinkRoute = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleDeepLink(intent)

        setContent {
            val prefs by settings.preferencesFlow.collectAsState(initial = me.phone.action.data.model.AppPreferences())
            val darkTheme = when (prefs.themeMode) {
                "dark" -> true
                "light" -> false
                else -> isSystemInDarkTheme()
            }

            val baseContext = androidx.compose.ui.platform.LocalContext.current
            val locale = when (prefs.languageTag) {
                "en" -> Locale("en")
                "ar" -> Locale("ar")
                else -> Locale.getDefault()
            }
            val localizedContext = androidx.compose.runtime.remember(baseContext, prefs.languageTag) {
                val config = Configuration(baseContext.resources.configuration)
                config.setLocale(locale)
                baseContext.createConfigurationContext(config)
            }
            val configuration = androidx.compose.runtime.remember(localizedContext) {
                Configuration(localizedContext.resources.configuration)
            }
            val isRtl = locale.language == "ar"

            CompositionLocalProvider(
                androidx.compose.ui.platform.LocalContext provides localizedContext,
                androidx.compose.ui.platform.LocalConfiguration provides configuration,
                LocalLayoutDirection provides if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
            ) {
                PhoneActionTheme(darkTheme = darkTheme) {
                    PhoneActionNavHost(
                        initialDeepLink = deepLinkRoute.value,
                        onRequestScreenCapture = { requestScreenCaptureConsent() }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleDeepLink(intent)
    }

    private fun handleDeepLink(intent: Intent?) {
        val data = intent?.data
        if (data != null && data.scheme == "phoneaction") {
            deepLinkRoute.value = data.host
        }
    }

    override fun onPause() {
        super.onPause()
        // Safety: never leave continuous microphone open in background unless explicitly continuous & permitted
    }

    override fun onDestroy() {
        if (isFinishing) {
            // Do not kill singleton services (floating) on rotation.
        }
        super.onDestroy()
    }
}
