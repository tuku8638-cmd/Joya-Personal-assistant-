package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.MemoryFact
import com.example.ui.AssistantUiState
import com.example.ui.theme.JoyaCoralError
import com.example.ui.theme.JoyaHoloCyan
import com.example.ui.theme.JoyaObsidian
import com.example.ui.theme.JoyaSurfaceCard
import com.example.ui.theme.JoyaSurfaceElevated

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemoryScreen(
    uiState: AssistantUiState,
    onBack: () -> Unit,
    onSetSaveHistory: (Boolean) -> Unit,
    onAddFact: (String, String) -> Unit,
    onUpdateFact: (String, String, String) -> Unit,
    onDeleteFact: (String) -> Unit,
    onClearAllFacts: () -> Unit,
    onClearChatHistory: () -> Unit,
    onPrepareExport: () -> Unit,
    onShareExportText: (String) -> Unit,
    onDismissExport: () -> Unit
) {
    var newFactText by remember { mutableStateOf("") }
    var editingFact by remember { mutableStateOf<MemoryFact?>(null) }

    val contextPreview = uiState.buildOutgoingContextPreview()

    Scaffold(
        containerColor = JoyaObsidian,
        topBar = {
            TopAppBar(
                title = { Text("Local Memory & Context") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("memory_back_button")) {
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
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Surface(
                    color = JoyaSurfaceCard,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, JoyaHoloCyan.copy(alpha = 0.5f))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("What Goes To Selected Provider", style = MaterialTheme.typography.titleMedium, color = JoyaHoloCyan)
                        Text(
                            "Target: ${contextPreview.providerName} (${contextPreview.modelId})",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            "Included: Mode (${contextPreview.mode.displayName}), ${contextPreview.memoryFacts.size} memory facts, ${contextPreview.recentMessagesCount} recent turns. Screen captures & API keys are NEVER included unless explicitly approved.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Save Chat History Locally", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Stored only on-device in private Room DB.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = uiState.settings.saveChatHistory,
                                onCheckedChange = onSetSaveHistory
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = onPrepareExport,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Filled.Download, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Export (No Keys)")
                            }
                            OutlinedButton(
                                onClick = onClearChatHistory,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Clear Chats", color = JoyaCoralError)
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Remember This Facts (${uiState.memoryFacts.size})", style = MaterialTheme.typography.titleMedium)
                            if (uiState.memoryFacts.isNotEmpty()) {
                                TextButton(onClick = onClearAllFacts) {
                                    Text("Forget All", color = JoyaCoralError)
                                }
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = newFactText,
                                onValueChange = { newFactText = it },
                                placeholder = { Text("Add a fact for JOYA to remember…") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {
                                    if (newFactText.isNotBlank()) {
                                        onAddFact(newFactText, "Personal")
                                        newFactText = ""
                                    }
                                }
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = "Save memory fact")
                            }
                        }
                    }
                }
            }

            items(uiState.memoryFacts, key = { it.id }) { fact ->
                Surface(
                    color = JoyaSurfaceElevated,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(fact.category, style = MaterialTheme.typography.labelSmall, color = JoyaHoloCyan)
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(fact.content, style = MaterialTheme.typography.bodyLarge)
                        }
                        IconButton(onClick = { editingFact = fact }) {
                            Icon(Icons.Filled.Edit, contentDescription = "Edit fact")
                        }
                        IconButton(onClick = { onDeleteFact(fact.id) }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete fact", tint = JoyaCoralError)
                        }
                    }
                }
            }
        }
    }

    editingFact?.let { fact ->
        var editedText by remember(fact.id) { mutableStateOf(fact.content) }
        var editedCat by remember(fact.id) { mutableStateOf(fact.category) }
        AlertDialog(
            onDismissRequest = { editingFact = null },
            title = { Text("Edit Saved Memory") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = editedCat,
                        onValueChange = { editedCat = it },
                        label = { Text("Category") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editedText,
                        onValueChange = { editedText = it },
                        label = { Text("Fact") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onUpdateFact(fact.id, editedText, editedCat)
                    editingFact = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { editingFact = null }) { Text("Cancel") }
            }
        )
    }

    uiState.exportedMemoryJson?.let { json ->
        AlertDialog(
            onDismissRequest = onDismissExport,
            title = { Text("Secret-Free Memory Export") },
            text = {
                Text(
                    text = json,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.verticalScroll(rememberScrollState())
                )
            },
            confirmButton = {
                Button(onClick = {
                    onShareExportText(json)
                    onDismissExport()
                }) { Text("Share JSON") }
            },
            dismissButton = {
                TextButton(onClick = onDismissExport) { Text("Close") }
            }
        )
    }
}
