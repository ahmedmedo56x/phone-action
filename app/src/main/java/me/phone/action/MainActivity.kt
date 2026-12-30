package me.phone.action

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.res.Configuration
import android.content.res.Resources
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.ContextCompat
import dagger.hilt.android.AndroidEntryPoint
import me.phone.action.core.execution.TaskOrchestrator
import me.phone.action.core.locale.LocaleResolver
import me.phone.action.data.datastore.CredentialStore
import me.phone.action.data.datastore.SettingsDataStore
import me.phone.action.data.model.AppPreferences
import me.phone.action.service.ScreenCaptureService
import me.phone.action.service.ScreenCaptureState
import me.phone.action.ui.navigation.PhoneActionNavHost
import me.phone.action.ui.theme.PhoneActionTheme
import java.util.Locale
import javax.inject.Inject

/**
 * Wraps the Activity base context without being a plain ContextImpl so:
 * 1. Hilt's HiltViewModelFactory unwraps ContextWrapper.baseContext and finds ComponentActivity.
 * 2. Compose stringResource (which reads LocalContext.current.resources) gets localized strings.
 */
class LocalizedResourcesContext(
    base: Context,
    private val localizedConfig: Configuration
) : ContextWrapper(base) {
    private val localizedResources: Resources by lazy {
        base.createConfigurationContext(localizedConfig).resources
    }

    override fun getResources(): Resources = localizedResources
}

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

    @Volatile
    private var attachedLanguageTag: String = LocaleResolver.SYSTEM

    override fun attachBaseContext(newBase: Context) {
        val tag = newBase.getSharedPreferences(
            SettingsDataStore.LOCALE_MIRROR_PREFS,
            Context.MODE_PRIVATE
        ).getString(SettingsDataStore.KEY_LANGUAGE_TAG_MIRROR, LocaleResolver.SYSTEM) ?: LocaleResolver.SYSTEM
        attachedLanguageTag = tag

        val systemLocale = newBase.resources.configuration.locales.get(0) ?: Locale.getDefault()
        val overrideLocale = LocaleResolver.overrideForTag(tag)
        if (overrideLocale != null) {
            Locale.setDefault(overrideLocale)
            val config = Configuration(newBase.resources.configuration).apply { setLocale(overrideLocale) }
            super.attachBaseContext(LocalizedResourcesContext(newBase, config))
        } else {
            Locale.setDefault(systemLocale)
            super.attachBaseContext(newBase)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleDeepLink(intent)

        setContent {
            val loadedPrefs by settings.preferencesFlow.collectAsState(initial = null)
            val prefs = loadedPrefs ?: AppPreferences()
            val darkTheme = when (prefs.themeMode) {
                "dark" -> true
                "light" -> false
                else -> isSystemInDarkTheme()
            }

            val currentConfig = LocalConfiguration.current
            val locale = LocaleResolver.effectiveLocale(
                prefs.languageTag,
                currentConfig.locales.get(0) ?: Locale.getDefault()
            )
            val isRtl = locale.language == LocaleResolver.ARABIC
            val configuration = Configuration(currentConfig).apply { setLocale(locale) }

            // Keep LocalContext as this Activity so HiltViewModelFactory finds a ComponentActivity.
            CompositionLocalProvider(
                LocalConfiguration provides configuration,
                LocalLayoutDirection provides if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
            ) {
                PhoneActionTheme(darkTheme = darkTheme) {
                    PhoneActionNavHost(
                        initialDeepLink = deepLinkRoute.value,
                        onRequestScreenCapture = { requestScreenCaptureConsent() }
                    )
                }
            }

            LaunchedEffect(loadedPrefs?.languageTag) {
                val tag = loadedPrefs?.languageTag ?: return@LaunchedEffect
                if (LocaleResolver.shouldRecreateForLanguageChange(attachedLanguageTag, tag)) {
                    // Persist synchronously before recreate so attachBaseContext on the new
                    // Activity instance reads the same tag and never loops.
                    getSharedPreferences(SettingsDataStore.LOCALE_MIRROR_PREFS, Context.MODE_PRIVATE)
                        .edit()
                        .putString(SettingsDataStore.KEY_LANGUAGE_TAG_MIRROR, tag)
                        .commit()
                    attachedLanguageTag = tag
                    recreate()
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleDeepLink(intent)
    }

    private fun handleDeepLink(intent: Intent?) {
        if (intent == null) return
        val data = intent.data
        if (data != null && data.scheme == "phoneaction") {
            deepLinkRoute.value = data.host
        }
        val textCommand = intent.getStringExtra(me.phone.action.service.IncomingCommandBus.EXTRA_TEXT_COMMAND)
        if (!textCommand.isNullOrBlank()) {
            me.phone.action.service.IncomingCommandBus.postCommand(textCommand)
            intent.removeExtra(me.phone.action.service.IncomingCommandBus.EXTRA_TEXT_COMMAND)
        }
        if (intent.getBooleanExtra(me.phone.action.service.IncomingCommandBus.EXTRA_START_LISTENING, false) ||
            intent.action == me.phone.action.service.IncomingCommandBus.ACTION_WIDGET_TAP
        ) {
            me.phone.action.service.IncomingCommandBus.requestListening()
            intent.removeExtra(me.phone.action.service.IncomingCommandBus.EXTRA_START_LISTENING)
        }
    }

    override fun onPause() {
        super.onPause()
    }

    override fun onDestroy() {
        super.onDestroy()
    }
}
