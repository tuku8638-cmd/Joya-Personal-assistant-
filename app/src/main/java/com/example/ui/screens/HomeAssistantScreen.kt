package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.RemoveRedEye
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.commands.InputSource
import com.example.model.AvatarState
import com.example.model.ChatMessage
import com.example.model.ConfirmationActionType
import com.example.model.ContactMatch
import com.example.model.JoyaMode
import com.example.model.MessageRole
import com.example.model.PendingConfirmation
import com.example.model.PendingDisambiguation
import com.example.model.ScreenCapturePreview
import com.example.ui.AssistantUiState
import com.example.ui.StreamingReplyState
import com.example.ui.components.HolographicAvatarStage
import com.example.ui.theme.JoyaCoralError
import com.example.ui.theme.JoyaHoloCyan
import com.example.ui.theme.JoyaMintSuccess
import com.example.ui.theme.JoyaObsidian
import com.example.ui.theme.JoyaOrchidRose
import com.example.ui.theme.JoyaSurfaceCard
import com.example.ui.theme.JoyaSurfaceElevated

@Composable
fun HomeAssistantScreen(
    uiState: AssistantUiState,
    onSelectMode: (JoyaMode) -> Unit,
    onSubmitText: (String) -> Unit,
    onStartVoice: () -> Unit,
    onInterrupt: () -> Unit,
    onConfirmAction: () -> Unit,
    onCancelAction: () -> Unit,
    onEditPendingDraft: (String, String) -> Unit,
    onSelectDisambiguatedContact: (ContactMatch) -> Unit,
    onCancelDisambiguation: () -> Unit,
    onRequestReadScreen: () -> Unit,
    onUpdateScreenPreview: (String) -> Unit,
    onDiscussScreenPreview: (String) -> Unit,
    onDiscardScreenPreview: () -> Unit,
    onStopScreenAccess: () -> Unit,
    onToggleFloatingOrb: () -> Unit,
    onOpenMemory: () -> Unit,
    onOpenSettings: () -> Unit,
    onRequestContactsPermission: () -> Unit,
    onDismissBanner: () -> Unit
) {
    var inputText by remember { mutableStateOf("") }
    var showContextDialog by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LaunchedEffect(uiState.messages.size, uiState.streamingReply?.text?.length) {
        val total = uiState.messages.size + if (uiState.streamingReply != null) 1 else 0
        if (total > 0) {
            listState.animateScrollToItem((total - 1).coerceAtLeast(0))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF0A0714), Color(0xFF130D28), Color(0xFF0A0714))
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        // Top Header Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "JOYA AI",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        color = JoyaSurfaceElevated,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .clickable { showContextDialog = true }
                            .testTag("context_preview_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Filled.Visibility,
                                contentDescription = "Inspect AI context",
                                tint = JoyaHoloCyan,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = uiState.activeProvider?.let { "${it.name} • ${it.modelId}" } ?: "Local Only",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onToggleFloatingOrb,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("orb_toggle_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.AutoAwesome,
                        contentDescription = if (uiState.isOverlayRunning) "Stop Floating Orb" else "Start Floating Orb",
                        tint = if (uiState.isOverlayRunning) JoyaHoloCyan else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onOpenMemory,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("memory_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Memory,
                        contentDescription = "Open Memory",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("settings_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Settings,
                        contentDescription = "Open Settings",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        // Mode Selector Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            JoyaMode.entries.forEach { mode ->
                val selected = mode == uiState.settings.activeMode
                FilterChip(
                    selected = selected,
                    onClick = { onSelectMode(mode) },
                    label = {
                        Text(
                            text = mode.displayName,
                            style = MaterialTheme.typography.labelMedium
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = if (mode == JoyaMode.EMOTIONAL_SUPPORT) {
                            JoyaOrchidRose.copy(alpha = 0.25f)
                        } else {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                        },
                        selectedLabelColor = if (mode == JoyaMode.EMOTIONAL_SUPPORT) {
                            JoyaOrchidRose
                        } else {
                            MaterialTheme.colorScheme.primary
                        }
                    ),
                    modifier = Modifier.testTag("mode_chip_${mode.name.lowercase()}")
                )
            }
        }

        // Optional status banner
        uiState.statusBanner?.let { banner ->
            Surface(
                color = JoyaSurfaceElevated,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, JoyaHoloCyan.copy(alpha = 0.5f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = banner,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismissBanner, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Filled.Close, contentDescription = "Dismiss banner", tint = Color.White)
                    }
                }
            }
        }

        // Responsive Split: Portrait keeps fixed Avatar on top + separate Scrollable Panel below;
        // Wide tablets place fixed Avatar on left + Scrollable Panel on right.
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp)
        ) {
            val isWide = maxWidth >= 680.dp

            if (isWide) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    HolographicAvatarStage(
                        avatarState = uiState.avatarState,
                        mode = uiState.settings.activeMode,
                        speakingIntensity = uiState.speakingIntensity,
                        isFreemodelHighlight = uiState.isFreemodelStreaming,
                        modifier = Modifier
                            .width(260.dp)
                            .fillMaxHeight()
                    )
                    ResponseColumnArea(
                        uiState = uiState,
                        listState = listState,
                        onConfirmAction = onConfirmAction,
                        onCancelAction = onCancelAction,
                        onEditPendingDraft = onEditPendingDraft,
                        onSelectDisambiguatedContact = onSelectDisambiguatedContact,
                        onCancelDisambiguation = onCancelDisambiguation,
                        onUpdateScreenPreview = onUpdateScreenPreview,
                        onDiscussScreenPreview = onDiscussScreenPreview,
                        onDiscardScreenPreview = onDiscardScreenPreview,
                        onStopScreenAccess = onStopScreenAccess,
                        onRequestContactsPermission = onRequestContactsPermission,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // FIXED height avatar box: long answers scroll independently below without moving JOYA.
                    HolographicAvatarStage(
                        avatarState = uiState.avatarState,
                        mode = uiState.settings.activeMode,
                        speakingIntensity = uiState.speakingIntensity,
                        isFreemodelHighlight = uiState.isFreemodelStreaming,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(188.dp)
                    )
                    ResponseColumnArea(
                        uiState = uiState,
                        listState = listState,
                        onConfirmAction = onConfirmAction,
                        onCancelAction = onCancelAction,
                        onEditPendingDraft = onEditPendingDraft,
                        onSelectDisambiguatedContact = onSelectDisambiguatedContact,
                        onCancelDisambiguation = onCancelDisambiguation,
                        onUpdateScreenPreview = onUpdateScreenPreview,
                        onDiscussScreenPreview = onDiscussScreenPreview,
                        onDiscardScreenPreview = onDiscardScreenPreview,
                        onStopScreenAccess = onStopScreenAccess,
                        onRequestContactsPermission = onRequestContactsPermission,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    )
                }
            }
        }

        // Live voice partial caption strip
        if (uiState.partialVoiceText.isNotBlank()) {
            Text(
                text = "Listening: \"${uiState.partialVoiceText}\"",
                style = MaterialTheme.typography.labelMedium,
                color = JoyaHoloCyan,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
            )
        }

        // Bottom Docked Input, Mic, Interrupt, and Read Screen Bar
        Surface(
            color = JoyaSurfaceCard,
            tonalElevation = 4.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("command_input_bar")
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        placeholder = {
                            Text(
                                "Type or speak in Hindi, English, Hinglish…",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(
                            onSend = {
                                if (inputText.isNotBlank()) {
                                    onSubmitText(inputText)
                                    inputText = ""
                                }
                            }
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                            focusedTextColor = MaterialTheme.colorScheme.onSurface,
                            unfocusedTextColor = MaterialTheme.colorScheme.onSurface
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("command_input_field")
                    )

                    val isBusy = uiState.isProcessing ||
                        uiState.streamingReply != null ||
                        uiState.avatarState == AvatarState.SPEAKING ||
                        uiState.avatarState == AvatarState.LISTENING

                    if (isBusy) {
                        IconButton(
                            onClick = onInterrupt,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .background(JoyaCoralError.copy(alpha = 0.2f))
                                .testTag("interrupt_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Stop,
                                contentDescription = "Interrupt JOYA",
                                tint = JoyaCoralError
                            )
                        }
                    }

                    IconButton(
                        onClick = onStartVoice,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .background(
                                if (uiState.avatarState == AvatarState.LISTENING) {
                                    JoyaHoloCyan.copy(alpha = 0.25f)
                                } else {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                                }
                            )
                            .testTag("mic_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Mic,
                            contentDescription = "Speak command",
                            tint = if (uiState.avatarState == AvatarState.LISTENING) JoyaHoloCyan else MaterialTheme.colorScheme.primary
                        )
                    }

                    IconButton(
                        onClick = {
                            if (inputText.isNotBlank()) {
                                onSubmitText(inputText)
                                inputText = ""
                            }
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                            .testTag("send_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Send message",
                            tint = JoyaObsidian
                        )
                    }
                }

                // Quick Actions Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QuickActionPill("Read screen", Icons.Filled.RemoveRedEye) {
                        onRequestReadScreen()
                    }
                    QuickActionPill("YouTube kholo", Icons.Filled.AutoAwesome) {
                        onSubmitText("YouTube kholo")
                    }
                    QuickActionPill("What do you remember?", Icons.Filled.Psychology) {
                        onSubmitText("What do you remember about me?")
                    }
                }
            }
        }
    }

    if (showContextDialog) {
        val preview = uiState.buildOutgoingContextPreview()
        AlertDialog(
            onDismissRequest = { showContextDialog = false },
            title = { Text("Context Shared With AI") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Provider: ${preview.providerName}", style = MaterialTheme.typography.bodyMedium)
                    Text("Model: ${preview.modelId}", style = MaterialTheme.typography.bodyMedium)
                    Text("Mode: ${preview.mode.displayName}", style = MaterialTheme.typography.bodyMedium)
                    Text("Language: ${preview.languageLabel}", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Cross-Provider Fallback: ${if (preview.fallbackApproved) "Approved" else "Blocked (Requires Settings approval)"}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        "Local Memory Facts (${preview.memoryFacts.size}): " +
                            if (preview.memoryFacts.isEmpty()) "None" else preview.memoryFacts.joinToString("; ") { it.content },
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text("Recent turns included: ${preview.recentMessagesCount}", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Screen preview: ${preview.includedScreenSnippet ?: "Not attached (screen content excluded from memory by default)"}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showContextDialog = false }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun ResponseColumnArea(
    uiState: AssistantUiState,
    listState: androidx.compose.foundation.lazy.LazyListState,
    onConfirmAction: () -> Unit,
    onCancelAction: () -> Unit,
    onEditPendingDraft: (String, String) -> Unit,
    onSelectDisambiguatedContact: (ContactMatch) -> Unit,
    onCancelDisambiguation: () -> Unit,
    onUpdateScreenPreview: (String) -> Unit,
    onDiscussScreenPreview: (String) -> Unit,
    onDiscardScreenPreview: () -> Unit,
    onStopScreenAccess: () -> Unit,
    onRequestContactsPermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Contacts permission quick helper when missing
        if (!uiState.capabilities.hasContactsPermission && uiState.pendingConfirmation != null) {
            OutlinedButton(
                onClick = onRequestContactsPermission,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Grant Contacts Permission to Match Numbers")
            }
        }

        uiState.pendingDisambiguation?.let { disambig ->
            DisambiguationCard(
                disambiguation = disambig,
                onSelect = onSelectDisambiguatedContact,
                onCancel = onCancelDisambiguation
            )
        }

        uiState.pendingConfirmation?.let { pending ->
            PendingConfirmationCard(
                pending = pending,
                onConfirm = onConfirmAction,
                onCancel = onCancelAction,
                onEditChanged = onEditPendingDraft
            )
        }

        uiState.screenPreview?.let { preview ->
            ScreenPreviewCard(
                preview = preview,
                onEditText = onUpdateScreenPreview,
                onAskJoya = onDiscussScreenPreview,
                onDiscard = onDiscardScreenPreview,
                onStopScreenAccess = onStopScreenAccess
            )
        }

        // Separate Scrollable Answer Panel
        Surface(
            color = JoyaSurfaceCard.copy(alpha = 0.72f),
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .testTag("response_scroll_panel")
        ) {
            if (uiState.messages.isEmpty() && uiState.streamingReply == null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "Namaste! Main JOYA hoon.",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Try \"YouTube kholo\", \"WhatsApp par Mom ko likho ki main 6 baje aaungi\", \"Mom ko call karo\", \"Read screen\", or ask anything in Hindi, English, or Hinglish.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(uiState.messages, key = { it.id }) { msg ->
                        ChatBubbleItem(msg)
                    }
                    uiState.streamingReply?.let { stream ->
                        item(key = "streaming_bubble") {
                            StreamingBubbleItem(stream)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatBubbleItem(msg: ChatMessage) {
    val isUser = msg.role == MessageRole.USER
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        Surface(
            color = if (isUser) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
            } else {
                JoyaSurfaceElevated
            },
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(
                1.dp,
                if (isUser) MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
            ),
            modifier = Modifier.widthIn(max = 520.dp)
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    text = msg.content,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )

                if (!isUser) {
                    val telemetryParts = buildList {
                        msg.providerName?.let { name ->
                            val modelPart = msg.modelUsed?.let { " ($it)" }.orEmpty()
                            add("$name$modelPart")
                        }
                        msg.voiceEngineUsed?.let { add("Voice: $it") }
                        msg.localLatencyMs?.let { add("Local: ${it}ms") }
                        msg.aiTtftMs?.let { add("AI TTFT: ${it}ms") }
                    }
                    if (telemetryParts.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = telemetryParts.joinToString(" • "),
                            style = MaterialTheme.typography.labelSmall,
                            color = JoyaHoloCyan
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StreamingBubbleItem(stream: StreamingReplyState) {
    Surface(
        color = JoyaSurfaceElevated,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, JoyaHoloCyan.copy(alpha = 0.65f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = stream.text,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Streaming • ${stream.providerName} (${stream.modelId})" +
                    (stream.ttftMs?.let { " • TTFT: ${it}ms" } ?: ""),
                style = MaterialTheme.typography.labelSmall,
                color = JoyaHoloCyan
            )
        }
    }
}

@Composable
private fun PendingConfirmationCard(
    pending: PendingConfirmation,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    onEditChanged: (String, String) -> Unit
) {
    var editing by remember(pending.requestId) { mutableStateOf(false) }
    var editedRecipient by remember(pending.requestId) { mutableStateOf(pending.recipientName) }
    var editedBody by remember(pending.requestId) { mutableStateOf(pending.draftBody ?: "") }

    Surface(
        color = Color(0xFF281748),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pending_confirmation_card")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (pending.actionType == ConfirmationActionType.WHATSAPP_DRAFT) {
                        "Confirm WhatsApp Draft"
                    } else {
                        "Confirm Opening Dialer"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                IconButton(onClick = { editing = !editing }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Filled.Edit, contentDescription = "Edit draft", tint = JoyaHoloCyan)
                }
            }

            if (editing) {
                OutlinedTextField(
                    value = editedRecipient,
                    onValueChange = { editedRecipient = it },
                    label = { Text("Recipient") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (pending.actionType == ConfirmationActionType.WHATSAPP_DRAFT) {
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedTextField(
                        value = editedBody,
                        onValueChange = { editedBody = it },
                        label = { Text("Message Draft") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Applying an edit cancels the pending spoken confirmation for safety.",
                    style = MaterialTheme.typography.labelSmall,
                    color = JoyaOrchidRose
                )
                Spacer(modifier = Modifier.height(6.dp))
                Button(
                    onClick = { onEditChanged(editedRecipient, editedBody) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Apply Edit & Cancel Confirmation")
                }
            } else {
                Text(
                    text = pending.summaryText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(vertical = 4.dp)
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onConfirm,
                        colors = ButtonDefaults.buttonColors(containerColor = JoyaMintSuccess, contentColor = JoyaObsidian),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("confirm_yes_button")
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Yes / Haan", fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = onCancel,
                        border = BorderStroke(1.dp, JoyaCoralError),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("confirm_no_button")
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = null, tint = JoyaCoralError, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("No / Nahi", color = JoyaCoralError, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun DisambiguationCard(
    disambiguation: PendingDisambiguation,
    onSelect: (ContactMatch) -> Unit,
    onCancel: () -> Unit
) {
    Surface(
        color = Color(0xFF221840),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.5.dp, JoyaHoloCyan),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("contact_disambiguation_card")
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Multiple contacts match \"${disambiguation.queryName}\"",
                    style = MaterialTheme.typography.titleMedium,
                    color = JoyaHoloCyan
                )
                IconButton(onClick = onCancel, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "Cancel selection", tint = Color.White)
                }
            }
            disambiguation.matches.forEach { contact ->
                Surface(
                    color = JoyaSurfaceElevated,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(contact) }
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.Phone, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(contact.displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text("${contact.phoneNumber} • ${contact.label}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScreenPreviewCard(
    preview: ScreenCapturePreview,
    onEditText: (String) -> Unit,
    onAskJoya: (String) -> Unit,
    onDiscard: () -> Unit,
    onStopScreenAccess: () -> Unit
) {
    var question by remember(preview.capturedAtMillis) { mutableStateOf("") }

    Surface(
        color = Color(0xFF1A1F3C),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.5.dp, JoyaHoloCyan),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("screen_preview_card")
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Screen Text Preview (${preview.sourceLabel})",
                    style = MaterialTheme.typography.titleMedium,
                    color = JoyaHoloCyan
                )
                TextButton(onClick = onStopScreenAccess) {
                    Text("Stop Access", color = JoyaCoralError)
                }
            }
            Text(
                text = "Not saved to long-term memory. Skipped ${preview.skippedSensitiveCount} sensitive/password fields.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = preview.text,
                onValueChange = onEditText,
                label = { Text("Captured / Shared Text (Editable before AI)") },
                maxLines = 4,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = question,
                onValueChange = { question = it },
                placeholder = { Text("Ask JOYA about this screen (optional)…") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { onAskJoya(question) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Share With AI")
                }
                OutlinedButton(
                    onClick = onDiscard,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Discard")
                }
            }
        }
    }
}

@Composable
private fun QuickActionPill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(JoyaSurfaceElevated)
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}
