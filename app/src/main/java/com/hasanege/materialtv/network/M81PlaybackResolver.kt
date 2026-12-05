package com.hasanege.materialtv.network

import android.net.Uri
import java.io.IOException

object M81PlaybackResolver {

    suspend fun resolve(url: String): String {
        val token = SessionManager.appSessionToken
        val deviceId = SessionManager.appDeviceId
        val panelUrl = SessionManager.serverUrl

        // Xtream tradicional, M3U, arquivos locais e URLs externas seguem o fluxo original.
        if (token.isNullOrBlank() || deviceId.isNullOrBlank() || panelUrl.isNullOrBlank()) {
            return url
        }

        val mediaUri = Uri.parse(url)
        val panelHost = Uri.parse(panelUrl).host
        if (panelHost.isNullOrBlank() || !mediaUri.host.equals(panelHost, ignoreCase = true)) {
            return url
        }

        val segments = mediaUri.pathSegments
        if (segments.size < 4) return url

        val kind = segments.firstOrNull()
        if (kind !in setOf("live", "movie", "series")) return url

        val fileName = segments.last()
        val streamId = fileName.substringBeforeLast('.', "").toIntOrNull()
            ?: throw IOException("Identificador de reprodução inválido.")
        val extension = fileName.substringAfterLast('.', "")
        if (extension.isBlank() || !extension.matches(Regex("[A-Za-z0-9]{1,10}"))) {
            throw IOException("Formato de reprodução inválido.")
        }

        val response = RetrofitClient.getM81AuthApi().resolvePlayback(kind!!, streamId, extension)
        if (response.code() !in 300..399) {
            throw IOException(
                when (response.code()) {
                    401 -> "Sua sessão não está mais válida. Entre novamente."
                    403 -> "O acesso a esta conta foi bloqueado ou venceu."
                    404 -> "Este conteúdo não está mais disponível."
                    else -> "O painel não autorizou a reprodução deste conteúdo."
                }
            )
        }

        val location = response.headers()["Location"]
            ?: throw IOException("O painel não informou o endereço do vídeo.")
        val destination = Uri.parse(location)
        if (destination.scheme !in setOf("http", "https") || destination.host.isNullOrBlank()) {
            throw IOException("O endereço de reprodução retornado pelo painel é inválido.")
        }
        return location
    }
}
