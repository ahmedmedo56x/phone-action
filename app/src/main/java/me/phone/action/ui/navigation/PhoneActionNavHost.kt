package me.phone.action.ui.navigation

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import me.phone.action.R
import me.phone.action.ui.MainViewModel
import me.phone.action.ui.components.GlobalConfirmationDialog
import me.phone.action.ui.screens.*

object Routes {
    const val HOME = "home"
    const val VOICE = "voice"
    const val ACTIONS = "actions"
    const val SCREEN = "screen"
    const val HISTORY = "history"
    const val AUTOMATION = "automation"
    const val MODELS = "models"
    const val PHONE = "phone"
    const val SETTINGS = "settings"
    const val SECURITY = "security"
    const val SETUP = "setup"

    val allValid = setOf(HOME, VOICE, ACTIONS, SCREEN, HISTORY, AUTOMATION, MODELS, PHONE, SETTINGS, SECURITY, SETUP)

    fun normalize(input: String?): String? {
        val clean = input?.trim()?.lowercase()?.removePrefix("phoneaction://")?.trim('/') ?: return null
        return when (clean) {
            "ai", "aimodels", "ai_models" -> MODELS
            "control", "phonecontrol", "phone_control" -> PHONE
            "privacy", "security_privacy" -> SECURITY
            "wizard", "onboarding" -> SETUP
            in allValid -> clean
            else -> null
        }
    }
}

/**
 * Single-page layout matching PhoneDive's structure: one scrolling home screen
 * and a setup wizard, with no bottom tab bar. Extra tools remain reachable from
 * the expandable section on Home and via deep links.
 */
@Composable
fun PhoneActionNavHost(
    initialDeepLink: String? = null,
    onRequestScreenCapture: () -> Unit = {}
) {
    val vm: MainViewModel = hiltViewModel()
    val navController = rememberNavController()
    val setupProgress by vm.setupProgress.collectAsState()
    val pendingConfirmation by vm.pendingConfirmation.collectAsState()
    val emergencyActive by vm.emergencyShutdownActive.collectAsState()

    var userRequestedSetup by remember { mutableStateOf(false) }
    var lastHandledDeepLink by rememberSaveable { mutableStateOf<String?>(null) }

    val startDestination = remember(initialDeepLink) {
        Routes.normalize(initialDeepLink) ?: (if (!setupProgress.completed) Routes.SETUP else Routes.HOME)
    }

    fun navigateTo(route: String) {
        navController.navigate(route) {
            launchSingleTop = true
        }
    }

    LaunchedEffect(setupProgress.completed, userRequestedSetup) {
        val current = navController.currentDestination?.route
        if (current == null) return@LaunchedEffect
        if (!setupProgress.completed && current != Routes.SETUP) {
            navController.navigate(Routes.SETUP) { popUpTo(0) { inclusive = true } }
        } else if (setupProgress.completed && current == Routes.SETUP && !userRequestedSetup) {
            navController.navigate(Routes.HOME) { popUpTo(Routes.SETUP) { inclusive = true } }
        }
    }

    LaunchedEffect(initialDeepLink, lastHandledDeepLink) {
        val normalized = Routes.normalize(initialDeepLink)
        if (normalized != null && normalized != lastHandledDeepLink) {
            userRequestedSetup = normalized == Routes.SETUP
            if (navController.currentDestination?.route != null) {
                lastHandledDeepLink = normalized
                navController.navigate(normalized) {
                    launchSingleTop = true
                }
            }
        }
    }

    GlobalConfirmationDialog(
        pending = pendingConfirmation,
        onDecision = { approved -> vm.confirmPending(approved) }
    )

    Column(Modifier.fillMaxSize()) {
        if (emergencyActive) {
            Surface(color = MaterialTheme.colorScheme.errorContainer) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                ) {
                    Text(
                        stringResource(R.string.emergency_active_banner),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { vm.resumeAssistant() }) {
                        Text(stringResource(R.string.re_enable_assistant))
                    }
                }
            }
        }

        NavHost(
            navController = navController,
            startDestination = startDestination,
            modifier = Modifier.fillMaxSize()
        ) {
            composable(Routes.HOME) {
                HomeScreen(
                    vm = vm,
                    onOpenVoice = { navigateTo(Routes.VOICE) },
                    onOpenActions = { navigateTo(Routes.ACTIONS) },
                    onOpenHistory = { navigateTo(Routes.HISTORY) },
                    onOpenModels = { navigateTo(Routes.MODELS) },
                    onOpenSettings = { navigateTo(Routes.SETTINGS) },
                    onOpenPhoneControl = { navigateTo(Routes.PHONE) },
                    onOpenScreen = { navigateTo(Routes.SCREEN) },
                    onOpenAutomation = { navigateTo(Routes.AUTOMATION) },
                    onOpenSecurity = { navigateTo(Routes.SECURITY) },
                    onOpenSetup = {
                        userRequestedSetup = true
                        navigateTo(Routes.SETUP)
                    }
                )
            }
            composable(Routes.VOICE) {
                VoiceAssistantScreen(
                    vm = vm,
                    onBack = { navController.popBackStack() },
                    onRequestPhonePermission = { navigateTo(Routes.PHONE) }
                )
            }
            composable(Routes.ACTIONS) {
                ActionsScreen(vm = vm, onBack = { navController.popBackStack() })
            }
            composable(Routes.SCREEN) {
                ScreenAssistantScreen(vm = vm, onRequestScreenCapture = onRequestScreenCapture, onBack = { navController.popBackStack() })
            }
            composable(Routes.HISTORY) {
                HistoryScreen(vm = vm, onBack = { navController.popBackStack() })
            }
            composable(Routes.AUTOMATION) {
                AutomationScreen(vm = vm, onBack = { navController.popBackStack() })
            }
            composable(Routes.MODELS) {
                AiModelsScreen(vm = vm, onBack = { navController.popBackStack() })
            }
            composable(Routes.PHONE) {
                PhoneControlScreen(vm = vm, onBack = { navController.popBackStack() })
            }
            composable(Routes.SETTINGS) {
                SettingsScreen(
                    vm = vm,
                    onBack = { navController.popBackStack() },
                    onOpenSecurity = { navigateTo(Routes.SECURITY) },
                    onOpenModels = { navigateTo(Routes.MODELS) },
                    onOpenAutomation = { navigateTo(Routes.AUTOMATION) },
                    onOpenSetup = {
                        userRequestedSetup = true
                        navigateTo(Routes.SETUP)
                    }
                )
            }
            composable(Routes.SECURITY) {
                SecurityPrivacyScreen(vm = vm, onBack = { navController.popBackStack() })
            }
            composable(Routes.SETUP) {
                Column(Modifier.fillMaxSize()) {
                    if (setupProgress.completed) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                        ) {
                            TextButton(onClick = {
                                userRequestedSetup = false
                                navController.popBackStack()
                            }) {
                                Text(stringResource(R.string.back))
                            }
                        }
                    }
                    Box(Modifier.weight(1f)) {
                        SetupWizardScreen(
                            vm = vm,
                            onFinished = {
                                userRequestedSetup = false
                                navController.navigate(Routes.HOME) { popUpTo(Routes.SETUP) { inclusive = true } }
                            }
                        )
                    }
                }
            }
        }
    }
}
