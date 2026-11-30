package com.example.novacut.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.example.novacut.ui.localization.LocalNovaCutStrings
import com.example.ui.theme.CharcoalCard
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.GlassBorder

private data class TutorialGuide(
    val title: String,
    val badge: String,
    val icon: ImageVector,
    val steps: List<String>
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TutorialsScreen(onNavigateBack: () -> Unit) {
    val strings = LocalNovaCutStrings.current
    val guides = listOf(
        TutorialGuide(
            title = "Multi-Track Timeline & Precision Cuts",
            badge = "BASICS",
            icon = Icons.Filled.ContentCut,
            steps = listOf(
                "Tap Media to import MP4, MOV, MKV, WEBM videos or JPG/PNG/WebP images via Android Photo Picker.",
                "Tap the time ruler to position the blue playhead accurately, or use -1f / +1f frame step buttons.",
                "Select a clip and use Split, Trim In/Out, Merge, Freeze Frame, Duplicate, or Reorder.",
                "Tap 'All 9' on the timeline bar to reveal and lock/mute/hide all 9 video, overlay, text, and audio tracks."
            )
        ),
        TutorialGuide(
            title = "GPU Color Grading, Filters & Chroma Key",
            badge = "COLOR",
            icon = Icons.Filled.Tune,
            steps = listOf(
                "Open Effects to apply Cinematic, Vintage, Sepia, Warm, Cool, or B&W presets with Intensity control.",
                "Fine-tune Brightness, Contrast, Saturation, Exposure, Temperature, Tint, Sharpen, Blur, and Vignette.",
                "Use Before/After in the preview bar to compare against original footage instantly.",
                "Open Chroma Key on green-screen footage to adjust Similarity, Edge Softness, and Spill Reduction on GPU."
            )
        ),
        TutorialGuide(
            title = "Keyframe Animation & Transitions",
            badge = "MOTION",
            icon = Icons.Filled.Key,
            steps = listOf(
                "Move the playhead to the start of a clip, open Keyframes, choose Scale or Position, and tap Add ◆.",
                "Scrub forward in time, adjust the value, pick Ease In or Ease Out, and add a second keyframe.",
                "Use Transitions (Fade, Dissolve, Slide, Zoom, Wipe, Push, Blur, Rotate) with custom duration."
            )
        ),
        TutorialGuide(
            title = "Audio Studio, Voiceovers & Sound Effects",
            badge = "AUDIO",
            icon = Icons.Filled.GraphicEq,
            steps = listOf(
                "Record live AAC voiceovers right onto the Voiceover track with real-time level metering.",
                "Extract audio from any video clip into a separate audio track using Android native MediaExtractor.",
                "Drop built-in WAV Sound Effects (Whoosh, Pop, Sub Bass, Chime) and balance Video vs Music master faders."
            )
        ),
        TutorialGuide(
            title = "Smooth 1080p Export on 6GB RAM Devices",
            badge = "OPPO A53s 5G",
            icon = Icons.Filled.FileDownload,
            steps = listOf(
                "Keep Preview Quality at 720p Balanced while editing for zero frame drops and low memory usage.",
                "Export in 1080p H.264 + AAC at Medium (8 Mbps) or High (14 Mbps) for crisp YouTube/Reels output.",
                "Every exported MP4 is automatically verified for stream integrity and saved to Movies/NovaCut AI."
            )
        ),
        TutorialGuide(
            title = "Hybrid Offline + Optional Gemini AI",
            badge = "AI STUDIO",
            icon = Icons.Filled.AutoAwesome,
            steps = listOf(
                "Run Offline Media Analysis anytime with zero internet to detect quiet silences and visual scene cuts.",
                "Use on-device SpeechRecognizer to dictate subtitles directly onto the Captions track.",
                "Optionally enable Online Gemini AI in AI Studio for subtitle translation, caption rewriting, and titles."
            )
        )
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.tutorials) },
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
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(guides) { guide ->
                Card(
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, GlassBorder),
                    colors = CardDefaults.cardColors(containerColor = CharcoalCard)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(guide.icon, contentDescription = null, tint = ElectricViolet, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(guide.badge, style = MaterialTheme.typography.labelSmall, color = ElectricBlue)
                                Text(guide.title, style = MaterialTheme.typography.titleMedium)
                            }
                        }
                        guide.steps.forEachIndexed { idx, step ->
                            Text(
                                text = "${idx + 1}. $step",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}
