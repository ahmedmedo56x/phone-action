package me.phone.action.ui.navigation

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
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

    val primaryTabs = listOf(HOME, VOICE, ACTIONS, SCREEN, HISTORY)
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

private data class NavItem(val route: String, val labelRes: Int, val icon: ImageVector)

@OptIn(ExperimentalMaterial3Api::class)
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
    var showMoreSheet by remember { mutableStateOf(false) }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: Routes.HOME

    // Determine the NavHost start destination: an explicit deep link wins,
    // otherwise the setup wizard is forced while setup is incomplete.
    val startDestination = remember(initialDeepLink) {
        Routes.normalize(initialDeepLink) ?: (if (!setupProgress.completed) Routes.SETUP else Routes.HOME)
    }

    fun navigateTo(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    // Handle setup gating once DataStore emits setup state
    LaunchedEffect(setupProgress.completed, userRequestedSetup) {
        val current = navController.currentDestination?.route
        if (current == null) return@LaunchedEffect
        if (!setupProgress.completed && current != Routes.SETUP) {
            navController.navigate(Routes.SETUP) { popUpTo(0) { inclusive = true } }
        } else if (setupProgress.completed && current == Routes.SETUP && !userRequestedSetup) {
            navController.navigate(Routes.HOME) { popUpTo(Routes.SETUP) { inclusive = true } }
        }
    }

    // Handle deep links (phoneaction://home etc.)
    LaunchedEffect(initialDeepLink) {
        val normalized = Routes.normalize(initialDeepLink)
        if (normalized != null) {
            userRequestedSetup = normalized == Routes.SETUP
            if (navController.currentDestination?.route != null) {
                navController.navigate(normalized) {
                    launchSingleTop = true
                }
            }
        }
    }

    val primaryItems = listOf(
        NavItem(Routes.HOME, R.string.nav_home, Icons.Filled.Home),
        NavItem(Routes.VOICE, R.string.nav_voice, Icons.Filled.Mic),
        NavItem(Routes.ACTIONS, R.string.nav_actions, Icons.Filled.Bolt),
        NavItem(Routes.SCREEN, R.string.nav_screen, Icons.Filled.ScreenshotMonitor),
        NavItem(Routes.HISTORY, R.string.nav_history, Icons.Filled.History)
    )

    val moreItems = listOf(
        NavItem(Routes.AUTOMATION, R.string.nav_automation, Icons.Filled.Autorenew),
        NavItem(Routes.PHONE, R.string.nav_phone, Icons.Filled.SettingsSuggest),
        NavItem(Routes.MODELS, R.string.nav_models, Icons.Filled.Psychology),
        NavItem(Routes.SETTINGS, R.string.nav_settings, Icons.Filled.Settings),
        NavItem(Routes.SECURITY, R.string.nav_security, Icons.Filled.Security),
        NavItem(Routes.SETUP, R.string.nav_setup, Icons.Filled.Flag)
    )

    val showBottomChrome = currentRoute != Routes.SETUP || setupProgress.completed

    GlobalConfirmationDialog(
        pending = pendingConfirmation,
        onDecision = { approved -> vm.confirmPending(approved) }
    )

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 840.dp && showBottomChrome

        if (useRail) {
            Row(Modifier.fillMaxSize()) {
                NavigationRail {
                    Spacer(Modifier.height(12.dp))
                    primaryItems.forEach { item ->
                        NavigationRailItem(
                            selected = currentRoute == item.route,
                            onClick = { navigateTo(item.route) },
                            icon = { Icon(item.icon, contentDescription = null) },
                            label = { Text(stringResource(item.labelRes)) }
                        )
                    }
                    moreItems.forEach { item ->
                        NavigationRailItem(
                            selected = currentRoute == item.route,
                            onClick = {
                                if (item.route == Routes.SETUP) userRequestedSetup = true
                                navigateTo(item.route)
                            },
                            icon = { Icon(item.icon, contentDescription = null) },
                            label = { Text(stringResource(item.labelRes), maxLines = 1) }
                        )
                    }
                }
                MainContentColumn(vm, emergencyActive, onRequestScreenCapture, navController, onOpenSetup = { userRequestedSetup = true; navigateTo(Routes.SETUP) }, startDestination)
            }
        } else {
            Scaffold(
                bottomBar = {
                    if (showBottomChrome) {
                        NavigationBar {
                            primaryItems.forEach { item ->
                                NavigationBarItem(
                                    selected = currentRoute == item.route,
                                    onClick = {
                                        navController.navigate(item.route) {
                                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    },
                                    icon = { Icon(item.icon, contentDescription = stringResource(item.labelRes)) },
                                    label = { Text(stringResource(item.labelRes), maxLines = 1) }
                                )
                            }
                            NavigationBarItem(
                                selected = currentRoute in moreItems.map { it.route },
                                onClick = { showMoreSheet = true },
                                icon = { Icon(Icons.Filled.Menu, contentDescription = stringResource(R.string.more)) },
                                label = { Text(stringResource(R.string.more), maxLines = 1) }
                            )
                        }
                    }
                }
            ) { padding ->
                Box(Modifier.padding(padding)) {
                    MainContentColumn(vm, emergencyActive, onRequestScreenCapture, navController, onOpenSetup = { userRequestedSetup = true; navigateTo(Routes.SETUP) }, startDestination)
                }
            }
        }
    }

    if (showMoreSheet) {
        ModalBottomSheet(onDismissRequest = { showMoreSheet = false }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(stringResource(R.string.open_more_features), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(8.dp))
                moreItems.forEach { item ->
                    NavigationDrawerItem(
                        label = { Text(stringResource(item.labelRes)) },
                        selected = currentRoute == item.route,
                        icon = { Icon(item.icon, contentDescription = null) },
                        onClick = {
                            showMoreSheet = false
                            if (item.route == Routes.SETUP) userRequestedSetup = true
                            navigateTo(item.route)
                        },
                        modifier = Modifier.padding(vertical = 3.dp)
                    )
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun MainContentColumn(
    vm: MainViewModel,
    emergencyActive: Boolean,
    onRequestScreenCapture: () -> Unit,
    navController: androidx.navigation.NavHostController,
    onOpenSetup: () -> Unit,
    startDestination: String
) {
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
        PhoneActionGraph(vm, navController, onRequestScreenCapture, onOpenSetup, startDestination)
    }
}

@Composable
private fun PhoneActionGraph(
    vm: MainViewModel,
    navController: androidx.navigation.NavHostController,
    onRequestScreenCapture: () -> Unit,
    onOpenSetup: () -> Unit,
    startDestination: String
) {
    NavHost(navController = navController, startDestination = startDestination, modifier = Modifier.fillMaxSize()) {
        composable(Routes.HOME) {
            HomeScreen(
                vm = vm,
                onOpenVoice = { navController.navigate(Routes.VOICE) },
                onOpenActions = { navController.navigate(Routes.ACTIONS) },
                onOpenHistory = { navController.navigate(Routes.HISTORY) },
                onOpenModels = { navController.navigate(Routes.MODELS) },
                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                onOpenPhoneControl = { navController.navigate(Routes.PHONE) },
                onOpenScreen = { navController.navigate(Routes.SCREEN) },
                onOpenSetup = onOpenSetup
            )
        }
        composable(Routes.VOICE) {
            VoiceAssistantScreen(
                vm = vm,
                onBack = { navController.navigate(Routes.HOME) { launchSingleTop = true } },
                onRequestPhonePermission = { navController.navigate(Routes.PHONE) }
            )
        }
        composable(Routes.ACTIONS) {
            ActionsScreen(vm = vm)
        }
        composable(Routes.SCREEN) {
            ScreenAssistantScreen(vm = vm, onRequestScreenCapture = onRequestScreenCapture)
        }
        composable(Routes.HISTORY) {
            HistoryScreen(vm = vm)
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
                onOpenSecurity = { navController.navigate(Routes.SECURITY) },
                onOpenModels = { navController.navigate(Routes.MODELS) },
                onOpenAutomation = { navController.navigate(Routes.AUTOMATION) },
                onOpenSetup = onOpenSetup
            )
        }
        composable(Routes.SECURITY) {
            SecurityPrivacyScreen(vm = vm, onBack = { navController.popBackStack() })
        }
        composable(Routes.SETUP) {
            SetupWizardScreen(
                vm = vm,
                onFinished = {
                    navController.navigate(Routes.HOME) { popUpTo(Routes.SETUP) { inclusive = true } }
                }
            )
        }
    }
}
