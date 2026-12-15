package com.nattv.app.data

import android.util.Xml
import com.nattv.app.domain.model.XmlTvChannel
import com.nattv.app.domain.model.XmlTvGuide
import com.nattv.app.domain.model.XmlTvProgramme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.zip.GZIPInputStream

/**
 * Downloads and parses an XMLTV EPG document.
 *
 * Credentials are used only for this request and are never logged or persisted here.
 * HTTPS is required because provider credentials may be sent with the request.
 */
class XmlTvRepository {
    suspend fun loadGuide(
        epgUrl: String,
        username: String? = null,
        password: String? = null
    ): XmlTvGuide = withContext(Dispatchers.IO) {
        val normalizedUrl = epgUrl.trim()
        require(normalizedUrl.startsWith("https://", ignoreCase = true)) {
            "Use an HTTPS XMLTV URL to protect your login details."
        }
        val url = URL(normalizedUrl)
        require(url.protocol.equals("https", ignoreCase = true)) {
            "Only HTTPS XMLTV sources are supported."
        }

        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = false
            setRequestProperty("Accept", "application/xml, text/xml, application/gzip, */*")
            setRequestProperty("Accept-Encoding", "gzip")
            setRequestProperty("User-Agent", "NAT-TV/0.1")
            if (!username.isNullOrBlank()) {
                val token = android.util.Base64.encodeToString(
                    "${username.trim()}:\${password.orEmpty()}".toByteArray(Charsets.UTF_8),
                    android.util.Base64.NO_WRAP
                )
                setRequestProperty("Authorization", "Basic $token")
            }
        }

        try {
            val status = connection.responseCode
            if (status !in 200..299) {
                val message = when (status) {
                    401, 403 -> "The XMLTV server rejected the username or password (HTTP $status)."
                    404 -> "The XMLTV URL was not found (HTTP 404)."
                    else -> "The XMLTV server returned HTTP $status."
                }
                throw IllegalStateException(message)
            }

            val raw = connection.inputStream
            val decoded = if (
                connection.contentEncoding.equals("gzip", ignoreCase = true) ||
                normalizedUrl.substringBefore('?').endsWith(".gz", ignoreCase = true)
            ) GZIPInputStream(raw) else raw

            val xmlBytes = decoded.use { readLimited(it, MAX_XML_BYTES) }
            parseGuide(xmlBytes)
        } finally {
            connection.disconnect()
        }
    }

    private fun readLimited(input: InputStream, maxBytes: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        var total = 0
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            require(total <= maxBytes) { "The XMLTV file is larger than the 30 MB safety limit." }
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    private fun parseGuide(bytes: ByteArray): XmlTvGuide {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
        parser.setInput(ByteArrayInputStream(bytes), "UTF-8")

        val channels = mutableListOf<XmlTvChannel>()
        val programmes = mutableListOf<XmlTvProgramme>()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "channel" -> parseChannel(parser)?.let(channels::add)
                    "programme" -> {
                        parseProgramme(parser)?.let(programmes::add)
                        require(programmes.size <= MAX_PROGRAMMES) {
                            "The XMLTV guide contains too many programme entries."
                        }
                    }
                }
            }
            event = parser.next()
        }
        require(channels.isNotEmpty() || programmes.isNotEmpty()) {
            "The URL returned XML, but no XMLTV channels or programmes were found."
        }
        return XmlTvGuide(channels.distinctBy { it.id }, programmes)
    }

    private fun parseChannel(parser: XmlPullParser): XmlTvChannel? {
        val id = parser.getAttributeValue(null, "id")?.trim().orEmpty()
        var displayName = id
        var iconUrl: String? = null
        val depth = parser.depth
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == XmlPullParser.END_TAG && parser.depth == depth) break
            if (parser.eventType == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "display-name" -> if (displayName == id) {
                        displayName = parser.nextText().trim().ifBlank { id }
                    }
                    "icon" -> iconUrl = parser.getAttributeValue(null, "src")
                }
            }
        }
        return id.takeIf { it.isNotBlank() }?.let {
            XmlTvChannel(it, displayName.ifBlank { it }, iconUrl)
        }
    }

    private fun parseProgramme(parser: XmlPullParser): XmlTvProgramme? {
        val channelId = parser.getAttributeValue(null, "channel")?.trim().orEmpty()
        val start = parseXmlTvTime(parser.getAttributeValue(null, "start"))
        val stop = parseXmlTvTime(parser.getAttributeValue(null, "stop"))
        var title: String? = null
        var description: String? = null
        val depth = parser.depth
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == XmlPullParser.END_TAG && parser.depth == depth) break
            if (parser.eventType == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "title" -> if (title == null) title = parser.nextText().trim()
                    "desc" -> if (description == null) description = parser.nextText().trim()
                }
            }
        }
        if (channelId.isBlank() || start == null || stop == null || stop <= start) return null
        return XmlTvProgramme(
            channelId = channelId,
            title = title.orEmpty().ifBlank { "Untitled programme" },
            description = description?.takeIf { it.isNotBlank() },
            startUtcMillis = start,
            endUtcMillis = stop
        )
    }

    private fun parseXmlTvTime(value: String?): Long? {
        if (value.isNullOrBlank()) return null
        val formats = listOf("yyyyMMddHHmmss Z", "yyyyMMddHHmmss")
        for (pattern in formats) {
            try {
                val formatter = SimpleDateFormat(pattern, Locale.US).apply {
                    isLenient = false
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                return formatter.parse(value.trim())?.time
            } catch (_: Exception) {
                // Try the next accepted XMLTV timestamp format.
            }
        }
        return null
    }

    private companion object {
        const val MAX_XML_BYTES = 30 * 1024 * 1024
        const val MAX_PROGRAMMES = 250_000
    }
}
