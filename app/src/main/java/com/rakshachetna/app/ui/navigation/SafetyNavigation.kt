package com.rakshachetna.app.ui.navigation

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.rakshachetna.app.core.PrototypeConfig
import com.rakshachetna.app.data.remote.IncidentKind
import com.rakshachetna.app.ui.IncidentViewModel
import com.rakshachetna.app.ui.screens.SaveIncidentDialog
import com.rakshachetna.app.ui.SafetyViewModel
import com.rakshachetna.app.ui.components.SafetyIcon
import com.rakshachetna.app.ui.components.Symbol
import com.rakshachetna.app.ui.AccountViewModel
import com.rakshachetna.app.ui.screens.AuthForm
import com.rakshachetna.app.ui.screens.AuthScreen
import com.rakshachetna.app.ui.screens.ContactsScreen
import com.rakshachetna.app.ui.screens.DashboardScreen
import com.rakshachetna.app.ui.screens.EmergencyDialog
import com.rakshachetna.app.ui.screens.EmergencySettings
import com.rakshachetna.app.ui.screens.SafetyPreferencesScreen
import com.rakshachetna.app.emergency.EmergencyResponse
import com.rakshachetna.app.services.MonitoringStatus
import com.rakshachetna.app.domain.model.RiskLevel
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.rakshachetna.app.ui.screens.HeatMapScreen
import com.rakshachetna.app.ui.screens.IncidentHistoryScreen
import com.rakshachetna.app.ui.screens.MonitoringScreen
import com.rakshachetna.app.ui.screens.OnboardingScreen
import com.rakshachetna.app.ui.screens.ProfileScreen
import com.rakshachetna.app.ui.screens.SplashScreen
import kotlinx.coroutines.delay

private enum class Tab(val label: String, val symbol: Symbol) {
    Home("Home", Symbol.Home),
    Monitor("Monitor", Symbol.Pulse),
    Map("Map", Symbol.Map),
    Profile("Profile", Symbol.Profile)
}

private const val Splash = "splash"
private const val Onboarding = "onboarding"
private const val Login = "login"
private const val Registration = "registration"
private const val Reset = "reset"
private const val Contacts = "contacts"
private const val History = "history"
private const val Preferences = "safety_preferences"
private const val Wearable = "wearable"

@Composable
internal fun SafetyNavigation(model: SafetyViewModel, account: AccountViewModel, incidents: IncidentViewModel) {
    val auth by account.state.collectAsStateWithLifecycle()
    val cloud by account.contacts.collectAsStateWithLifecycle()
    var emergency by rememberSaveable { mutableStateOf(false) }
    if (emergency) EmergencyDialog(onDismiss = { emergency = false })
    val incidentState by incidents.state.collectAsStateWithLifecycle()
    val visibleIncidents = incidentState.takeIf { it.owner == auth.contactOwner }
        ?: com.rakshachetna.app.ui.IncidentUiState(incidentState.configured)

    if (auth.recovery || auth.restoring) {
        Scaffold(contentWindowInsets = WindowInsets.safeDrawing) { padding ->
            androidx.compose.foundation.layout.Box(Modifier.padding(padding).consumeWindowInsets(padding).imePadding()) {
                if (auth.recovery) {
                    AuthScreen(AuthForm.Recover, auth, account, {}, {}, { emergency = true })
                } else {
                    com.rakshachetna.app.ui.components.SafetyPage {
                        Text("Restoring account session…")
                        TextButton(onClick = { emergency = true }) { Text("Emergency options") }
                    }
                }
            }
        }
        return
    }

    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val session by model.monitoringState.collectAsStateWithLifecycle()
    val monitoring = session.status
    val sensors = session.snapshot.motion.mapValues { it.value.status }
    val localContacts by model.contacts.collectAsStateWithLifecycle()
    val cacheContext = LocalContext.current.applicationContext
    LaunchedEffect(auth.contactOwner, auth.owner, auth.busy, cacheContext) {
        if (auth.contactOwner != null && !auth.busy) {
            com.rakshachetna.app.data.remote.validatedConnectivity(cacheContext).collect { online ->
                account.refreshContacts(allowNetwork = online)
                if (online && incidents.state.value.history.data != null) incidents.refreshHistory()
                if (!online) incidents.markHistoryStale()
            }
        }
    }
    val appearance by model.appearance.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val settings = remember(context) { EmergencySettings(context) }
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val coordinator = remember { EmergencyResponse() }
    val level = session.risk.assessment.level
    var riskPrompt by remember { mutableStateOf<RiskLevel?>(null) }
    var reviewEmergency by remember { mutableStateOf(false) }
    LaunchedEffect(level, monitoring, settings.prompts, lifecycle) {
        if (monitoring != MonitoringStatus.Listening || lifecycle != Lifecycle.State.RESUMED ||
            level == RiskLevel.LOW || level == RiskLevel.UNASSESSED || !settings.prompts
        ) riskPrompt = null
        if (coordinator.observe(monitoring == MonitoringStatus.Listening, settings.prompts,
                lifecycle == Lifecycle.State.RESUMED, level)) riskPrompt = level
    }
    val owner = visibleIncidents.owner
    var saveRiskSos by remember(owner) { mutableStateOf(false) }
    val emergencyContacts = auth.contactOwner?.let { cloud.data.forOwner(it) } ?: localContacts
    if (!emergency && !reviewEmergency && !saveRiskSos) riskPrompt?.let { warning ->
        com.rakshachetna.app.ui.screens.SafetyCheckDialog(warning, settings.seconds,
            onCancel = { riskPrompt = null },
            onConfirm = { riskPrompt = null; reviewEmergency = true })
    }
    if (reviewEmergency) EmergencyDialog(
        onDismiss = { reviewEmergency = false },
        onSaveSos = if (visibleIncidents.configured && owner != null) ({
            reviewEmergency = false
            incidents.clearMessage()
            saveRiskSos = true
        }) else null,
        contacts = emergencyContacts,
                    contactsCached = auth.contactOwner != null && cloud.usingCache && cloud.cachedAt != null,
        location = { incidents.currentLocation(model.monitoringState.value) },
                    audioAvailable = monitoring == MonitoringStatus.Off,
                    audioOwner = auth.contactOwner
    )
    if (saveRiskSos && owner != null) SaveIncidentDialog(
        IncidentKind.Sos, incidents.canIncludeLocation(session), visibleIncidents,
        onDismiss = { saveRiskSos = false },
        onSave = { location ->
            incidents.save(IncidentKind.Sos, model.monitoringState.value, location, owner) { saveRiskSos = false }
        }
    )

    fun open(destination: String) {
        nav.navigate(destination) { launchSingleTop = true }
    }

    fun exitOnboarding() {
        model.completeOnboarding()
        nav.navigate(Tab.Home.name) {
            popUpTo(Onboarding) { inclusive = true }
            launchSingleTop = true
        }
    }

    fun back() { nav.popBackStack() }

    val snackbar = remember { SnackbarHostState() }
    val accountRoute = route in setOf(Login, Registration, Reset)
    LaunchedEffect(auth.message, accountRoute) {
        if (!accountRoute) auth.message?.let { snackbar.showSnackbar(it) }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
            if (Tab.entries.any { it.name == route }) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    Tab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = tab.name == route,
                            onClick = {
                                if (tab.name != route) {
                                    nav.navigate(tab.name) {
                                        popUpTo(Tab.Home.name) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            },
                            icon = { SafetyIcon(tab.symbol, LocalContentColor.current) },
                            label = { Text(tab.label) }
                        )
                    }
                }
            }
        }
    ) { padding ->
        NavHost(
            navController = nav,
            startDestination = Splash,
            modifier = Modifier.padding(padding).consumeWindowInsets(padding).imePadding(),
            enterTransition = { fadeIn(tween(180)) },
            exitTransition = { fadeOut(tween(150)) }
        ) {
            composable(Splash) {
                SplashScreen()
                LaunchedEffect(Unit) {
                    delay(PrototypeConfig.splashMillis)
                    nav.navigate(if (model.hasCompletedOnboarding) Tab.Home.name else Onboarding) {
                        popUpTo(Splash) { inclusive = true }
                    }
                }
            }
            composable(Onboarding) {
                OnboardingScreen(::exitOnboarding, { open(Login) }, { open(Registration) })
            }
            val forms = mapOf(Login to AuthForm.Login, Registration to AuthForm.Register, Reset to AuthForm.Reset)
            for ((accountRoute, form) in forms) {
                composable(accountRoute) {
                    AuthScreen(form, auth, account, onChange = { destination ->
                        nav.navigate(forms.entries.first { it.value == destination }.key) {
                            popUpTo(accountRoute) { inclusive = true }
                            launchSingleTop = true
                        }
                    }, onBack = ::back, onEmergency = { emergency = true })
                }
            }
            composable(Tab.Home.name) {
                var showEmergency by rememberSaveable { mutableStateOf(false) }
                val risk = session.risk
                DashboardScreen(
                    status = monitoring,
                    notice = session.message,
                    sensors = sensors,
                    risk = risk,
                    contactCount = localContacts.size,
                    contactsOnDevice = auth.contactOwner == null,
                    onToggle = model::toggleMonitoring,
                    onSos = { showEmergency = true },
                    onContacts = { open(Contacts) },
                    onHistory = { open(History) }
                )
                val owner = visibleIncidents.owner
                var saveSos by remember(owner) { mutableStateOf(false) }
                if (showEmergency) EmergencyDialog(
                    onDismiss = { showEmergency = false },
                    onSaveSos = if (visibleIncidents.configured && owner != null) ({
                        showEmergency = false
                        incidents.clearMessage()
                        saveSos = true
                    }) else null,
                    contacts = emergencyContacts,
                    contactsCached = auth.contactOwner != null && cloud.usingCache && cloud.cachedAt != null,
                    location = { incidents.currentLocation(model.monitoringState.value) },
                    audioAvailable = monitoring == MonitoringStatus.Off,
                    audioOwner = auth.contactOwner
                )
                if (saveSos && owner != null) SaveIncidentDialog(
                    IncidentKind.Sos, incidents.canIncludeLocation(session), visibleIncidents,
                    onDismiss = { saveSos = false },
                    onSave = { location ->
                        incidents.save(IncidentKind.Sos, model.monitoringState.value, location, owner) { saveSos = false }
                    }
                )
                LaunchedEffect(saveSos, visibleIncidents.message) {
                    if (!saveSos) visibleIncidents.message?.let {
                        snackbar.showSnackbar(it)
                        incidents.clearMessage()
                    }
                }
            }
            composable(Tab.Monitor.name) {
                val snapshot = session.snapshot
                val detections by model.detections.collectAsStateWithLifecycle()
                val risk = session.risk
                MonitoringScreen(
                    monitoring,
                    snapshot,
                    notice = session.message,
                    onToggle = model::toggleMonitoring,
                    onLocation = model::setLocationMonitoring,
                    onMicrophone = model::setMicrophoneMonitoring,
                    detections = detections,
                    timeline = session.timeline,
                    risk = risk,
                    onClassifyText = model::classifyEmergencyText,
                    onClearText = model::clearTextDetection
                )
            }
            composable(Tab.Map.name) { HeatMapScreen(visibleIncidents, incidents) { open(Login) } }
            composable(Tab.Profile.name) {
                ProfileScreen(
                    appearance, model::setAppearance, { open(Contacts) }, { open(History) }, { open(Login) },
                    session, model::toggleMonitoring, { open(Tab.Monitor.name) }, { open(Preferences) }, { open(Wearable) }
                )
            }
            composable(Wearable) { com.rakshachetna.app.ui.screens.WearableScreen(::back) }
            composable(Preferences) {
                key(auth.contactOwner) { SafetyPreferencesScreen(auth.contactOwner, settings, ::back) }
            }
            composable(Contacts) {
                val owner = auth.contactOwner
                key(owner) {
                    ContactsScreen(
                        if (owner == null) localContacts else cloud.data.forOwner(owner),
                        if (owner == null) model::saveContact else account::saveContact,
                        if (owner == null) model::removeContact else account::removeContact,
                        ::back,
                        cloud = owner != null,
                        busy = owner != null && (cloud.busy || auth.busy),
                        message = if (owner == null) null else cloud.message,
                        cached = owner != null && cloud.usingCache && cloud.cachedAt != null,
                        onReload = account::refreshContacts
                    )
                }
            }
            composable(History) {
                IncidentHistoryScreen(visibleIncidents, incidents, session, ::back) { open(Login) }
            }
        }
    }
}
