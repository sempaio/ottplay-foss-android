package com.hasanege.materialtv.updater

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Environment
import androidx.core.content.FileProvider
import com.hasanege.materialtv.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

data class UpdateInfo(
    val hasUpdate: Boolean,
    val latestVersion: String,
    val downloadUrl: String,
    val releaseNotes: String
)

class UpdateManager(private val context: Context) {
    private val appContext = context.applicationContext

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val apiRepoUrl = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases/latest"
    private val webLatestUrl = "https://github.com/$REPO_OWNER/$REPO_NAME/releases/latest"

    suspend fun checkForUpdate(): Result<UpdateInfo> = withContext(Dispatchers.IO) {
        try {
            // Método 1: GitHub REST API (traz assets exatos por ABI + notas da versão)
            val apiResult = checkViaGitHubApi()
            if (apiResult.isSuccess) {
                return@withContext apiResult
            }

            // Método 2: Fallback via Redirect Web (evita rate limit 403 da API)
            val webResult = checkViaWebRedirect()
            if (webResult.isSuccess) {
                return@withContext webResult
            }

            return@withContext Result.failure(
                apiResult.exceptionOrNull()
                    ?: webResult.exceptionOrNull()
                    ?: Exception("Não foi possível verificar atualizações agora.")
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun checkViaGitHubApi(): Result<UpdateInfo> {
        return try {
            val request = Request.Builder()
                .url(apiRepoUrl)
                .header("User-Agent", "STARLINK-IPTV-Android/${BuildConfig.VERSION_NAME}")
                .header("Accept", "application/vnd.github.v3+json")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return Result.failure(Exception("Erro HTTP ao consultar GitHub Releases: ${response.code}"))
                }

                val responseBody = response.body?.string()
                    ?: return Result.failure(Exception("Resposta vazia do servidor de atualizações."))
                val parsed = parseReleaseJson(
                    responseBody = responseBody,
                    currentVersion = BuildConfig.VERSION_NAME,
                    supportedAbis = Build.SUPPORTED_ABIS.toList()
                )
                Result.success(parsed)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun checkViaWebRedirect(): Result<UpdateInfo> {
        return try {
            val noRedirectClient = client.newBuilder().followRedirects(false).build()
            val request = Request.Builder()
                .url(webLatestUrl)
                .header("User-Agent", "STARLINK-IPTV-Android/${BuildConfig.VERSION_NAME}")
                .build()

            noRedirectClient.newCall(request).execute().use { response ->
                val redirectUrl = response.header("Location")
                    ?: response.request.url.toString()

                val tagName = redirectUrl.substringAfterLast("/").trim()
                if (tagName.isBlank() || tagName.equals("latest", ignoreCase = true) || tagName.equals("releases", ignoreCase = true)) {
                    return Result.failure(Exception("Nenhuma release publicada ainda no repositório."))
                }

                val downloadUrl = fallbackApkUrl(tagName, Build.SUPPORTED_ABIS.toList())
                val hasUpdate = isVersionNewer(tagName, BuildConfig.VERSION_NAME)

                Result.success(
                    UpdateInfo(
                        hasUpdate = hasUpdate,
                        latestVersion = tagName,
                        downloadUrl = downloadUrl,
                        releaseNotes = "Nova versão $tagName disponível para o STARLINK IPTV."
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun downloadAndInstall(updateInfo: UpdateInfo, onProgress: (Int) -> Unit) {
        val downloadManager = appContext.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val uri = Uri.parse(updateInfo.downloadUrl)

        val safeTag = updateInfo.latestVersion.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val apkName = "STARLINK-IPTV-Update-$safeTag.apk"
        val destinationFile = File(appContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), apkName)
        if (destinationFile.exists()) {
            destinationFile.delete()
        }

        val request = DownloadManager.Request(uri)
            .setTitle("Atualização STARLINK IPTV")
            .setDescription("Baixando versão ${updateInfo.latestVersion}...")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalFilesDir(appContext, Environment.DIRECTORY_DOWNLOADS, apkName)

        val downloadId = downloadManager.enqueue(request)
        onProgress(10)

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val id = intent?.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1)
                if (id == downloadId) {
                    runCatching { appContext.unregisterReceiver(this) }
                    onProgress(100)
                    installApk(destinationFile)
                }
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            appContext.registerReceiver(receiver, IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE), Context.RECEIVER_EXPORTED)
        } else {
            appContext.registerReceiver(receiver, IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE))
        }
    }

    private fun installApk(file: File) {
        if (!file.exists()) return

        val uri = FileProvider.getUriForFile(appContext, "${BuildConfig.APPLICATION_ID}.fileprovider", file)

        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        appContext.startActivity(intent)
    }

    companion object {
        const val REPO_OWNER = "sempaio"
        const val REPO_NAME = "ottplay-foss-android"
        const val REPO_WEB_URL = "https://github.com/$REPO_OWNER/$REPO_NAME"

        internal fun fallbackApkUrl(tagName: String, supportedAbis: List<String>): String {
            val cleanTag = tagName.trim().removePrefix("v").removePrefix("V")
            val abiSuffix = when {
                supportedAbis.any { it.equals("arm64-v8a", ignoreCase = true) } -> "arm64-v8a"
                supportedAbis.any { it.equals("armeabi-v7a", ignoreCase = true) } -> "armeabi-v7a"
                supportedAbis.any { it.equals("x86_64", ignoreCase = true) } -> "x86_64"
                else -> "universal"
            }
            return "https://github.com/$REPO_OWNER/$REPO_NAME/releases/download/$tagName/STARLINK-IPTV-$cleanTag-$abiSuffix.apk"
        }

        internal fun parseReleaseJson(
            responseBody: String,
            currentVersion: String,
            supportedAbis: List<String>
        ): UpdateInfo {
            val parser = Json { ignoreUnknownKeys = true; isLenient = true }
            val json = parser.parseToJsonElement(responseBody).jsonObject
            val tagName = json["tag_name"]?.jsonPrimitive?.contentOrNull
                ?: throw IllegalStateException("Release sem tag_name")
            val releaseNotes = json["body"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                ?: "Nova atualização do STARLINK IPTV disponível."
            val assets = json["assets"] as? JsonArray

            var downloadUrl = ""
            var universalUrl = ""
            var fallbackUrl = ""

            val apkAssets = assets?.mapNotNull { assetEl ->
                val asset = assetEl as? JsonObject ?: return@mapNotNull null
                val url = asset["browser_download_url"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val name = asset["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (url.endsWith(".apk", ignoreCase = true) || name.endsWith(".apk", ignoreCase = true)) {
                    name to url
                } else null
            }.orEmpty()

            // Respeita a ordem de preferência de supportedAbis (ex.: arm64-v8a antes de armeabi-v7a)
            for (abi in supportedAbis) {
                val match = apkAssets.firstOrNull { (name, _) -> name.contains(abi, ignoreCase = true) }
                if (match != null) {
                    downloadUrl = match.second
                    break
                }
            }
            if (downloadUrl.isEmpty()) {
                universalUrl = apkAssets.firstOrNull { (name, _) -> name.contains("universal", ignoreCase = true) }?.second.orEmpty()
                fallbackUrl = apkAssets.firstOrNull()?.second.orEmpty()
            }

            if (downloadUrl.isEmpty()) {
                downloadUrl = if (universalUrl.isNotEmpty()) universalUrl else fallbackUrl
            }
            if (downloadUrl.isEmpty()) {
                downloadUrl = fallbackApkUrl(tagName, supportedAbis)
            }

            val hasUpdate = isVersionNewer(tagName, currentVersion)
            return UpdateInfo(
                hasUpdate = hasUpdate,
                latestVersion = tagName,
                downloadUrl = downloadUrl,
                releaseNotes = releaseNotes
            )
        }

        internal fun isVersionNewer(latestStr: String, currentStr: String): Boolean {
            val latestClean = latestStr.trim().removePrefix("v").removePrefix("V")
            val currentClean = currentStr.trim().removePrefix("v").removePrefix("V")
            if (latestClean.equals(currentClean, ignoreCase = true)) return false

            val regex = Regex("(\\d+)|([a-zA-Z]+)")
            val latestTokens = regex.findAll(latestClean).map { m -> m.value.toIntOrNull() ?: m.value }.toList()
            val currentTokens = regex.findAll(currentClean).map { m -> m.value.toIntOrNull() ?: m.value }.toList()

            val maxLen = maxOf(latestTokens.size, currentTokens.size)
            for (i in 0 until maxLen) {
                val lTok = latestTokens.getOrNull(i)
                val cTok = currentTokens.getOrNull(i)

                if (lTok == null) return false
                if (cTok == null) return true

                if (lTok is Int && cTok is Int) {
                    if (lTok > cTok) return true
                    if (lTok < cTok) return false
                } else if (lTok is String && cTok is String) {
                    val cmp = lTok.compareTo(cTok, ignoreCase = true)
                    if (cmp > 0) return true
                    if (cmp < 0) return false
                } else if (lTok is Int && cTok is String) {
                    return true
                } else if (lTok is String && cTok is Int) {
                    return false
                }
            }
            return false
        }
    }
}
