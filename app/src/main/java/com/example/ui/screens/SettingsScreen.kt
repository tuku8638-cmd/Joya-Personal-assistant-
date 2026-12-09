package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.model.AiProviderConfig
import com.example.model.KeyStorageMode
import com.example.model.VoiceEngineType
import com.example.ui.AssistantUiState
import com.example.ui.theme.JoyaAmberWarn
import com.example.ui.theme.JoyaCoralError
import com.example.ui.theme.JoyaHoloCyan
import com.example.ui.theme.JoyaMintSuccess
import com.example.ui.theme.JoyaObsidian
import com.example.ui.theme.JoyaSurfaceCard
import com.example.ui.theme.JoyaSurfaceElevated

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    uiState: AssistantUiState,
    onBack: () -> Unit,
    onSaveProvider: (
        id: String?,
        name: String,
        baseUrl: String,
        modelId: String,
        isEnabled: Boolean,
        newApiKey: String?,
        storageMode: KeyStorageMode
    ) -> Unit,
    onClearProviderKey: (String) -> Unit,
    onToggleProviderEnabled: (String, Boolean) -> Unit,
    onMoveProvider: (String, Boolean) -> Unit,
    onDeleteProvider: (String) -> Unit,
    onFetchModels: (String) -> Unit,
    onSelectModel: (String, String) -> Unit,
    onTestProvider: (String) -> Unit,
    onSetFallbackApproved: (Boolean) -> Unit,
    onSetVoiceEngine: (VoiceEngineType) -> Unit,
    onSetLanguageTag: (String) -> Unit,
    onSetSpeechRate: (Float) -> Unit,
    onSetAutoSpeak: (Boolean) -> Unit,
    onSaveElevenLabs: (voiceId: String, modelId: String, apiKey: String?, storageMode: KeyStorageMode) -> Unit,
    onClearElevenLabsKey: () -> Unit,
    onTestVoice: () -> Unit,
    onStartOrb: () -> Unit,
    onStopOrb: () -> Unit,
    onSetWakeWordOptIn: (Boolean) -> Unit,
    onRequestMicPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onRequestContactsPermission: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onStopScreenAccess: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onRequestCallRole: () -> Unit,
    onRequestAnswerCallsPermission: () -> Unit,
    onTestAnswerCall: () -> Unit,
    onTestDeclineCall: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var editingProvider by remember { mutableStateOf<AiProviderConfig?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = JoyaObsidian,
        topBar = {
            TopAppBar(
                title = { Text("JOYA Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("settings_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = JoyaObsidian,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                ),
                modifier = Modifier.statusBarsPadding()
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
        ) {
            TabRow(selectedTabIndex = selectedTab, containerColor = JoyaSurfaceCard) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("AI Providers") },
                    modifier = Modifier.testTag("tab_ai_providers")
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Voice") },
                    modifier = Modifier.testTag("tab_voice")
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = { Text("Orb & Roles") },
                    modifier = Modifier.testTag("tab_orb_roles")
                )
            }

            when (selectedTab) {
                0 -> AiProvidersTab(
                    uiState = uiState,
                    onAddClick = { showAddDialog = true },
                    onEditClick = { editingProvider = it },
                    onClearKey = onClearProviderKey,
                    onToggleEnabled = onToggleProviderEnabled,
                    onMove = onMoveProvider,
                    onDelete = onDeleteProvider,
                    onFetchModels = onFetchModels,
                    onSelectModel = onSelectModel,
                    onTest = onTestProvider,
                    onSetFallbackApproved = onSetFallbackApproved
                )
                1 -> VoiceTab(
                    uiState = uiState,
                    onSetVoiceEngine = onSetVoiceEngine,
                    onSetLanguageTag = onSetLanguageTag,
                    onSetSpeechRate = onSetSpeechRate,
                    onSetAutoSpeak = onSetAutoSpeak,
                    onSaveElevenLabs = onSaveElevenLabs,
                    onClearElevenLabsKey = onClearElevenLabsKey,
                    onTestVoice = onTestVoice
                )
                2 -> OrbAndPermissionsTab(
                    uiState = uiState,
                    onStartOrb = onStartOrb,
                    onStopOrb = onStopOrb,
                    onSetWakeWordOptIn = onSetWakeWordOptIn,
                    onRequestMicPermission = onRequestMicPermission,
                    onRequestNotificationPermission = onRequestNotificationPermission,
                    onOpenOverlaySettings = onOpenOverlaySettings,
                    onRequestContactsPermission = onRequestContactsPermission,
                    onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                    onStopScreenAccess = onStopScreenAccess,
                    onOpenBatterySettings = onOpenBatterySettings,
                    onRequestCallRole = onRequestCallRole,
                    onRequestAnswerCallsPermission = onRequestAnswerCallsPermission,
                    onTestAnswerCall = onTestAnswerCall,
                    onTestDeclineCall = onTestDeclineCall
                )
            }
        }
    }

    if (showAddDialog || editingProvider != null) {
        ProviderEditorDialog(
            initial = editingProvider,
            onDismiss = {
                showAddDialog = false
                editingProvider = null
            },
            onSave = { name, baseUrl, modelId, enabled, newKey, storageMode ->
                onSaveProvider(editingProvider?.id, name, baseUrl, modelId, enabled, newKey, storageMode)
                showAddDialog = false
                editingProvider = null
            }
        )
    }
}

@Composable
private fun AiProvidersTab(
    uiState: AssistantUiState,
    onAddClick: () -> Unit,
    onEditClick: (AiProviderConfig) -> Unit,
    onClearKey: (String) -> Unit,
    onToggleEnabled: (String, Boolean) -> Unit,
    onMove: (String, Boolean) -> Unit,
    onDelete: (String) -> Unit,
    onFetchModels: (String) -> Unit,
    onSelectModel: (String, String) -> Unit,
    onTest: (String) -> Unit,
    onSetFallbackApproved: (Boolean) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Surface(
                color = JoyaSurfaceCard,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Approve Cross-Provider Fallback", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "If disabled, JOYA stops on error and never sends your conversation to another provider.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = uiState.settings.allowCrossProviderFallback,
                            onCheckedChange = onSetFallbackApproved,
                            modifier = Modifier.testTag("fallback_approval_switch")
                        )
                    }
                    Button(
                        onClick = onAddClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("add_provider_button")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Add OpenAI-Compatible HTTPS Provider")
                    }
                }
            }
        }

        itemsIndexed(uiState.providers, key = { _, p -> p.id }) { index, provider ->
            var freeOnly by remember(provider.id) { mutableStateOf(false) }
            val isBusy = provider.id in uiState.providerBusyIds
            val statusMsg = uiState.providerMessages[provider.id]

            Surface(
                color = JoyaSurfaceElevated,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(
                    1.dp,
                    if (provider.isEnabled) MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(provider.name, style = MaterialTheme.typography.titleMedium)
                            Text(provider.baseUrl, style = MaterialTheme.typography.labelSmall, color = JoyaHoloCyan)
                            Text(
                                "Key: ${provider.maskedKey} • ${provider.storageMode.label}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (provider.hasKey) JoyaMintSuccess else JoyaAmberWarn
                            )
                        }
                        Switch(
                            checked = provider.isEnabled,
                            onCheckedChange = { onToggleEnabled(provider.id, it) }
                        )
                    }

                    Text(
                        text = "Active Model: ${provider.modelId}" +
                            (provider.lastLatencyMs?.let { " • Last Ping: ${it} ms" } ?: ""),
                        style = MaterialTheme.typography.bodyMedium
                    )

                    statusMsg?.let { msg ->
                        Text(msg, style = MaterialTheme.typography.labelSmall, color = JoyaHoloCyan)
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { onTest(provider.id) },
                            enabled = !isBusy,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.Speed, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (isBusy) "Testing…" else "Test Speed")
                        }
                        OutlinedButton(
                            onClick = { onFetchModels(provider.id) },
                            enabled = !isBusy,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Fetch Models")
                        }
                    }

                    if (provider.cachedModels.isNotEmpty()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            FilterChip(
                                selected = freeOnly,
                                onClick = { freeOnly = !freeOnly },
                                label = { Text("Free models only") }
                            )
                            Text(
                                "${provider.cachedModels.count { !freeOnly || it.isFree }} shown",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }

                        val shownModels = provider.cachedModels.filter { !freeOnly || it.isFree }.take(12)
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            shownModels.forEach { model ->
                                val selected = model.id == provider.modelId
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                                            else JoyaSurfaceCard,
                                            RoundedCornerShape(8.dp)
                                        )
                                        .clickable { onSelectModel(provider.id, model.id) }
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = model.id,
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (model.isFree) {
                                        Text("FREE", style = MaterialTheme.typography.labelSmall, color = JoyaMintSuccess)
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row {
                            IconButton(onClick = { onMove(provider.id, true) }, enabled = index > 0) {
                                Icon(Icons.Filled.ArrowUpward, contentDescription = "Move up")
                            }
                            IconButton(
                                onClick = { onMove(provider.id, false) },
                                enabled = index < uiState.providers.lastIndex
                            ) {
                                Icon(Icons.Filled.ArrowDownward, contentDescription = "Move down")
                            }
                            IconButton(onClick = { onEditClick(provider) }) {
                                Icon(Icons.Filled.Edit, contentDescription = "Edit provider")
                            }
                            if (provider.hasKey) {
                                IconButton(onClick = { onClearKey(provider.id) }) {
                                    Icon(Icons.Filled.Key, contentDescription = "Clear key", tint = JoyaAmberWarn)
                                }
                            }
                        }
                        IconButton(onClick = { onDelete(provider.id) }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete provider", tint = JoyaCoralError)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProviderEditorDialog(
    initial: AiProviderConfig?,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        baseUrl: String,
        modelId: String,
        isEnabled: Boolean,
        newApiKey: String?,
        storageMode: KeyStorageMode
    ) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var baseUrl by remember { mutableStateOf(initial?.baseUrl ?: "https://") }
    var modelId by remember { mutableStateOf(initial?.modelId ?: "openrouter/free") }
    var apiKey by remember { mutableStateOf("") }
    var enabled by remember { mutableStateOf(initial?.isEnabled ?: true) }
    var storageMode by remember { mutableStateOf(initial?.storageMode ?: KeyStorageMode.SESSION_ONLY) }
    var urlError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add AI Provider" else "Edit ${initial.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Provider Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = {
                        baseUrl = it
                        urlError = null
                    },
                    label = { Text("HTTPS Base URL") },
                    singleLine = true,
                    isError = urlError != null,
                    supportingText = {
                        val msg = urlError ?: if (initial != null && baseUrl.trim() != initial.baseUrl) {
                            "Changing base URL automatically wipes the saved key."
                        } else null
                        msg?.let { Text(it) }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = modelId,
                    onValueChange = { modelId = it },
                    label = { Text("Model ID (editable)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = {
                        Text(
                            if (initial?.hasKey == true) "API Key (leave blank to keep ${initial.maskedKey})"
                            else "API Key (masked)"
                        )
                    },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Credential Storage Mode:", style = MaterialTheme.typography.labelMedium)
                KeyStorageMode.entries.forEach { mode ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { storageMode = mode }
                    ) {
                        RadioButton(selected = storageMode == mode, onClick = { storageMode = mode })
                        Text(mode.label, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (!baseUrl.trim().startsWith("https://", ignoreCase = true)) {
                        urlError = "Must start with https://"
                    } else {
                        onSave(name, baseUrl, modelId, enabled, apiKey.takeIf { it.isNotBlank() }, storageMode)
                    }
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun VoiceTab(
    uiState: AssistantUiState,
    onSetVoiceEngine: (VoiceEngineType) -> Unit,
    onSetLanguageTag: (String) -> Unit,
    onSetSpeechRate: (Float) -> Unit,
    onSetAutoSpeak: (Boolean) -> Unit,
    onSaveElevenLabs: (String, String, String?, KeyStorageMode) -> Unit,
    onClearElevenLabsKey: () -> Unit,
    onTestVoice: () -> Unit
) {
    val vs = uiState.voiceSettings
    var elVoiceId by remember(vs.elevenLabsVoiceId) { mutableStateOf(vs.elevenLabsVoiceId) }
    var elModelId by remember(vs.elevenLabsModelId) { mutableStateOf(vs.elevenLabsModelId) }
    var elKey by remember { mutableStateOf("") }
    var elStorage by remember(vs.elevenLabsStorageMode) { mutableStateOf(vs.elevenLabsStorageMode) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Surface(
                color = JoyaSurfaceCard,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Voice Engine & Playback", style = MaterialTheme.typography.titleMedium)
                    Text("Status: ${uiState.voiceEngineStatus}", style = MaterialTheme.typography.labelSmall, color = JoyaHoloCyan)

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        VoiceEngineType.entries.forEach { engine ->
                            FilterChip(
                                selected = vs.preferredEngine == engine,
                                onClick = { onSetVoiceEngine(engine) },
                                label = { Text(engine.label) }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Auto-speak JOYA replies", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = uiState.settings.autoSpeakReplies,
                            onCheckedChange = onSetAutoSpeak
                        )
                    }

                    Text("Speech Rate: ${String.format("%.2f", vs.speechRate)}x", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = vs.speechRate,
                        onValueChange = onSetSpeechRate,
                        valueRange = 0.6f..1.5f
                    )

                    Button(
                        onClick = onTestVoice,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("test_voice_button")
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Test Voice (Auto-fallbacks to Android TTS if ElevenLabs fails)")
                    }
                }
            }
        }

        item {
            Surface(
                color = JoyaSurfaceElevated,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("ElevenLabs Configuration", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Key: ${vs.maskedElevenLabsKey} (${vs.elevenLabsStorageMode.label})",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (vs.hasElevenLabsKey) JoyaMintSuccess else JoyaAmberWarn
                    )
                    OutlinedTextField(
                        value = elKey,
                        onValueChange = { elKey = it },
                        label = { Text("ElevenLabs API Key (masked)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = elVoiceId,
                        onValueChange = { elVoiceId = it },
                        label = { Text("Voice ID (editable)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = elModelId,
                        onValueChange = { elModelId = it },
                        label = { Text("Model ID (editable)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    KeyStorageMode.entries.forEach { mode ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { elStorage = mode }
                        ) {
                            RadioButton(selected = elStorage == mode, onClick = { elStorage = mode })
                            Text(mode.label, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                onSaveElevenLabs(elVoiceId, elModelId, elKey.takeIf { it.isNotBlank() }, elStorage)
                                elKey = ""
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Save ElevenLabs")
                        }
                        if (vs.hasElevenLabsKey) {
                            OutlinedButton(onClick = onClearElevenLabsKey) {
                                Text("Clear Key", color = JoyaCoralError)
                            }
                        }
                    }
                }
            }
        }

        item {
            Surface(
                color = JoyaSurfaceCard,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Phone Available Languages", style = MaterialTheme.typography.titleMedium)
                    uiState.availableLanguages.forEach { lang ->
                        val selected = lang.tag.equals(vs.languageTag, ignoreCase = true)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                                    else Color.Transparent,
                                    RoundedCornerShape(8.dp)
                                )
                                .clickable { onSetLanguageTag(lang.tag) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(lang.displayName, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = if (lang.isSupportedOnDevice) "Available (${lang.tag})" else "Missing TTS pack",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (lang.isSupportedOnDevice) JoyaMintSuccess else JoyaAmberWarn
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OrbAndPermissionsTab(
    uiState: AssistantUiState,
    onStartOrb: () -> Unit,
    onStopOrb: () -> Unit,
    onSetWakeWordOptIn: (Boolean) -> Unit,
    onRequestMicPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onRequestContactsPermission: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onStopScreenAccess: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onRequestCallRole: () -> Unit,
    onRequestAnswerCallsPermission: () -> Unit,
    onTestAnswerCall: () -> Unit,
    onTestDeclineCall: () -> Unit
) {
    val caps = uiState.capabilities
    var showRoleRationale by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Surface(
                color = JoyaSurfaceElevated,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Floating JOYA Orb & Wake-Word", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Live Orb State: ${uiState.orbListeningState.label}",
                        style = MaterialTheme.typography.labelMedium,
                        color = JoyaHoloCyan
                    )
                    if (uiState.mediaActiveDuringListen) {
                        Text(
                            "Active media playback detected — audio focus & ducking handled automatically.",
                            style = MaterialTheme.typography.labelSmall,
                            color = JoyaAmberWarn
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Hands-free \"Hey Joya\" wake-word (Opt-in)", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Uses Android SpeechRecognizer continuous loop while orb is active.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Checkbox(
                            checked = uiState.settings.wakeWordOptIn,
                            onCheckedChange = onSetWakeWordOptIn
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onStartOrb,
                            enabled = !uiState.isOverlayRunning,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Start Floating Orb")
                        }
                        OutlinedButton(
                            onClick = onStopOrb,
                            enabled = uiState.isOverlayRunning,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Stop & Release Mic", color = JoyaCoralError)
                        }
                    }
                    OutlinedButton(onClick = onOpenBatterySettings, modifier = Modifier.fillMaxWidth()) {
                        Text("Check Battery Restrictions (Helps prevent OS killing orb)")
                    }
                }
            }
        }

        item {
            Surface(
                color = JoyaSurfaceCard,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Permissions & Screen Reader", style = MaterialTheme.typography.titleMedium)
                    PermissionRow("Microphone (Voice commands & wake-word)", caps.hasMicPermission, onRequestMicPermission)
                    PermissionRow("Notifications (Required for Pause/Stop bar)", caps.hasNotificationPermission, onRequestNotificationPermission)
                    PermissionRow("Display Over Other Apps (Floating Orb)", caps.hasOverlayPermission, onOpenOverlaySettings)
                    PermissionRow("Contacts (Match names for WhatsApp & Dialer)", caps.hasContactsPermission, onRequestContactsPermission)
                    PermissionRow("Screen Reader Accessibility (Optional)", caps.isAccessibilityEnabled, onOpenAccessibilitySettings)
                    if (caps.isAccessibilityEnabled) {
                        OutlinedButton(onClick = onStopScreenAccess, modifier = Modifier.fillMaxWidth()) {
                            Text("Stop Screen Reader Access Immediately", color = JoyaCoralError)
                        }
                    }
                }
            }
        }

        item {
            Surface(
                color = JoyaSurfaceCard,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Incoming Call Control & Android Role", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        caps.callControlSupportSummary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    uiState.lastScreenedCall?.let {
                        Text("Last call event: $it", style = MaterialTheme.typography.labelSmall, color = JoyaHoloCyan)
                    }
                    PermissionRow(
                        "Answer Phone Calls Permission",
                        caps.hasAnswerCallsPermission,
                        onRequestAnswerCallsPermission
                    )
                    if (caps.isCallScreeningRoleSupported && !caps.isCallScreeningRoleHeld) {
                        Button(onClick = { showRoleRationale = true }, modifier = Modifier.fillMaxWidth()) {
                            Text("Explain & Request Call Screening Role")
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onTestAnswerCall, modifier = Modifier.weight(1f)) {
                            Text("Test Answer API")
                        }
                        OutlinedButton(onClick = onTestDeclineCall, modifier = Modifier.weight(1f)) {
                            Text("Test Decline API")
                        }
                    }
                }
            }
        }
    }

    if (showRoleRationale) {
        AlertDialog(
            onDismissRequest = { showRoleRationale = false },
            title = { Text("Call Screening Role Change") },
            text = {
                Text(
                    "Granting Android's Call Screening role lets JOYA receive incoming call notifications without replacing your default dialer. You can revoke this anytime in Android Settings → Default apps."
                )
            },
            confirmButton = {
                Button(onClick = {
                    showRoleRationale = false
                    onRequestCallRole()
                }) {
                    Text("Continue")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRoleRationale = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun PermissionRow(
    label: String,
    granted: Boolean,
    onRequest: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = if (granted) "Granted" else "Not granted",
                style = MaterialTheme.typography.labelSmall,
                color = if (granted) JoyaMintSuccess else JoyaAmberWarn
            )
        }
        if (!granted) {
            OutlinedButton(onClick = onRequest) { Text("Grant") }
        }
    }
}
