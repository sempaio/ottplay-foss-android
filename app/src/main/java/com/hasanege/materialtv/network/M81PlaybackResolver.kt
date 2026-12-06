package com.hasanege.materialtv.network

import java.io.IOException
import java.net.URI

data class M81PlaybackTarget(
    val kind: String,
    val streamId: Int,
    val extension: String
)

object M81PlaybackResolver {

    private val ALLOWED_KINDS = setOf("live", "movie", "series")
    private val EXTENSION_REGEX = Regex("[A-Za-z0-9]{1,10}")

    /**
     * Analisa se a URL pertence ao painel M81 e extrai tipo, streamId e extensão.
     * Implementado com java.net.URI para ser testável em JVM sem depender de android.net.Uri.
     */
    internal fun parsePlaybackTarget(url: String, panelUrl: String): M81PlaybackTarget? {
        val mediaUri = runCatching { URI(url) }.getOrNull() ?: return null
        val panelUri = runCatching { URI(panelUrl) }.getOrNull() ?: return null
        val panelHost = panelUri.host
        if (panelHost.isNullOrBlank() || !mediaUri.host.equals(panelHost, ignoreCase = true)) {
            return null
        }

        val segments = (mediaUri.rawPath ?: "")
            .split('/')
            .filter { it.isNotBlank() }
        if (segments.size < 4) return null

        val kind = segments.first()
        if (kind !in ALLOWED_KINDS) return null

        val fileName = segments.last()
        val streamId = fileName.substringBeforeLast('.', "").toIntOrNull()
            ?: throw IOException("Identificador de reprodução inválido.")
        val extension = fileName.substringAfterLast('.', "")
        if (extension.isBlank() || !EXTENSION_REGEX.matches(extension)) {
            throw IOException("Formato de reprodução inválido.")
        }
        return M81PlaybackTarget(kind = kind, streamId = streamId, extension = extension)
    }

    internal fun validateRedirectDestination(location: String?): String {
        if (location.isNullOrBlank()) {
            throw IOException("O painel não informou o endereço do vídeo.")
        }
        val destination = runCatching { URI(location) }.getOrNull()
            ?: throw IOException("O endereço de reprodução retornado pelo painel é inválido.")
        val scheme = destination.scheme?.lowercase()
        if (scheme !in setOf("http", "https") || destination.host.isNullOrBlank()) {
            throw IOException("O endereço de reprodução retornado pelo painel é inválido.")
        }
        return location
    }

    suspend fun resolve(
        url: String,
        token: String? = SessionManager.appSessionToken,
        deviceId: String? = SessionManager.appDeviceId,
        panelUrl: String? = SessionManager.serverUrl,
        apiProvider: (String) -> M81AuthApi = { base -> RetrofitClient.getM81AuthApi(base) }
    ): String {
        // Xtream tradicional, M3U, arquivos locais e URLs externas seguem o fluxo original.
        if (token.isNullOrBlank() || deviceId.isNullOrBlank() || panelUrl.isNullOrBlank()) {
            return url
        }

        val target = parsePlaybackTarget(url, panelUrl) ?: return url

        val normalizedBase = if (panelUrl.endsWith("/")) panelUrl else "$panelUrl/"
        val response = apiProvider(normalizedBase).resolvePlayback(
            kind = target.kind,
            streamId = target.streamId,
            extension = target.extension
        )
        if (response.code() !in 300..399) {
            // Se o painel em produção ainda não tiver a rota /app/playback publicada (404 genérico do FastAPI),
            // faz fallback seguro para a URL Xtream autenticada original em vez de travar toda a reprodução.
            if (response.code() == 404) {
                val errBody = runCatching { response.errorBody()?.string().orEmpty() }.getOrDefault("")
                val isRouteNotDeployed = errBody.isBlank() ||
                    errBody.contains("Not Found", ignoreCase = true) ||
                    errBody.contains("Rota Xtream inexistente", ignoreCase = true) ||
                    errBody.contains("route not found", ignoreCase = true)
                if (isRouteNotDeployed) {
                    return if (target.kind == "live" && url.contains("/live/") && url.endsWith(".m3u8", ignoreCase = true)) {
                        url.replaceFirst("/live/", "/live-hls/")
                    } else {
                        url
                    }
                }
            }
            throw IOException(
                when (response.code()) {
                    401 -> "Sua sessão não está mais válida. Entre novamente."
                    403 -> "O acesso a esta conta foi bloqueado ou venceu."
                    404 -> "Este conteúdo não está mais disponível."
                    429 -> "Muitas solicitações. Aguarde alguns instantes e tente novamente."
                    503 -> "O catálogo do painel está temporariamente indisponível."
                    else -> "O painel não autorizou a reprodução deste conteúdo."
                }
            )
        }

        return validateRedirectDestination(response.headers()["Location"])
    }
}
