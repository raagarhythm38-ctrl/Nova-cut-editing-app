package com.example.novacut.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import com.example.R
import com.example.novacut.ai.OnlineAiStreamState
import com.example.novacut.ai.OnlineAiTaskType
import com.example.novacut.core.TimeFormatters
import com.example.novacut.editor.AiStudioViewModel
import com.example.novacut.ui.localization.LocalNovaCutStrings
import com.example.ui.theme.CharcoalCard
import com.example.ui.theme.CharcoalElevated
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import java.util.Locale

@UnstableApi
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiStudioScreen(
    projectId: String?,
    viewModel: AiStudioViewModel,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val strings = LocalNovaCutStrings.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val offlineLoading by viewModel.offlineLoading.collectAsStateWithLifecycle()
    val offlineReport by viewModel.offlineReport.collectAsStateWithLifecycle()
    val selectedTask by viewModel.selectedOnlineTask.collectAsStateWithLifecycle()
    val onlineState by viewModel.onlineState.collectAsStateWithLifecycle()
    val speechStatus by viewModel.speechStatus.collectAsStateWithLifecycle()
    val transcript by viewModel.capturedTranscript.collectAsStateWithLifecycle()

    var promptInput by remember { mutableStateOf("") }
    var targetLanguage by remember { mutableStateOf("Hindi") }
    var showConsentDialog by remember { mutableStateOf(false) }

    LaunchedEffect(projectId) {
        viewModel.loadContextProject(projectId)
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) viewModel.startSpeechDictation(Locale.getDefault().toLanguageTag())
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.aiStudio) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.back)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = CharcoalCard)
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Hero Banner
            item {
                Card(
                    modifier = Modifier.fillMaxWidth().height(138.dp),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, GlassBorder)
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Image(
                            painter = painterResource(id = R.drawable.img_ai_studio_banner_1796039355717),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(Color(0xEE080912), Color(0x99080912), Color(0x33080912))
                                    )
                                )
                        )
                        Column(
                            modifier = Modifier.fillMaxSize().padding(16.dp),
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text("Hybrid AI Studio", style = MaterialTheme.typography.headlineMedium, color = Color.White)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "100% offline on-device analysis + optional cloud Gemini assistance (no API key or subscription required).",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // OFFLINE ON-DEVICE AI SECTION
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, StatusSuccess.copy(alpha = 0.45f)),
                    colors = CardDefaults.cardColors(containerColor = CharcoalCard)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.CloudOff, contentDescription = null, tint = StatusSuccess)
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(strings.offlineAi, style = MaterialTheme.typography.titleLarge)
                                Text(
                                    "Runs completely locally on device — zero internet, zero data upload.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StatusSuccess
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = viewModel::runOfflineAnalysis,
                                enabled = !offlineLoading,
                                modifier = Modifier.weight(1f).testTag("run_offline_analysis_btn"),
                                colors = ButtonDefaults.buttonColors(containerColor = ElectricViolet)
                            ) {
                                Icon(Icons.Filled.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (offlineLoading) "Analyzing..." else "Analyze Media")
                            }

                            OutlinedButton(
                                onClick = {
                                    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                                        PackageManager.PERMISSION_GRANTED
                                    if (granted) {
                                        viewModel.startSpeechDictation(Locale.getDefault().toLanguageTag())
                                    } else {
                                        micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                },
                                modifier = Modifier.weight(1f).testTag("offline_speech_dictation_btn")
                            ) {
                                Icon(Icons.Filled.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Dictate Captions")
                            }
                        }

                        if (!viewModel.isSpeechAvailable) {
                            Text(
                                "Note: On-device Android SpeechRecognizer engine is not available on this device.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        if (!speechStatus.isNullOrBlank()) {
                            Text(speechStatus.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = ElectricBlue)
                        }
                        if (transcript.isNotBlank()) {
                            Surface(color = CharcoalElevated, shape = RoundedCornerShape(10.dp)) {
                                Text(
                                    text = "Captured Speech: \"$transcript\"",
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.fillMaxWidth().padding(10.dp)
                                )
                            }
                        }

                        offlineReport?.let { report ->
                            Surface(color = CharcoalElevated, shape = RoundedCornerShape(12.dp)) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text("Local Report: ${report.clipName}", style = MaterialTheme.typography.titleMedium, color = ElectricBlue)
                                    Text(
                                        "Silent Pauses Detected: ${report.silentSegments.size} • Scene Changes Detected: ${report.sceneCuts.size}",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                    if (report.silentSegments.isNotEmpty()) {
                                        Text(
                                            "Silences: " + report.silentSegments.take(4).joinToString {
                                                "${TimeFormatters.formatDurationShort(it.startMs)}–${TimeFormatters.formatDurationShort(it.endMs)}"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    report.localSuggestions.forEach { tip ->
                                        Text("• $tip", style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // OPTIONAL ONLINE GEMINI AI SECTION
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, ElectricViolet.copy(alpha = 0.5f)),
                    colors = CardDefaults.cardColors(containerColor = CharcoalCard)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = ElectricViolet)
                                Spacer(Modifier.width(8.dp))
                                Column {
                                    Text(strings.onlineGeminiAi, style = MaterialTheme.typography.titleLarge)
                                    Text(
                                        "Optional • Requires internet • No API key needed (Firebase AI Logic)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ElectricBlue
                                    )
                                }
                            }
                            Switch(
                                checked = settings.onlineAiEnabled,
                                onCheckedChange = { wantEnable ->
                                    if (wantEnable) {
                                        if (settings.onlineAiConsentAccepted) {
                                            viewModel.enableOnlineAiWithConsent()
                                        } else {
                                            showConsentDialog = true
                                        }
                                    } else {
                                        viewModel.disableOnlineAi()
                                    }
                                },
                                modifier = Modifier.testTag("toggle_online_ai_switch")
                            )
                        }

                        if (!settings.onlineAiEnabled) {
                            Surface(color = CharcoalElevated, shape = RoundedCornerShape(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Filled.PrivacyTip, contentDescription = null, tint = ElectricBlue)
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        "Online Gemini AI is currently OFF. All editing works 100% offline. Toggle ON to use Gemini for subtitle translation, caption rewriting, titles, descriptions, and editing advice.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        } else {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(OnlineAiTaskType.entries) { task ->
                                    FilterChip(
                                        selected = selectedTask == task,
                                        onClick = { viewModel.selectOnlineTask(task) },
                                        label = { Text(task.title, style = MaterialTheme.typography.labelSmall) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = ElectricViolet,
                                            selectedLabelColor = Color.White
                                        )
                                    )
                                }
                            }

                            Text(
                                selectedTask.subtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            if (selectedTask == OnlineAiTaskType.SUBTITLE_TRANSLATION) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf("Hindi", "English", "Spanish", "French", "Japanese").forEach { lang ->
                                        FilterChip(
                                            selected = targetLanguage == lang,
                                            onClick = { targetLanguage = lang },
                                            label = { Text(lang, style = MaterialTheme.typography.labelSmall) }
                                        )
                                    }
                                }
                            }

                            OutlinedTextField(
                                value = promptInput,
                                onValueChange = { promptInput = it },
                                label = { Text("Enter captions, topic, or editing question") },
                                minLines = 2,
                                maxLines = 4,
                                modifier = Modifier.fillMaxWidth().testTag("online_ai_prompt_input")
                            )

                            Button(
                                onClick = { viewModel.runOnlineGeminiTask(promptInput, targetLanguage) },
                                enabled = onlineState !is OnlineAiStreamState.Loading,
                                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("run_online_ai_btn"),
                                colors = ButtonDefaults.buttonColors(containerColor = ElectricViolet)
                            ) {
                                if (onlineState is OnlineAiStreamState.Loading) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                                Spacer(Modifier.width(8.dp))
                                Text("Run ${selectedTask.title}", fontWeight = FontWeight.Bold)
                            }

                            when (val st = onlineState) {
                                is OnlineAiStreamState.Streaming -> {
                                    Surface(color = CharcoalElevated, shape = RoundedCornerShape(12.dp)) {
                                        Text(
                                            text = st.text,
                                            style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier.fillMaxWidth().padding(12.dp)
                                        )
                                    }
                                }
                                is OnlineAiStreamState.Success -> {
                                    Surface(
                                        color = CharcoalElevated,
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.45f))
                                    ) {
                                        Text(
                                            text = st.text,
                                            style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier.fillMaxWidth().padding(12.dp)
                                        )
                                    }
                                }
                                is OnlineAiStreamState.Error -> {
                                    Surface(
                                        color = StatusError.copy(alpha = 0.14f),
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, StatusError)
                                    ) {
                                        Text(
                                            text = st.message,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = StatusError,
                                            modifier = Modifier.fillMaxWidth().padding(12.dp)
                                        )
                                    }
                                }
                                else -> Unit
                            }
                        }
                    }
                }
            }
        }
    }

    if (showConsentDialog) {
        AlertDialog(
            onDismissRequest = { showConsentDialog = false },
            title = { Text("Online AI Data Processing Notice") },
            text = {
                Text(
                    "When Online Gemini AI is enabled, ONLY the text prompt, caption text, and basic timeline metadata (clip names, durations, aspect ratio) you explicitly submit are sent over HTTPS to Google Gemini via Firebase AI Logic. Your raw video, photo, and audio files stay strictly on your device and are never uploaded automatically. You can turn this off anytime."
                )
            },
            confirmButton = {
                Button(onClick = {
                    showConsentDialog = false
                    viewModel.enableOnlineAiWithConsent()
                }) { Text("Enable Online AI") }
            },
            dismissButton = {
                TextButton(onClick = { showConsentDialog = false }) { Text("Stay Offline") }
            }
        )
    }
}
