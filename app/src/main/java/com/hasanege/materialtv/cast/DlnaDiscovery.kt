package com.hasanege.materialtv.cast

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.xml.sax.SAXException
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.MalformedURLException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLConnection
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.atomic.AtomicBoolean
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilder
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Descoberta SSDP limitada para receptores MediaRenderer / AVTransport na rede Wi-Fi local
 * (TVs Samsung Tizen, LG webOS, Sony, Philips, Roku/DLNA, TV Box).
 */
class DlnaDiscovery(context: Context) : AutoCloseable {

    interface Listener {
        fun onStarted()
        fun onDevice(device: DlnaDevice)
        fun onFinished(foundAnyDevice: Boolean)
        fun onFailure(message: String)
    }

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val cancelled = AtomicBoolean(true)
    @Volatile private var scanFuture: Future<*>? = null
    @Volatile private var activeSocket: DatagramSocket? = null
    @Volatile private var activeConnection: URLConnection? = null

    @Synchronized
    fun start(listener: Listener) {
        stop()
        cancelled.set(false)
        scanFuture = worker.submit { scan(listener) }
    }

    @Synchronized
    fun stop() {
        cancelled.set(true)
        scanFuture?.cancel(true)
        scanFuture = null
        activeSocket?.close()
        activeSocket = null
        (activeConnection as? HttpURLConnection)?.disconnect()
        activeConnection = null
    }

    private fun scan(listener: Listener) {
        post { listener.onStarted() }
        var multicastLock: WifiManager.MulticastLock? = null
        var socket: DatagramSocket? = null
        var found = false
        try {
            multicastLock = acquireMulticastLock()
            val wifiNetwork = findWifiNetwork()
                ?: throw IOException("Conecte o celular ao mesmo Wi-Fi da TV para procurar dispositivos.")

            socket = DatagramSocket()
            activeSocket = socket
            wifiNetwork.bindSocket(socket)
            socket.soTimeout = 350

            val group = InetAddress.getByName(SSDP_HOST)
            sendSearchPackets(socket, group)

            var secondSearchAt = System.currentTimeMillis() + 2_000L
            val deadline = System.currentTimeMillis() + SCAN_WINDOW_MS
            val knownLocations = HashSet<String>()
            val buffer = ByteArray(8_192)

            while (!cancelled.get() && System.currentTimeMillis() < deadline) {
                if (System.currentTimeMillis() >= secondSearchAt) {
                    sendSearchPackets(socket, group)
                    secondSearchAt = Long.MAX_VALUE
                }
                try {
                    val response = DatagramPacket(buffer, buffer.size)
                    socket.receive(response)
                    val location = headerValue(response.data, response.length, "location")
                    if (location.isNullOrBlank() || !knownLocations.add(location)) continue
                    val device = inspectDevice(location, response.address, wifiNetwork)
                    if (device != null && !cancelled.get()) {
                        found = true
                        post { listener.onDevice(device) }
                    }
                } catch (_: SocketTimeoutException) {
                    // Timeout curto para checar cancelamento e deadline
                } catch (e: SocketException) {
                    if (!cancelled.get()) throw e
                } catch (_: IOException) {
                    // Dispositivo malformado não deve interromper a descoberta das outras TVs
                }
            }
        } catch (e: Exception) {
            if (!cancelled.get()) {
                val msg = e.message?.takeIf { it.isNotBlank() } ?: "Não foi possível procurar TVs na rede."
                post { listener.onFailure(msg) }
            }
        } finally {
            activeSocket = null
            socket?.close()
            activeConnection = null
            if (multicastLock != null && multicastLock.isHeld) {
                runCatching { multicastLock.release() }
            }
            val foundFinal = found
            if (!cancelled.get()) {
                post { listener.onFinished(foundFinal) }
            }
        }
    }

    private fun sendSearchPackets(socket: DatagramSocket, group: InetAddress) {
        for (msg in SEARCH_MESSAGES) {
            socket.send(DatagramPacket(msg, msg.size, group, SSDP_PORT))
        }
    }

    private fun acquireMulticastLock(): WifiManager.MulticastLock? {
        val wifiManager = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return null
        return runCatching {
            wifiManager.createMulticastLock("starlink-iptv-dlna-scan").apply {
                setReferenceCounted(false)
                acquire()
            }
        }.getOrNull()
    }

    private fun findWifiNetwork(): Network? {
        val manager = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return null
        for (network in manager.allNetworks) {
            val caps = manager.getNetworkCapabilities(network)
            if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                return network
            }
        }
        return null
    }

    private fun inspectDevice(rawLocation: String, responder: InetAddress, network: Network): DlnaDevice? {
        val location = validateDeviceLocation(rawLocation, responder)
        val connection = network.openConnection(location)
        activeConnection = connection
        val http = connection as? HttpURLConnection ?: return null
        http.connectTimeout = 1_500
        http.readTimeout = 1_500
        http.instanceFollowRedirects = false
        http.setRequestProperty("Accept", "text/xml, application/xml")
        return try {
            val status = http.responseCode
            if (status !in 200..299) return null
            val body = readLimited(http.inputStream, MAX_DESCRIPTION_BYTES)
            parseDescription(location, body)
        } finally {
            http.disconnect()
            activeConnection = null
        }
    }

    private fun validateDeviceLocation(rawLocation: String, responder: InetAddress): URL {
        val location = try {
            URL(rawLocation.trim())
        } catch (e: MalformedURLException) {
            throw IOException("Resposta DLNA sem endereço válido.", e)
        }
        val protocol = location.protocol.lowercase(Locale.ROOT)
        if ((protocol != "http" && protocol != "https") ||
            location.host.isEmpty() ||
            location.userInfo != null
        ) {
            throw IOException("Resposta DLNA com endereço não permitido.")
        }
        val host = location.host
        if (host.matches(Regex("[0-9a-fA-F:.]+"))) {
            val addr = InetAddress.getByName(host)
            if (addr != responder && !addr.isSiteLocalAddress && !addr.isLinkLocalAddress) {
                throw IOException("O dispositivo DLNA não está na rede local.")
            }
        }
        return location
    }

    private fun readLimited(input: InputStream, maxBytes: Int): ByteArray {
        input.use { stream ->
            val output = ByteArrayOutputStream()
            val buf = ByteArray(8_192)
            while (true) {
                val count = stream.read(buf)
                if (count == -1) break
                if (output.size() + count > maxBytes) {
                    throw IOException("A descrição da TV excede o tamanho permitido.")
                }
                output.write(buf, 0, count)
            }
            return output.toByteArray()
        }
    }

    private fun post(runnable: () -> Unit) {
        mainHandler.post(runnable)
    }

    override fun close() {
        stop()
        worker.shutdownNow()
    }

    companion object {
        private const val SSDP_HOST = "239.255.255.250"
        private const val SSDP_PORT = 1900
        private const val SCAN_WINDOW_MS = 5_000L
        private const val MAX_DESCRIPTION_BYTES = 512 * 1024

        private val SEARCH_MESSAGES = listOf(
            (
                "M-SEARCH * HTTP/1.1\r\n" +
                    "HOST: 239.255.255.250:1900\r\n" +
                    "MAN: \"ssdp:discover\"\r\n" +
                    "MX: 2\r\n" +
                    "ST: urn:schemas-upnp-org:device:MediaRenderer:1\r\n\r\n"
                ).toByteArray(StandardCharsets.US_ASCII),
            (
                "M-SEARCH * HTTP/1.1\r\n" +
                    "HOST: 239.255.255.250:1900\r\n" +
                    "MAN: \"ssdp:discover\"\r\n" +
                    "MX: 2\r\n" +
                    "ST: urn:schemas-upnp-org:service:AVTransport:1\r\n\r\n"
                ).toByteArray(StandardCharsets.US_ASCII)
        )

        internal fun headerValue(data: ByteArray, length: Int, expectedName: String): String? {
            val packet = String(data, 0, length, StandardCharsets.ISO_8859_1)
            for (line in packet.split(Regex("\\r?\\n"))) {
                val sep = line.indexOf(':')
                if (sep <= 0) continue
                if (expectedName.equals(line.substring(0, sep).trim(), ignoreCase = true)) {
                    return line.substring(sep + 1).trim()
                }
            }
            return null
        }

        internal fun parseDescription(location: URL, body: ByteArray): DlnaDevice? {
            val declarations = String(body, StandardCharsets.ISO_8859_1)
                .replace("\u0000", "")
                .uppercase(Locale.ROOT)
            if (declarations.contains("<!DOCTYPE") || declarations.contains("<!ENTITY")) {
                throw IOException("Declarações XML externas não são permitidas na descrição da TV.")
            }
            val builder = secureDocumentBuilder()
            val document = builder.parse(ByteArrayInputStream(body))
            val rootDevice = firstElementNamed(document.documentElement, "device") ?: return null
            val deviceType = descendantText(rootDevice, "deviceType")
            if (deviceType == null || !deviceType.lowercase(Locale.ROOT).contains("mediarenderer")) {
                return null
            }
            val transportService = firstServiceWithType(document, "avtransport") ?: return null
            val controlPath = descendantText(transportService, "controlURL")?.trim().orEmpty()
            if (controlPath.isEmpty()) return null
            val serviceType = descendantText(transportService, "serviceType")?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: "urn:schemas-upnp-org:service:AVTransport:1"
            val friendlyName = descendantText(rootDevice, "friendlyName")?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: "TV DLNA"
            val id = descendantText(rootDevice, "UDN")?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: location.toExternalForm()

            val controlUrl = URL(location, controlPath)
            if (!controlUrl.host.equals(location.host, ignoreCase = true) ||
                controlUrl.userInfo != null ||
                !(controlUrl.protocol.equals("http", ignoreCase = true) ||
                    controlUrl.protocol.equals("https", ignoreCase = true))
            ) {
                throw IOException("O endereço de controle não pertence à TV encontrada.")
            }
            return DlnaDevice(
                id = id,
                friendlyName = friendlyName,
                descriptionUrl = location.toExternalForm(),
                avTransportControlUrl = controlUrl.toExternalForm(),
                avTransportServiceType = serviceType
            )
        }

        private fun secureDocumentBuilder(): DocumentBuilder {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = false
                setFeatureQuietly(this, XMLConstants.FEATURE_SECURE_PROCESSING, true)
                setFeatureQuietly(this, "http://apache.org/xml/features/disallow-doctype-decl", true)
                setFeatureQuietly(this, "http://xml.org/sax/features/external-general-entities", false)
                setFeatureQuietly(this, "http://xml.org/sax/features/external-parameter-entities", false)
                isExpandEntityReferences = false
            }
            return factory.newDocumentBuilder().apply {
                setEntityResolver { _, _ ->
                    throw SAXException("Recursos XML externos não são permitidos.")
                }
            }
        }

        private fun setFeatureQuietly(factory: DocumentBuilderFactory, feature: String, value: Boolean) {
            runCatching { factory.setFeature(feature, value) }
        }

        private fun firstServiceWithType(document: Document, expectedType: String): Element? {
            val services = document.getElementsByTagName("service")
            for (i in 0 until services.length) {
                val service = services.item(i) as? Element ?: continue
                val type = descendantText(service, "serviceType")
                if (type != null && type.lowercase(Locale.ROOT).contains(expectedType)) {
                    return service
                }
            }
            return null
        }

        private fun firstElementNamed(root: Element?, name: String): Element? {
            if (root == null) return null
            if (name == root.nodeName || name == root.localName) return root
            val children = root.childNodes
            for (i in 0 until children.length) {
                val child = children.item(i) as? Element ?: continue
                val found = firstElementNamed(child, name)
                if (found != null) return found
            }
            return null
        }

        private fun descendantText(root: Element?, name: String): String? {
            if (root == null) return null
            if (name == root.nodeName || name == root.localName) return root.textContent
            val children = root.childNodes
            for (i in 0 until children.length) {
                val child = children.item(i) as? Element ?: continue
                val value = descendantText(child, name)
                if (value != null) return value
            }
            return null
        }
    }
}
