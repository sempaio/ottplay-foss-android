package com.hasanege.materialtv.cast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException
import java.net.URL
import java.nio.charset.StandardCharsets

class CastDlnaTest {

    @Test
    fun `requireDirectHttp accepts public http and https and rejects loopback or file`() {
        assertEquals(
            "https://panel.example.test/live-hls/u/p/123.m3u8",
            CastStreamUrl.requireDirectHttp("https://panel.example.test/live-hls/u/p/123.m3u8")
        )
        assertEquals("application/x-mpegURL", CastStreamUrl.contentType("https://panel.example.test/live-hls/u/p/123.m3u8"))
        assertEquals("video/mp2t", CastStreamUrl.contentType("http://198.51.100.10/live/1.ts"))
        assertEquals("video/mp4", CastStreamUrl.contentType("https://cdn.example.test/movie/1.mp4"))

        assertThrows(IllegalArgumentException::class.java) {
            CastStreamUrl.requireDirectHttp("file:///storage/emulated/0/video.mp4")
        }
        assertThrows(IllegalArgumentException::class.java) {
            CastStreamUrl.requireDirectHttp("http://127.0.0.1:8080/proxy.ts")
        }
        assertThrows(IllegalArgumentException::class.java) {
            CastStreamUrl.requireDirectHttp("http://localhost/live.m3u8")
        }
    }

    @Test
    fun `parseDescription parses valid Samsung LG MediaRenderer XML and rejects XXE`() {
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <root xmlns="urn:schemas-upnp-org:device-1-0">
              <device>
                <deviceType>urn:schemas-upnp-org:device:MediaRenderer:1</deviceType>
                <friendlyName>[TV] Samsung Q60</friendlyName>
                <UDN>uuid:samsung-tv-123</UDN>
                <serviceList>
                  <service>
                    <serviceType>urn:schemas-upnp-org:service:AVTransport:1</serviceType>
                    <controlURL>/upnp/control/AVTransport1</controlURL>
                  </service>
                </serviceList>
              </device>
            </root>
        """.trimIndent()

        val device = DlnaDiscovery.parseDescription(
            URL("http://192.168.1.50:9197/dmr"),
            xml.toByteArray(StandardCharsets.UTF_8)
        )
        assertNotNull(device)
        assertEquals("[TV] Samsung Q60", device!!.friendlyName)
        assertEquals("uuid:samsung-tv-123", device.id)
        assertEquals("http://192.168.1.50:9197/upnp/control/AVTransport1", device.avTransportControlUrl)

        val xxeXml = """<!DOCTYPE foo [<!ENTITY xxe SYSTEM "file:///etc/passwd">]><root/>"""
        assertThrows(IOException::class.java) {
            DlnaDiscovery.parseDescription(
                URL("http://192.168.1.50:9197/dmr"),
                xxeXml.toByteArray(StandardCharsets.UTF_8)
            )
        }

        val nonRenderer = """<root><device><deviceType>urn:schemas-upnp-org:device:InternetGatewayDevice:1</deviceType></device></root>"""
        assertNull(
            DlnaDiscovery.parseDescription(
                URL("http://192.168.1.1:5000/desc.xml"),
                nonRenderer.toByteArray(StandardCharsets.UTF_8)
            )
        )
    }
}
