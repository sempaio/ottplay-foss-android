package com.hasanege.materialtv.cast

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLConnection
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.atomic.AtomicInteger

/**
 * Controle direto via UPnP AVTransport (SOAP) para TVs Samsung, LG e outros receptores DLNA.
 * A TV busca o vídeo diretamente da URL HTTP/HTTPS — sem passar tráfego de mídia pelo celular.
 */
class DlnaTransport(context: Context) : AutoCloseable {

    interface TransferCallback {
        fun onReady(remotePositionMs: Long)
        fun onFailure(message: String)
    }

    interface ControlCallback {
        fun onSuccess(remotePositionMs: Long)
        fun onFailure(message: String)
    }

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val generation = AtomicInteger()
    @Volatile private var activeTask: Future<*>? = null
    @Volatile private var activeConnection: URLConnection? = null

    fun transfer(
        device: DlnaDevice,
        streamUrl: String,
        title: String,
        positionMs: Long,
        callback: TransferCallback
    ) {
        val safeUrl = try {
            CastStreamUrl.requireDirectHttp(streamUrl)
        } catch (e: IllegalArgumentException) {
            callback.onFailure(e.message ?: "Endereço incompatível com transmissão para TV.")
            return
        }

        runExclusive(
            onError = { callback.onFailure(it) }
        ) { taskGen ->
            val network = requireWifiNetwork()
            setTransportUri(network, device, safeUrl, title)
            ensureCurrent(taskGen)
            invoke(network, device, "Play", "<Speed>1</Speed>")

            val deadline = System.currentTimeMillis() + REMOTE_READY_TIMEOUT_MS
            while (System.currentTimeMillis() < deadline) {
                ensureCurrent(taskGen)
                val state = getTransportState(network, device)
                if (state.equals("PLAYING", ignoreCase = true)) {
                    val pos = getPositionMs(network, device, positionMs)
                    postIfCurrent(taskGen) { callback.onReady(pos) }
                    return@runExclusive
                }
                Thread.sleep(500L)
            }
            throw IOException("A TV não confirmou o início da reprodução.")
        }
    }

    fun pause(device: DlnaDevice, callback: ControlCallback) {
        command(device, "Pause", "", callback)
    }

    fun resume(device: DlnaDevice, callback: ControlCallback) {
        command(device, "Play", "<Speed>1</Speed>", callback)
    }

    fun disconnect(device: DlnaDevice, fallbackPositionMs: Long, callback: ControlCallback) {
        runExclusive(onError = { callback.onFailure(it) }) { taskGen ->
            val network = requireWifiNetwork()
            val pos = getPositionMs(network, device, fallbackPositionMs)
            ensureCurrent(taskGen)
            invoke(network, device, "Stop", "")
            postIfCurrent(taskGen) { callback.onSuccess(pos) }
        }
    }

    private fun command(device: DlnaDevice, action: String, arguments: String, callback: ControlCallback) {
        runExclusive(onError = { callback.onFailure(it) }) { taskGen ->
            invoke(requireWifiNetwork(), device, action, arguments)
            postIfCurrent(taskGen) { callback.onSuccess(0L) }
        }
    }

    @Synchronized
    fun cancel() {
        generation.incrementAndGet()
        activeTask?.cancel(true)
        activeTask = null
        (activeConnection as? HttpURLConnection)?.disconnect()
        activeConnection = null
    }

    @Synchronized
    private fun runExclusive(onError: (String) -> Unit, block: (Int) -> Unit) {
        cancel()
        val taskGen = generation.incrementAndGet()
        activeTask = worker.submit {
            try {
                block(taskGen)
            } catch (e: Exception) {
                if (isCurrent(taskGen)) {
                    val msg = e.message?.takeIf { it.isNotBlank() } ?: "Não foi possível controlar a TV."
                    postIfCurrent(taskGen) { onError(msg) }
                }
            }
        }
    }

    private fun setTransportUri(network: Network, device: DlnaDevice, streamUrl: String, title: String) {
        val metadata = "<DIDL-Lite xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\" " +
            "xmlns:dc=\"http://purl.org/dc/elements/1.1/\" " +
            "xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\">" +
            "<item id=\"0\" parentID=\"0\" restricted=\"1\">" +
            "<dc:title>${xmlEscape(title)}</dc:title>" +
            "<upnp:class>object.item.videoItem</upnp:class>" +
            "<res protocolInfo=\"http-get:*:${CastStreamUrl.contentType(streamUrl)}:*\">${xmlEscape(streamUrl)}</res>" +
            "</item></DIDL-Lite>"
        invoke(
            network,
            device,
            "SetAVTransportURI",
            "<CurrentURI>${xmlEscape(streamUrl)}</CurrentURI>" +
                "<CurrentURIMetaData>${xmlEscape(metadata)}</CurrentURIMetaData>"
        )
    }

    private fun getTransportState(network: Network, device: DlnaDevice): String {
        val response = invoke(network, device, "GetTransportInfo", "")
        return xmlTagValue(response, "CurrentTransportState")?.trim()
            ?: throw IOException("A TV não confirmou o estado da reprodução.")
    }

    private fun getPositionMs(network: Network, device: DlnaDevice, fallback: Long): Long {
        return try {
            val response = invoke(network, device, "GetPositionInfo", "")
            val relTime = xmlTagValue(response, "RelTime")
            parseHhMmSs(relTime, fallback)
        } catch (_: IOException) {
            fallback
        }
    }

    private fun invoke(network: Network, device: DlnaDevice, action: String, arguments: String): String {
        val url = URL(device.avTransportControlUrl)
        val connection = network.openConnection(url)
        activeConnection = connection
        val http = connection as? HttpURLConnection
            ?: throw IOException("A TV DLNA não expõe um controle compatível.")
        val serviceType = device.avTransportServiceType
        val payload = "<?xml version=\"1.0\" encoding=\"utf-8\"?>" +
            "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" " +
            "s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\">" +
            "<s:Body><u:$action xmlns:u=\"${xmlEscape(serviceType)}\">" +
            "<InstanceID>0</InstanceID>$arguments</u:$action></s:Body></s:Envelope>"
        val bytes = payload.toByteArray(StandardCharsets.UTF_8)
        http.connectTimeout = 3_000
        http.readTimeout = 3_000
        http.instanceFollowRedirects = false
        http.requestMethod = "POST"
        http.doOutput = true
        http.setFixedLengthStreamingMode(bytes.size)
        http.setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"")
        http.setRequestProperty("SOAPACTION", "\"$serviceType#$action\"")
        return try {
            http.outputStream.use { it.write(bytes) }
            val status = http.responseCode
            val input = if (status >= 400) http.errorStream else http.inputStream
            val response = if (input == null) "" else readLimited(input, MAX_SOAP_RESPONSE_BYTES)
            if (status !in 200..299) {
                throw IOException("A TV recusou o comando $action.")
            }
            response
        } finally {
            http.disconnect()
            activeConnection = null
        }
    }

    private fun requireWifiNetwork(): Network {
        val manager = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (manager != null) {
            for (network in manager.allNetworks) {
                val caps = manager.getNetworkCapabilities(network)
                if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                    return network
                }
            }
        }
        throw IOException("Conecte o celular ao mesmo Wi-Fi da TV.")
    }

    private fun readLimited(input: InputStream, maxBytes: Int): String {
        input.use { stream ->
            val output = ByteArrayOutputStream()
            val buf = ByteArray(8_192)
            while (true) {
                val count = stream.read(buf)
                if (count == -1) break
                if (output.size() + count > maxBytes) {
                    throw IOException("A resposta da TV excede o limite permitido.")
                }
                output.write(buf, 0, count)
            }
            return output.toString(StandardCharsets.UTF_8.name())
        }
    }

    private fun xmlTagValue(xml: String, tagName: String): String? {
        val lower = xml.lowercase(Locale.ROOT)
        val startToken = "<${tagName.lowercase(Locale.ROOT)}"
        val start = lower.indexOf(startToken)
        if (start < 0) return null
        val contentStart = lower.indexOf('>', start)
        val end = lower.indexOf("</${tagName.lowercase(Locale.ROOT)}>", contentStart)
        if (contentStart < 0 || end < 0) return null
        return xml.substring(contentStart + 1, end)
    }

    private fun parseHhMmSs(value: String?, fallback: Long): Long {
        if (value == null || !value.matches(Regex("\\d{2}:\\d{2}:\\d{2}"))) return fallback
        return runCatching {
            val parts = value.split(":")
            (parts[0].toLong() * 3_600L + parts[1].toLong() * 60L + parts[2].toLong()) * 1_000L
        }.getOrElse { fallback }
    }

    private fun xmlEscape(value: String?): String {
        if (value == null) return ""
        return value.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
    }

    private fun isCurrent(taskGen: Int): Boolean =
        generation.get() == taskGen && !Thread.currentThread().isInterrupted

    private fun ensureCurrent(taskGen: Int) {
        if (!isCurrent(taskGen)) throw IOException("Operação de transmissão cancelada.")
    }

    private fun postIfCurrent(taskGen: Int, action: () -> Unit) {
        mainHandler.post {
            if (generation.get() == taskGen) action()
        }
    }

    override fun close() {
        cancel()
        worker.shutdownNow()
    }

    companion object {
        private const val REMOTE_READY_TIMEOUT_MS = 30_000L
        private const val MAX_SOAP_RESPONSE_BYTES = 256 * 1024
    }
}
