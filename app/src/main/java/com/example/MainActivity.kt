package com.example

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.ui.AssistantViewModel
import com.example.ui.screens.HomeAssistantScreen
import com.example.ui.screens.MemoryScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.JoyaTheme

class MainActivity : ComponentActivity() {

    private val viewModel: AssistantViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        setContent {
            JoyaTheme {
                val navController = rememberNavController()
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()

                val micLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { granted ->
                    viewModel.refreshCapabilities()
                    if (granted) {
                        viewModel.startSingleVoiceCapture()
                    }
                }

                val notificationLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) {
                    viewModel.refreshCapabilities()
                }

                val contactsLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { granted ->
                    viewModel.onContactsPermissionResult(granted)
                }

                val answerCallsLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) {
                    viewModel.refreshCapabilities()
                }

                val callRoleLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.StartActivityForResult()
                ) {
                    viewModel.refreshCapabilities()
                }

                LaunchedEffect(Unit) {
                    viewModel.refreshCapabilities()
                }

                NavHost(navController = navController, startDestination = ROUTE_HOME) {
                    composable(ROUTE_HOME) {
                        HomeAssistantScreen(
                            uiState = uiState,
                            onSelectMode = viewModel::selectMode,
                            onSubmitText = { viewModel.submitInput(it) },
                            onStartVoice = {
                                if (uiState.capabilities.hasMicPermission) {
                                    viewModel.startSingleVoiceCapture()
                                } else {
                                    micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                            onInterrupt = viewModel::interruptAll,
                            onConfirmAction = viewModel::confirmPendingAction,
                            onCancelAction = { viewModel.cancelPendingAction() },
                            onEditPendingDraft = viewModel::onPendingDraftEdited,
                            onSelectDisambiguatedContact = viewModel::selectDisambiguatedContact,
                            onCancelDisambiguation = viewModel::cancelDisambiguation,
                            onRequestReadScreen = { viewModel.handleReadScreenRequest() },
                            onUpdateScreenPreview = viewModel::updateScreenPreviewText,
                            onDiscussScreenPreview = viewModel::discussScreenPreviewWithAi,
                            onDiscardScreenPreview = viewModel::discardScreenPreview,
                            onStopScreenAccess = viewModel::stopScreenAccessCompletely,
                            onToggleFloatingOrb = {
                                if (uiState.isOverlayRunning) {
                                    viewModel.stopFloatingOrbSession()
                                } else {
                                    if (!uiState.capabilities.hasOverlayPermission) {
                                        viewModel.openOverlaySettings()
                                    } else {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                            !uiState.capabilities.hasNotificationPermission
                                        ) {
                                            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        }
                                        viewModel.startFloatingOrbSession()
                                    }
                                }
                            },
                            onOpenMemory = { navController.navigate(ROUTE_MEMORY) },
                            onOpenSettings = { navController.navigate(ROUTE_SETTINGS) },
                            onRequestContactsPermission = {
                                contactsLauncher.launch(Manifest.permission.READ_CONTACTS)
                            },
                            onDismissBanner = viewModel::clearStatusBanner
                        )
                    }

                    composable(ROUTE_SETTINGS) {
                        SettingsScreen(
                            uiState = uiState,
                            onBack = { navController.popBackStack() },
                            onSaveProvider = viewModel::saveProvider,
                            onClearProviderKey = viewModel::clearProviderKey,
                            onToggleProviderEnabled = viewModel::toggleProviderEnabled,
                            onMoveProvider = viewModel::moveProvider,
                            onDeleteProvider = viewModel::deleteProvider,
                            onFetchModels = viewModel::fetchModels,
                            onSelectModel = viewModel::selectProviderModel,
                            onTestProvider = viewModel::testProvider,
                            onSetFallbackApproved = viewModel::setAllowCrossProviderFallback,
                            onSetVoiceEngine = viewModel::setPreferredVoiceEngine,
                            onSetLanguageTag = viewModel::setLanguageTag,
                            onSetSpeechRate = viewModel::setSpeechRate,
                            onSetAutoSpeak = viewModel::setAutoSpeakReplies,
                            onSaveElevenLabs = viewModel::saveElevenLabsConfig,
                            onClearElevenLabsKey = viewModel::clearElevenLabsKey,
                            onTestVoice = viewModel::testVoiceNow,
                            onStartOrb = viewModel::startFloatingOrbSession,
                            onStopOrb = viewModel::stopFloatingOrbSession,
                            onSetWakeWordOptIn = viewModel::setWakeWordOptIn,
                            onRequestMicPermission = {
                                micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            },
                            onRequestNotificationPermission = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            },
                            onOpenOverlaySettings = viewModel::openOverlaySettings,
                            onRequestContactsPermission = {
                                contactsLauncher.launch(Manifest.permission.READ_CONTACTS)
                            },
                            onOpenAccessibilitySettings = viewModel::openAccessibilitySettings,
                            onStopScreenAccess = viewModel::stopScreenAccessCompletely,
                            onOpenBatterySettings = viewModel::openBatterySettings,
                            onRequestCallRole = {
                                viewModel.createCallScreeningRoleIntent()?.let { roleIntent ->
                                    callRoleLauncher.launch(roleIntent)
                                }
                            },
                            onRequestAnswerCallsPermission = {
                                answerCallsLauncher.launch(Manifest.permission.ANSWER_PHONE_CALLS)
                            },
                            onTestAnswerCall = viewModel::testAnswerCallRoleAction,
                            onTestDeclineCall = viewModel::testDeclineCallRoleAction
                        )
                    }

                    composable(ROUTE_MEMORY) {
                        MemoryScreen(
                            uiState = uiState,
                            onBack = { navController.popBackStack() },
                            onSetSaveHistory = viewModel::setSaveChatHistory,
                            onAddFact = viewModel::addMemoryFact,
                            onUpdateFact = viewModel::updateMemoryFact,
                            onDeleteFact = viewModel::deleteMemoryFact,
                            onClearAllFacts = viewModel::clearAllMemory,
                            onClearChatHistory = viewModel::clearChatHistory,
                            onPrepareExport = viewModel::prepareExportMemoryJson,
                            onShareExportText = { json ->
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "JOYA AI Local Memory Export (No Keys)")
                                    putExtra(Intent.EXTRA_TEXT, json)
                                }
                                startActivity(Intent.createChooser(shareIntent, "Export JOYA Memory"))
                            },
                            onDismissExport = viewModel::dismissExportedJson
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshCapabilities()
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            Intent.ACTION_PROCESS_TEXT -> {
                val selected = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
                if (!selected.isNullOrBlank()) {
                    viewModel.handleIncomingSharedText(selected, "Selected Text")
                }
            }
            Intent.ACTION_SEND -> {
                val shared = intent.getStringExtra(Intent.EXTRA_TEXT)
                if (!shared.isNullOrBlank()) {
                    viewModel.handleIncomingSharedText(shared, "Android Share")
                }
            }
        }
    }

    companion object {
        const val ROUTE_HOME = "home"
        const val ROUTE_SETTINGS = "settings"
        const val ROUTE_MEMORY = "memory"
    }
}
