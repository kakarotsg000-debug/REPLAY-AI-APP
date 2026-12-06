package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.RadioButtonChecked
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.brain.AiBrainService
import com.example.brain.WebIntelligenceEngine
import com.example.control.AndroidControlEngine
import com.example.control.DeviceTelemetryProvider
import com.example.data.ReplayRepository
import com.example.security.LocalPreferencesStore
import com.example.security.SecureCredentialStore
import com.example.security.configureAppCheck
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ControlAndIntelScreen
import com.example.ui.screens.CoreHudScreen
import com.example.ui.screens.MemoryAndTasksScreen
import com.example.ui.screens.SettingsAndApiScreen
import com.example.ui.theme.HoloCyan
import com.example.ui.theme.HudPanelSurface
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.ReplayTheme
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.ReplayViewModel
import com.example.voice.VoiceEngine
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

enum class ReplayDestination(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    CORE("Core", Icons.Filled.RadioButtonChecked, Icons.Outlined.RadioButtonChecked, "nav_core"),
    MEMORY("Memory", Icons.Filled.Memory, Icons.Outlined.Memory, "nav_memory"),
    CONTROL("Control", Icons.Filled.Build, Icons.Outlined.Build, "nav_control"),
    SETTINGS("Settings", Icons.Filled.Settings, Icons.Outlined.Settings, "nav_settings")
}

internal fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch Intent before any UI, ViewModels, or Firebase operations.
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            ReplayTheme {
                AppNavigation()
            }
        }
    }
}

@Composable
fun AppNavigation(auth: FirebaseAuth = Firebase.auth) {
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        key(user.uid) {
            ReplayMainShell(
                currentUserId = user.uid,
                userDisplayName = user.displayName ?: user.email?.substringBefore("@") ?: "Commander",
                userEmail = user.email ?: "Authenticated User"
            )
        }
    }
}

@Composable
private fun ReplayMainShell(
    currentUserId: String,
    userDisplayName: String,
    userEmail: String
) {
    val viewModel: ReplayViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                val repository = ReplayRepository(db)
                val prefsStore = LocalPreferencesStore(app)
                val credentialStore = SecureCredentialStore(app)
                val telemetryProvider = DeviceTelemetryProvider(app)
                val controlEngine = AndroidControlEngine(app)
                val webEngine = WebIntelligenceEngine(credentialStore)
                val aiBrain = AiBrainService(credentialStore)
                val voiceEngine = VoiceEngine(app, credentialStore)

                ReplayViewModel(
                    appContext = app,
                    currentUserId = currentUserId,
                    userDisplayName = userDisplayName,
                    repository = repository,
                    prefsStore = prefsStore,
                    credentialStore = credentialStore,
                    telemetryProvider = telemetryProvider,
                    controlEngine = controlEngine,
                    webEngine = webEngine,
                    aiBrain = aiBrain,
                    voiceEngine = voiceEngine
                )
            }
        }
    )

    var selectedDestination by rememberSaveable { mutableStateOf(ReplayDestination.CORE) }

    if (selectedDestination != ReplayDestination.CORE) {
        BackHandler {
            selectedDestination = ReplayDestination.CORE
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 840.dp

        Scaffold(
            containerColor = ObsidianVoid,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = HudPanelSurface,
                        contentColor = HoloCyan
                    ) {
                        ReplayDestination.entries.forEach { dest ->
                            val selected = selectedDestination == dest
                            NavigationBarItem(
                                selected = selected,
                                onClick = { selectedDestination = dest },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = HoloCyan,
                                    selectedTextColor = HoloCyan,
                                    indicatorColor = HoloCyan.copy(alpha = 0.16f),
                                    unselectedIconColor = TextSecondary,
                                    unselectedTextColor = TextSecondary
                                ),
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = HudPanelSurface,
                        contentColor = HoloCyan
                    ) {
                        ReplayDestination.entries.forEach { dest ->
                            val selected = selectedDestination == dest
                            NavigationRailItem(
                                selected = selected,
                                onClick = { selectedDestination = dest },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = HoloCyan,
                                    selectedTextColor = HoloCyan,
                                    indicatorColor = HoloCyan.copy(alpha = 0.16f),
                                    unselectedIconColor = TextSecondary,
                                    unselectedTextColor = TextSecondary
                                ),
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }

                when (selectedDestination) {
                    ReplayDestination.CORE -> CoreHudScreen(
                        viewModel = viewModel,
                        onNavigateToSettings = { selectedDestination = ReplayDestination.SETTINGS },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                    )
                    ReplayDestination.MEMORY -> MemoryAndTasksScreen(
                        viewModel = viewModel,
                        onBriefingStarted = { selectedDestination = ReplayDestination.CORE },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                    )
                    ReplayDestination.CONTROL -> ControlAndIntelScreen(
                        viewModel = viewModel,
                        onJumpToCore = { selectedDestination = ReplayDestination.CORE },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                    )
                    ReplayDestination.SETTINGS -> SettingsAndApiScreen(
                        viewModel = viewModel,
                        userEmail = userEmail,
                        onSignedOut = {},
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                    )
                }
            }
        }
    }
}
