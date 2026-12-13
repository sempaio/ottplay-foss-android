package play.ott.nativeapp.download

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import play.ott.nativeapp.core.MediaEntry
import play.ott.nativeapp.core.MediaKind
import java.io.File
import java.nio.file.Files

class OfflineDownloadManagerTest {

    @Test
    fun downloadsFilePersistsIndexAndDeletesCleanly() {
        val tempDir = Files.createTempDirectory("everycine_dl_test").toFile()
        val server = MockWebServer()
        val payload = ByteArray(16_384) { (it % 127).toByte() }
        server.enqueue(MockResponse().setResponseCode(200).setBody(okio.Buffer().write(payload)))
        server.start()
        try {
            val manager = OfflineDownloadManager(tempDir)
            val entry = MediaEntry(
                id = "vod-123",
                sourceId = "m81",
                name = "De Volta para Casa (2020)",
                kind = MediaKind.MOVIE,
                group = "FILMES | Família",
                logo = "https://img.test/poster.jpg",
            )
            val url = server.url("/movie/user/pass/123.mp4").toString()
            manager.enqueueDownload(entry, url)

            val deadline = System.currentTimeMillis() + 5_000L
            while (System.currentTimeMillis() < deadline) {
                val cur = manager.findCompleted("vod-123")
                if (cur != null) break
                Thread.sleep(40)
            }

            val done = manager.findCompleted("vod-123")
            assertNotNull(done)
            assertEquals(OfflineDownloadStatus.COMPLETED, done.status)
            assertEquals(payload.size.toLong(), done.totalBytes)
            assertTrue(File(done.localPath).exists())
            assertTrue(done.toOfflineMediaEntry().url.startsWith("file://"))

            // Reloading manager asynchronously (eagerLoad = false) preserves completed download
            // without rewriting an unchanged index file on startup
            val indexFile = File(tempDir, "downloads_index_v1.json")
            val indexMtimeBefore = indexFile.lastModified()
            val asyncReloaded = OfflineDownloadManager(tempDir, eagerLoad = false)
            val asyncDeadline = System.currentTimeMillis() + 3_000L
            while (System.currentTimeMillis() < asyncDeadline && asyncReloaded.findCompleted("vod-123") == null) {
                Thread.sleep(25)
            }
            assertNotNull(asyncReloaded.findCompleted("vod-123"))
            assertEquals(indexMtimeBefore, indexFile.lastModified())

            // Reloading manager synchronously from disk preserves completed download
            val reloaded = OfflineDownloadManager(tempDir)
            assertNotNull(reloaded.findCompleted("vod-123"))

            // Deleting removes file and metadata
            reloaded.deleteDownload("vod-123")
            assertNull(reloaded.findCompleted("vod-123"))
            assertFalse(File(done.localPath).exists())
        } finally {
            server.shutdown()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun formatBytesAndGuessExtensionHandleTypicalValues() {
        assertEquals("0 MB", OfflineDownloadManager.formatBytes(0L))
        assertEquals("10.0 MB", OfflineDownloadManager.formatBytes(10L * 1024L * 1024L))
        assertEquals("1.50 GB", OfflineDownloadManager.formatBytes((1.5 * 1024.0 * 1024.0 * 1024.0).toLong()))
        assertEquals("mkv", OfflineDownloadManager.guessExtension("https://host/series/u/p/99.mkv?token=1"))
        assertEquals("mp4", OfflineDownloadManager.guessExtension("https://host/movie/u/p/99"))
    }
}
