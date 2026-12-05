package com.hasanege.materialtv.cast

import java.net.URI
import java.util.Locale

/**
 * Valida que a mídia possui URL HTTP/HTTPS direta para que a TV (Samsung, LG, DLNA)
 * reproduza diretamente da internet sem fazer relay/proxy pelo celular.
 */
object CastStreamUrl {

    fun requireDirectHttp(value: String?): String {
        return try {
            val uri = URI((value ?: "").trim())
            val scheme = uri.scheme
            val host = uri.host
            if (!(scheme.equals("http", ignoreCase = true) || scheme.equals("https", ignoreCase = true)) ||
                host.isNullOrBlank() ||
                uri.userInfo != null
            ) {
                throw IllegalArgumentException()
            }
            val cleanHost = host.lowercase(Locale.ROOT).replace("[", "").replace("]", "")
            if (cleanHost == "localhost" ||
                cleanHost.endsWith(".localhost") ||
                cleanHost.startsWith("127.") ||
                cleanHost == "::1" ||
                cleanHost == "0.0.0.0" ||
                cleanHost == "0:0:0:0:0:0:0:1"
            ) {
                throw IllegalArgumentException()
            }
            uri.toString()
        } catch (_: Exception) {
            throw IllegalArgumentException("Este vídeo precisa de um endereço direto (HTTP/HTTPS) que a TV possa acessar sem passar pelo celular.")
        }
    }

    fun contentType(value: String): String {
        val path = (URI.create(requireDirectHttp(value)).path ?: "").lowercase(Locale.ROOT)
        return when {
            path.endsWith(".m3u8") -> "application/x-mpegURL"
            path.endsWith(".mpd") -> "application/dash+xml"
            path.endsWith(".ts") -> "video/mp2t"
            path.endsWith(".mkv") -> "video/x-matroska"
            path.endsWith(".webm") -> "video/webm"
            else -> "video/mp4"
        }
    }
}
