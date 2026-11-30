package com.example.novacut.data

import android.content.Context
import android.net.Uri
import android.util.Log
import com.example.novacut.domain.AspectRatioPreset
import com.example.novacut.domain.ProjectDocument
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class ProjectRepository(
    private val context: Context,
    private val projectDao: ProjectDao
) {
    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val documentAdapter = moshi.adapter(ProjectDocument::class.java)

    private val projectsDir: File
        get() = File(context.filesDir, "projects").apply { if (!exists()) mkdirs() }

    val allProjects: Flow<List<ProjectEntity>> = projectDao.observeAllProjects()
    val draftProjects: Flow<List<ProjectEntity>> = projectDao.observeDraftProjects()

    suspend fun createProject(
        name: String,
        aspectRatio: AspectRatioPreset = AspectRatioPreset.RATIO_16_9,
        fps: Int = 30
    ): ProjectDocument = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val doc = ProjectDocument(
            id = UUID.randomUUID().toString(),
            name = name.ifBlank { "Untitled Project" },
            aspectRatio = aspectRatio,
            frameRate = fps,
            createdAt = now,
            updatedAt = now,
            isDraft = true
        )
        saveProject(doc, thumbnailPath = null)
        doc
    }

    suspend fun saveProject(
        document: ProjectDocument,
        thumbnailPath: String? = null
    ) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val updatedDoc = document.copy(updatedAt = now)
        val file = projectFile(updatedDoc.id)
        val tmpFile = File(projectsDir, "${updatedDoc.id}.tmp.json")
        tmpFile.writeText(documentAdapter.toJson(updatedDoc))
        if (!tmpFile.renameTo(file)) {
            file.writeText(tmpFile.readText())
            tmpFile.delete()
        }
        // Remove recovery autosave after clean manual/normal save
        autosaveFile(updatedDoc.id).delete()

        val existing = projectDao.getById(updatedDoc.id)
        val resolvedThumb = thumbnailPath ?: existing?.thumbnailPath

        projectDao.upsert(
            ProjectEntity(
                id = updatedDoc.id,
                name = updatedDoc.name,
                aspectRatio = updatedDoc.aspectRatio.name,
                durationMs = updatedDoc.totalDurationMs,
                clipCount = updatedDoc.totalClipCount,
                thumbnailPath = resolvedThumb,
                projectFilePath = file.absolutePath,
                isDraft = updatedDoc.isDraft,
                createdAt = updatedDoc.createdAt,
                updatedAt = now
            )
        )
    }

    suspend fun writeAutosaveSnapshot(document: ProjectDocument) = withContext(Dispatchers.IO) {
        runCatching {
            val file = autosaveFile(document.id)
            file.writeText(documentAdapter.toJson(document.copy(updatedAt = System.currentTimeMillis())))
        }.onFailure {
            Log.w(TAG, "Autosave write failed: ${it.message}")
        }
    }

    suspend fun hasRecoverySnapshot(projectId: String): Boolean = withContext(Dispatchers.IO) {
        val auto = autosaveFile(projectId)
        val main = projectFile(projectId)
        auto.exists() && (!main.exists() || auto.lastModified() > main.lastModified())
    }

    suspend fun loadProject(projectId: String, preferRecovery: Boolean = false): ProjectDocument? =
        withContext(Dispatchers.IO) {
            val source = if (preferRecovery && autosaveFile(projectId).exists()) {
                autosaveFile(projectId)
            } else {
                projectFile(projectId).takeIf { it.exists() } ?: autosaveFile(projectId)
            }
            if (!source.exists()) return@withContext null
            val parsed = runCatching { documentAdapter.fromJson(source.readText()) }.getOrNull()
                ?: return@withContext null
            validateMediaAvailability(parsed)
        }

    suspend fun renameProject(projectId: String, newName: String) = withContext(Dispatchers.IO) {
        val cleanName = newName.trim().ifBlank { return@withContext }
        val loaded = loadProject(projectId)
        if (loaded != null) {
            saveProject(loaded.copy(name = cleanName))
        } else {
            projectDao.rename(projectId, cleanName, System.currentTimeMillis())
        }
    }

    suspend fun duplicateProject(projectId: String): ProjectDocument? = withContext(Dispatchers.IO) {
        val original = loadProject(projectId) ?: return@withContext null
        val originalEntity = projectDao.getById(projectId)
        val now = System.currentTimeMillis()
        val copy = original.copy(
            id = UUID.randomUUID().toString(),
            name = "${original.name} (Copy)",
            createdAt = now,
            updatedAt = now
        )
        saveProject(copy, thumbnailPath = originalEntity?.thumbnailPath)
        copy
    }

    suspend fun deleteProject(projectId: String) = withContext(Dispatchers.IO) {
        projectFile(projectId).delete()
        autosaveFile(projectId).delete()
        projectDao.deleteById(projectId)
    }

    private fun validateMediaAvailability(document: ProjectDocument): ProjectDocument {
        val validatedTracks = document.tracks.map { track ->
            track.copy(
                clips = track.clips.map { clip ->
                    val accessible = isUriAccessible(clip.uriString)
                    clip.copy(isMissingFile = !accessible)
                }
            )
        }
        return document.copy(tracks = validatedTracks)
    }

    private fun isUriAccessible(uriString: String): Boolean {
        return try {
            val uri = Uri.parse(uriString)
            if (uri.scheme == "file" || uri.scheme.isNullOrBlank()) {
                val path = uri.path ?: return false
                File(path).exists()
            } else {
                context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun projectFile(id: String): File = File(projectsDir, "$id.novacut.json")
    private fun autosaveFile(id: String): File = File(projectsDir, "$id.autosave.json")

    companion object {
        private const val TAG = "ProjectRepository"
    }
}
