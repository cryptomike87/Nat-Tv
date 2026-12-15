package com.nattv.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class IptvChannel(
    val id: String,
    val name: String,
    val streamUrl: String,
    val logoUrl: String? = null,
    val category: String? = null,
    val tvgId: String? = null
)

data class IptvConnectionResult(
    val channels: List<IptvChannel>,
    val accountStatus: String? = null
)

/** Loads channel lists from a provider's M3U playlist or Xtream Codes API. */
class IptvRepository {
    suspend fun loadM3u(playlistUrl: String): IptvConnectionResult = withContext(Dispatchers.IO) {
        val url = validateHttps(playlistUrl)
        val text = request(url)
        val lines = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        require(lines.any { it.startsWith("#EXTM3U", true) }) {
            "This link did not return an M3U playlist beginning with #EXTM3U."
        }
        val channels = mutableListOf<IptvChannel>()
        var name = ""
        var logo: String? = null
        var category: String? = null
        var tvgId: String? = null
        for (line in lines) {
            if (line.startsWith("#EXTINF:", true)) {
                name = line.substringAfter(",", "").trim().ifBlank { "Unnamed channel" }
                logo = attribute(line, "tvg-logo")
                category = attribute(line, "group-title")
                tvgId = attribute(line, "tvg-id")
            } else if (!line.startsWith("#") && line.startsWith("http", true)) {
                channels += IptvChannel(
                    id = line,
                    name = name.ifBlank { "Channel ${channels.size + 1}" },
                    streamUrl = line,
                    logoUrl = logo,
                    category = category,
                    tvgId = tvgId?.takeIf { it.isNotBlank() }
                )
                name = ""
                logo = null
                category = null
                tvgId = null
                require(channels.size <= MAX_CHANNELS) {
                    "Playlist contains more than $MAX_CHANNELS channels."
                }
            }
        }
        require(channels.isNotEmpty()) { "No playable channel URLs were found in this M3U playlist." }
        IptvConnectionResult(channels)
    }

    suspend fun loadXtream(
        serverUrl: String,
        username: String,
        password: String
    ): IptvConnectionResult = withContext(Dispatchers.IO) {
        require(username.isNotBlank() && password.isNotBlank()) {
            "Enter both your Xtream username and password."
        }
        val base = validateHttps(serverUrl).trimEnd('/')
        val query = "username=${encode(username.trim())}&password=${encode(password)}"
        val account = JSONObject(request("$base/player_api.php?$query"))
        val userInfo = account.optJSONObject("user_info")
        require(userInfo != null) { "The server did not return a valid Xtream account response." }
        val auth = userInfo.optInt("auth", 0)
        require(auth == 1) {
            userInfo.optString("message").ifBlank { "The provider rejected this username or password." }
        }
        val status = userInfo.optString("status").ifBlank { "Connected" }
        val streams = JSONArray(request("$base/player_api.php?$query&action=get_live_streams"))
        val categories = parseCategories(JSONArray(request("$base/player_api.php?$query&action=get_live_categories")))
        val channels = buildList {
            for (i in 0 until streams.length()) {
                val item = streams.optJSONObject(i) ?: continue
                val streamId = item.optString("stream_id")
                if (streamId.isBlank()) continue
                val categoryId = item.optString("category_id")
                val category = categories[categoryId]
                add(
                    IptvChannel(
                        id = streamId,
                        name = item.optString("name").ifBlank { "Channel $streamId" },
                        streamUrl = "$base/live/${encode(username.trim())}/${encode(password)}/$streamId.ts",
                        logoUrl = item.optString("stream_icon").takeIf { it.startsWith("http") },
                        category = category,
                        tvgId = item.optString("epg_channel_id").takeIf { it.isNotBlank() }
                    )
                )
                require(size <= MAX_CHANNELS) { "Provider returned more than $MAX_CHANNELS live channels." }
            }
        }
        require(channels.isNotEmpty()) { "Login worked, but the provider returned no live channels." }
        IptvConnectionResult(channels, status)
    }

    private fun parseCategories(json: JSONArray): Map<String, String> = buildMap {
        for (i in 0 until json.length()) {
            val item = json.optJSONObject(i) ?: continue
            val id = item.optString("category_id")
            val name = item.optString("category_name")
            if (id.isNotBlank() && name.isNotBlank()) put(id, name)
        }
    }

    private fun request(address: String): String {
        val url = validateHttps(address)
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = false
            setRequestProperty("User-Agent", "NAT-TV/0.2")
            setRequestProperty("Accept", "application/json, audio/x-mpegurl, application/vnd.apple.mpegurl, */*")
        }
        try {
            val status = connection.responseCode
            if (status !in 200..299) {
                throw IllegalStateException(
                    when (status) {
                        401, 403 -> "The provider rejected the login (HTTP $status). Check your details."
                        404 -> "The playlist or API endpoint was not found (HTTP 404). Check the server URL."
                        301, 302, 307, 308 -> "The provider redirected the request. Use its final HTTPS server URL."
                        else -> "Provider request failed with HTTP $status."
                    }
                )
            }
            val stream = connection.inputStream
            val output = StringBuilder()
            stream.bufferedReader(Charsets.UTF_8).useLines { lines ->
                lines.forEach {
                    output.append(it).append('\n')
                    require(output.length <= MAX_RESPONSE_CHARS) {
                        "The provider response is too large for the safety limit."
                    }
                }
            }
            return output.toString()
        } finally {
            connection.disconnect()
        }
    }

    private fun validateHttps(value: String): String {
        val trimmed = value.trim()
        require(trimmed.startsWith("https://", true)) {
            "Use your provider's HTTPS URL so login details and playlist access are protected."
        }
        val parsed = URL(trimmed)
        require(parsed.protocol.equals("https", true) && parsed.host.isNotBlank()) {
            "Enter a valid HTTPS address."
        }
        return trimmed
    }

    private fun attribute(line: String, key: String): String? {
        val quoted = Regex("""(?:^|\s)$key="([^"]*)"""", RegexOption.IGNORE_CASE)
        return quoted.find(line)?.groupValues?.getOrNull(1)
            ?: Regex("""(?:^|\s)$key=([^\s,]+)""", RegexOption.IGNORE_CASE)
                .find(line)?.groupValues?.getOrNull(1)
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    private companion object {
        const val MAX_CHANNELS = 20_000
        const val MAX_RESPONSE_CHARS = 40 * 1024 * 1024
    }
}
