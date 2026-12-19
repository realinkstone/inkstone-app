package moe.boundless.desktop.video.cast

import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import javax.xml.parsers.DocumentBuilderFactory

/** A TV or media player on the network that takes a video address and plays it (a UPnP MediaRenderer). */
internal data class Renderer(
    val id: String,
    val name: String,
    val control: URI,
)

/** Finds renderers with SSDP: one question to the network's multicast group, and the answers that come back in a few seconds. */
internal object DlnaDiscovery {
    private const val GROUP = "239.255.255.250"
    private const val PORT = 1900
    private const val TARGET = "urn:schemas-upnp-org:service:AVTransport:1"

    /** Every renderer that answered within [waitMs], each read from its description once. */
    fun search(
        http: HttpClient,
        waitMs: Long = 3_000,
    ): List<Renderer> {
        val question =
            (
                "M-SEARCH * HTTP/1.1\r\n" +
                    "HOST: $GROUP:$PORT\r\n" +
                    "MAN: \"ssdp:discover\"\r\n" +
                    "MX: 2\r\n" +
                    "ST: $TARGET\r\n\r\n"
            ).toByteArray()
        val locations = linkedSetOf<String>()
        DatagramSocket().use { socket ->
            socket.soTimeout = 300
            val group = InetSocketAddress(InetAddress.getByName(GROUP), PORT)
            // UDP can drop a packet, so the question goes twice.
            repeat(2) { socket.send(DatagramPacket(question, question.size, group)) }
            val deadline = System.currentTimeMillis() + waitMs
            val buffer = ByteArray(2048)
            while (System.currentTimeMillis() < deadline) {
                val packet = DatagramPacket(buffer, buffer.size)
                try {
                    socket.receive(packet)
                } catch (_: SocketTimeoutException) {
                    continue
                }
                val text = String(packet.data, 0, packet.length)
                header(text, "LOCATION")?.let(locations::add)
            }
        }
        return locations.mapNotNull { describe(http, it) }.distinctBy { it.id }
    }

    private fun header(
        text: String,
        name: String,
    ): String? =
        text
            .lineSequence()
            .firstOrNull { it.startsWith("$name:", ignoreCase = true) }
            ?.substringAfter(':')
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

    /** Reads a device description: its name, its id and where its AVTransport takes commands. Null when it has none. */
    private fun describe(
        http: HttpClient,
        location: String,
    ): Renderer? =
        runCatching {
            val request =
                HttpRequest
                    .newBuilder(URI(location))
                    .timeout(Duration.ofSeconds(3))
                    .GET()
                    .build()
            val body = http.send(request, HttpResponse.BodyHandlers.ofByteArray()).body()
            val doc = xml().parse(ByteArrayInputStream(body))
            val device = doc.getElementsByTagName("device").item(0) as? Element ?: return null
            val name = text(device, "friendlyName") ?: URI(location).host
            val id = text(device, "UDN") ?: location
            val base = text(doc.documentElement, "URLBase")?.let(::URI) ?: URI(location)
            val services = doc.getElementsByTagName("service")
            for (i in 0 until services.length) {
                val service = services.item(i) as Element
                if (text(service, "serviceType")?.contains("AVTransport") == true) {
                    val control = text(service, "controlURL") ?: continue
                    return Renderer(id, name, base.resolve(control))
                }
            }
            null
        }.getOrNull()

    internal fun xml() =
        DocumentBuilderFactory
            .newInstance()
            .apply {
                isNamespaceAware = false
                // A device's XML is not trusted: no outside entities, no DTD.
                setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
                isExpandEntityReferences = false
            }.newDocumentBuilder()

    internal fun text(
        parent: Element,
        tag: String,
    ): String? {
        val nodes = parent.getElementsByTagName(tag)
        return if (nodes.length > 0) {
            nodes
                .item(0)
                .textContent
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
        } else {
            null
        }
    }
}

/** What a renderer says it is doing. */
internal data class RendererStatus(
    val state: String,
    val positionMs: Long,
    val durationMs: Long,
)

/** Commands to one renderer's AVTransport, sent as SOAP. Every call blocks: run them off the main thread. */
internal class DlnaRenderer(
    val renderer: Renderer,
    private val http: HttpClient,
) {
    /** Hands the renderer [url] to play, with a title and a type it can show. */
    fun open(
        url: String,
        title: String,
        mime: String,
    ) {
        val meta =
            "<DIDL-Lite xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\" xmlns:dc=\"http://purl.org/dc/elements/1.1/\" " +
                "xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\"><item id=\"0\" parentID=\"-1\" restricted=\"1\">" +
                "<dc:title>${escape(title)}</dc:title><upnp:class>object.item.videoItem</upnp:class>" +
                "<res protocolInfo=\"http-get:*:$mime:*\">${escape(url)}</res></item></DIDL-Lite>"
        call("SetAVTransportURI", "<CurrentURI>${escape(url)}</CurrentURI><CurrentURIMetaData>${escape(meta)}</CurrentURIMetaData>")
    }

    fun play() = call("Play", "<Speed>1</Speed>")

    fun pause() = call("Pause", "")

    fun stop() = call("Stop", "")

    fun seek(positionMs: Long) = call("Seek", "<Unit>REL_TIME</Unit><Target>${clock(positionMs)}</Target>")

    fun status(): RendererStatus {
        val transport = call("GetTransportInfo", "")
        val position = call("GetPositionInfo", "")
        return RendererStatus(
            state = tag(transport, "CurrentTransportState") ?: "UNKNOWN",
            positionMs = millis(tag(position, "RelTime")),
            durationMs = millis(tag(position, "TrackDuration")),
        )
    }

    private fun call(
        action: String,
        args: String,
    ): String {
        val envelope =
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>" +
                "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" " +
                "s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\">" +
                "<s:Body><u:$action xmlns:u=\"$SERVICE\"><InstanceID>0</InstanceID>$args</u:$action></s:Body></s:Envelope>"
        val request =
            HttpRequest
                .newBuilder(renderer.control)
                .timeout(Duration.ofSeconds(6))
                .header("Content-Type", "text/xml; charset=\"utf-8\"")
                .header("SOAPACTION", "\"$SERVICE#$action\"")
                .POST(HttpRequest.BodyPublishers.ofString(envelope))
                .build()
        val response = http.send(request, HttpResponse.BodyHandlers.ofString())
        if (response.statusCode() !in 200..299) {
            val reason = tag(response.body(), "errorDescription") ?: "error ${response.statusCode()}"
            throw IllegalStateException("${renderer.name} refused $action: $reason")
        }
        return response.body()
    }

    private companion object {
        const val SERVICE = "urn:schemas-upnp-org:service:AVTransport:1"

        fun tag(
            xml: String,
            name: String,
        ): String? =
            Regex("<(?:\\w+:)?$name>([^<]*)</(?:\\w+:)?$name>")
                .find(xml)
                ?.groupValues
                ?.get(1)
                ?.trim()

        fun escape(text: String): String =
            text
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")

        fun clock(ms: Long): String {
            val s = (ms / 1000).coerceAtLeast(0)
            return "%d:%02d:%02d".format(s / 3600, (s / 60) % 60, s % 60)
        }

        /** "0:12:34" or "00:12:34.500" to milliseconds; 0 for NOT_IMPLEMENTED and the like. */
        fun millis(text: String?): Long {
            val parts = text?.substringBefore('.')?.split(':')?.mapNotNull { it.toLongOrNull() } ?: return 0
            if (parts.size != 3) return 0
            return ((parts[0] * 3600) + (parts[1] * 60) + parts[2]) * 1000
        }
    }
}
