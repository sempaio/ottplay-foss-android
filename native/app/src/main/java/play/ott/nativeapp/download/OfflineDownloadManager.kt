package play.ott.nativeapp.download

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import play.ott.nativeapp.core.MediaEntry
import play.ott.nativeapp.core.MediaKind
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

@Serializable
enum class OfflineDownloadStatus {
    QUEUED,
    DOWNLOADING,
    COMPLETED,
    FAILED,
}

@Serializable
data class OfflineDownloadItem(
    val id: String,
    val sourceId: String,
    val title: String,
    val posterUrl: String = "",
    val kind: MediaKind = MediaKind.MOVIE,
    val group: String = "",
    val seriesName: String = "",
    val season: Int? = null,
    val episode: Int? = null,
    val remoteUrl: String,
    val localPath: String = "",
    val status: OfflineDownloadStatus = OfflineDownloadStatus.QUEUED,
    val progress: Float = 0f,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = 0L,
    val errorMessage: String? = null,
    val createdAtMs: Long = System.currentTimeMillis(),
) {
    fun toOfflineMediaEntry(): MediaEntry = MediaEntry(
        id = id,
        sourceId = sourceId,
        name = title,
        kind = kind,
        group = group.ifBlank { if (kind == MediaKind.EPISODE) seriesName else "Downloads" },
        logo = posterUrl,
        url = if (localPath.isNotBlank()) "file://$localPath" else remoteUrl,
        season = season,
        episode = episode,
    )
}

/**
 * Gerenciador de downloads offline para EveryCine (filmes e episódios de séries).
 * Baixa via OkHttp em arquivo .part e promove atomicamente ao finalizar,
 * persistindo o índice em JSON para sobreviver a reinícios do app.
 */
class OfflineDownloadManager(
    private val storageDir: File,
    httpClient: OkHttpClient? = null,
    eagerLoad: Boolean = true,
) {
    private val httpClient: OkHttpClient by lazy { httpClient ?: defaultHttpClient() }
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = false }
    private val indexFile = File(storageDir, "downloads_index_v1.json")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<String, Job>()

    private val _downloads = MutableStateFlow<List<OfflineDownloadItem>>(emptyList())
    val downloads: StateFlow<List<OfflineDownloadItem>> = _downloads.asStateFlow()

    init {
        if (eagerLoad) {
            storageDir.mkdirs()
            loadPersistedIndex()
        } else {
            scope.launch {
                storageDir.mkdirs()
                loadPersistedIndex()
            }
        }
    }

    private fun loadPersistedIndex() {
        val loaded = runCatching {
            if (!indexFile.exists()) return@runCatching emptyList<OfflineDownloadItem>()
            json.decodeFromString<List<OfflineDownloadItem>>(indexFile.readText())
        }.getOrDefault(emptyList())

        val sanitized = loaded.mapNotNull { item ->
            when (item.status) {
                OfflineDownloadStatus.COMPLETED -> {
                    val f = File(item.localPath)
                    if (f.exists() && f.length() > 0L) item else null
                }
                OfflineDownloadStatus.DOWNLOADING, OfflineDownloadStatus.QUEUED -> {
                    // Downloads interrompidos pelo fechamento do app ficam como falhos para retry manual
                    item.copy(
                        status = OfflineDownloadStatus.FAILED,
                        errorMessage = "Download interrompido. Toque em tentar novamente.",
                    )
                }
                OfflineDownloadStatus.FAILED -> item
            }
        }.sortedByDescending { it.createdAtMs }

        _downloads.value = sanitized
        if (sanitized != loaded) {
            persistIndex(sanitized)
        }
    }

    private fun persistIndex(items: List<OfflineDownloadItem>) {
        runCatching {
            storageDir.mkdirs()
            val tmp = File(storageDir, "downloads_index_v1.json.tmp")
            tmp.writeText(json.encodeToString(items))
            if (!tmp.renameTo(indexFile)) {
                tmp.copyTo(indexFile, overwrite = true)
                tmp.delete()
            }
        }
    }

    fun findCompleted(entryId: String): OfflineDownloadItem? {
        return _downloads.value.firstOrNull {
            it.id == entryId &&
                it.status == OfflineDownloadStatus.COMPLETED &&
                it.localPath.isNotBlank() &&
                File(it.localPath).exists()
        }
    }

    fun findById(entryId: String): OfflineDownloadItem? {
        return _downloads.value.firstOrNull { it.id == entryId }
    }

    fun enqueueDownload(
        entry: MediaEntry,
        resolvedUrl: String,
        headers: Map<String, String> = emptyMap(),
        seriesName: String = "",
    ): OfflineDownloadItem {
        val existingCompleted = findCompleted(entry.id)
        if (existingCompleted != null) return existingCompleted

        if (activeJobs[entry.id]?.isActive == true) {
            return findById(entry.id) ?: buildInitialItem(entry, resolvedUrl, seriesName)
        }

        val item = buildInitialItem(entry, resolvedUrl, seriesName)
        upsertItem(item)

        val job = scope.launch {
            executeDownload(item, headers)
        }
        activeJobs[entry.id] = job
        job.invokeOnCompletion { activeJobs.remove(entry.id) }
        return item
    }

    private fun buildInitialItem(
        entry: MediaEntry,
        resolvedUrl: String,
        seriesName: String,
    ): OfflineDownloadItem {
        val ext = guessExtension(resolvedUrl)
        val safeName = entry.id.replace(Regex("[^A-Za-z0-9._-]"), "_").take(80)
        val finalFile = File(storageDir, "${safeName}.$ext")
        return OfflineDownloadItem(
            id = entry.id,
            sourceId = entry.sourceId,
            title = entry.name,
            posterUrl = entry.logo,
            kind = entry.kind,
            group = entry.group,
            seriesName = seriesName,
            season = entry.season,
            episode = entry.episode,
            remoteUrl = resolvedUrl,
            localPath = finalFile.absolutePath,
            status = OfflineDownloadStatus.QUEUED,
            progress = 0f,
            bytesDownloaded = 0L,
            totalBytes = 0L,
            errorMessage = null,
            createdAtMs = System.currentTimeMillis(),
        )
    }

    private suspend fun executeDownload(item: OfflineDownloadItem, headers: Map<String, String>) {
        val finalFile = File(item.localPath)
        val partFile = File(storageDir, "${finalFile.name}.part")
        try {
            updateItem(item.id) {
                it.copy(status = OfflineDownloadStatus.DOWNLOADING, errorMessage = null)
            }
            val reqBuilder = Request.Builder().url(item.remoteUrl)
            headers.forEach { (k, v) ->
                if (k.isNotBlank() && v.isNotBlank()) reqBuilder.header(k, v)
            }
            httpClient.newCall(reqBuilder.build()).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("Servidor retornou HTTP ${response.code}")
                }
                val body = response.body
                val total = body.contentLength().coerceAtLeast(0L)
                var downloaded = 0L
                var lastNotifyMs = 0L

                storageDir.mkdirs()
                body.byteStream().use { input ->
                    FileOutputStream(partFile).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            if (!scope.isActive) throw CancellationException("Download cancelado")
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastNotifyMs >= 250L) {
                                lastNotifyMs = now
                                val progress = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 0.99f) else 0f
                                updateItem(item.id, persist = false) {
                                    it.copy(
                                        status = OfflineDownloadStatus.DOWNLOADING,
                                        bytesDownloaded = downloaded,
                                        totalBytes = total,
                                        progress = progress,
                                    )
                                }
                            }
                        }
                        output.flush()
                    }
                }

                if (finalFile.exists()) finalFile.delete()
                if (!partFile.renameTo(finalFile)) {
                    partFile.copyTo(finalFile, overwrite = true)
                    partFile.delete()
                }
                val finalSize = finalFile.length()
                updateItem(item.id, persist = true) {
                    it.copy(
                        status = OfflineDownloadStatus.COMPLETED,
                        progress = 1f,
                        bytesDownloaded = finalSize,
                        totalBytes = finalSize,
                        localPath = finalFile.absolutePath,
                        errorMessage = null,
                    )
                }
            }
        } catch (ce: CancellationException) {
            partFile.delete()
            throw ce
        } catch (e: Exception) {
            partFile.delete()
            updateItem(item.id, persist = true) {
                it.copy(
                    status = OfflineDownloadStatus.FAILED,
                    errorMessage = e.message ?: "Falha ao baixar conteúdo",
                )
            }
        }
    }

    fun cancelDownload(id: String) {
        activeJobs.remove(id)?.cancel()
        val item = findById(id)
        if (item != null && item.localPath.isNotBlank()) {
            File(storageDir, "${File(item.localPath).name}.part").delete()
        }
        removeItem(id)
    }

    fun deleteDownload(id: String) {
        activeJobs.remove(id)?.cancel()
        val item = findById(id)
        if (item != null && item.localPath.isNotBlank()) {
            val f = File(item.localPath)
            f.delete()
            File(storageDir, "${f.name}.part").delete()
        }
        removeItem(id)
    }

    fun totalCompletedBytes(): Long = _downloads.value
        .filter { it.status == OfflineDownloadStatus.COMPLETED }
        .sumOf { it.totalBytes.coerceAtLeast(it.bytesDownloaded) }

    private fun upsertItem(item: OfflineDownloadItem) {
        val next = listOf(item) + _downloads.value.filterNot { it.id == item.id }
        _downloads.value = next
        persistIndex(next)
    }

    private fun updateItem(
        id: String,
        persist: Boolean = true,
        transform: (OfflineDownloadItem) -> OfflineDownloadItem,
    ) {
        var updated: List<OfflineDownloadItem> = emptyList()
        _downloads.update { current ->
            updated = current.map { if (it.id == id) transform(it) else it }
            updated
        }
        if (persist) persistIndex(updated)
    }

    private fun removeItem(id: String) {
        val next = _downloads.value.filterNot { it.id == id }
        _downloads.value = next
        persistIndex(next)
    }

    companion object {
        @Volatile
        private var instance: OfflineDownloadManager? = null

        fun getInstance(context: Context): OfflineDownloadManager {
            return instance ?: synchronized(this) {
                instance ?: OfflineDownloadManager(
                    storageDir = File(context.applicationContext.filesDir, "offline_downloads"),
                    eagerLoad = false,
                ).also { instance = it }
            }
        }

        internal fun guessExtension(url: String): String {
            val clean = url.substringBefore('?').substringBefore('#')
            val ext = clean.substringAfterLast('.', "").lowercase()
            return if (ext in setOf("mp4", "mkv", "ts", "webm", "mov", "avi", "m4v")) ext else "mp4"
        }

        fun formatBytes(bytes: Long): String {
            if (bytes <= 0L) return "0 MB"
            val mb = bytes / (1024.0 * 1024.0)
            return if (mb >= 1024.0) {
                String.format(java.util.Locale.US, "%.2f GB", mb / 1024.0)
            } else {
                String.format(java.util.Locale.US, "%.1f MB", mb)
            }
        }

        private fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }
}
