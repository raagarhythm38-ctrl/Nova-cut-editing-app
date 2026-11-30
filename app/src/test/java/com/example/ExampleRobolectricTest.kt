package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.novacut.audio.SoundEffectLibrary
import com.example.novacut.captions.TextOverlayBitmapRenderer
import com.example.novacut.core.DeviceCapabilityInspector
import com.example.novacut.data.NovaCutDatabase
import com.example.novacut.data.ProjectRepository
import com.example.novacut.domain.AspectRatioPreset
import com.example.novacut.domain.ClipEffects
import com.example.novacut.domain.FilterPreset
import com.example.novacut.domain.MediaClip
import com.example.novacut.domain.MediaType
import com.example.novacut.domain.TextLayer
import com.example.novacut.domain.TimelineOperations
import com.example.novacut.domain.TrackType
import com.example.novacut.storage.StorageManager
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `app name matches NovaCut AI`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("NovaCut AI", context.getString(R.string.app_name))
    }

    @Test
    fun `project repository persists, reloads, duplicates, renames, and recovers projects intact`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NovaCutDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = ProjectRepository(context, db.projectDao())
            var project = repo.createProject("Cinematic Vlog", AspectRatioPreset.RATIO_9_16, fps = 30)
            val clip = MediaClip(
                id = "c_persist",
                uriString = "file:///nonexistent_demo.mp4",
                displayName = "clip1.mp4",
                mediaType = MediaType.VIDEO,
                sourceDurationMs = 8_000L,
                effects = ClipEffects(brightness = 0.15f, filterPreset = FilterPreset.VINTAGE)
            )
            project = TimelineOperations.addClipToTrack(project, TrackType.MAIN_VIDEO, clip)
            project = TimelineOperations.addTextLayer(project, TextLayer(text = "Opening Title", startMs = 0L, endMs = 2_000L))
            repo.saveProject(project)

            val reloaded = repo.loadProject(project.id)
            assertNotNull(reloaded)
            assertEquals("Cinematic Vlog", reloaded!!.name)
            assertEquals(AspectRatioPreset.RATIO_9_16, reloaded.aspectRatio)
            assertEquals(1, reloaded.totalClipCount)
            assertEquals(FilterPreset.VINTAGE, reloaded.findClipById("c_persist")?.second?.effects?.filterPreset)
            assertTrue(reloaded.findClipById("c_persist")?.second?.isMissingFile == true)
            assertEquals(1, reloaded.textLayers.size)

            // Rename & Duplicate
            repo.renameProject(project.id, "Final Vlog Cut")
            assertEquals("Final Vlog Cut", repo.loadProject(project.id)?.name)

            val duplicated = repo.duplicateProject(project.id)
            assertNotNull(duplicated)
            assertEquals("Final Vlog Cut (Copy)", duplicated!!.name)

            // Delete
            repo.deleteProject(duplicated.id)
            assertEquals(null, repo.loadProject(duplicated.id))
        } finally {
            db.close()
        }
    }

    @Test
    fun `procedural WAV sound effect generator creates valid RIFF WAVE files`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val storage = StorageManager(context)
        val sfxLib = SoundEffectLibrary(storage)
        val wavFile = sfxLib.getOrGenerateWavFile(sfxLib.presets.first())
        assertTrue(wavFile.exists())
        assertTrue(wavFile.length() > 1000L)
        val header = wavFile.readBytes().take(4).toByteArray().decodeToString()
        assertEquals("RIFF", header)
    }

    @Test
    fun `text overlay bitmap renderer generates crisp bitmap for Media3 OverlayEffect`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val layer = TextLayer(text = "NovaCut AI", fontId = "space_grotesk", fontSizeSp = 28f)
        val bmp = TextOverlayBitmapRenderer.renderOverlayBitmap(context, layer, 720, 1280)
        assertEquals(720, bmp.width)
        assertEquals(1280, bmp.height)
        bmp.recycle()
    }

    @Test
    fun `device capability inspector returns valid RAM and storage diagnostics`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val caps = DeviceCapabilityInspector(context).inspect()
        assertTrue(caps.recommendedMaxVideoLayers in 2..4)
        val storage = StorageManager(context).getStorageSummary()
        assertTrue(storage.deviceTotalBytes >= 0L)
    }
}
