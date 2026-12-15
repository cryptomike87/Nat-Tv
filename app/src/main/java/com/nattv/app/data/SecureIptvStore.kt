package com.nattv.app.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.nattv.app.domain.model.Program
import com.nattv.app.domain.model.TvChannel
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class SavedIptvAccount(
    val id: String,
    val name: String,
    val type: String,
    val serverUrl: String,
    val username: String = "",
    val password: String = ""
)

data class SavedAppState(
    val accounts: List<SavedIptvAccount> = emptyList(),
    val channels: List<TvChannel> = emptyList(),
    val programmes: List<Program> = emptyList(),
    val epgUrl: String = "",
    val epgUsername: String = "",
    val epgPassword: String = "",
    val lastChannelId: String? = null
)

/**
 * Stores provider credentials and local playlist/guide data in one AES-GCM encrypted
 * SharedPreferences value. The AES key is generated in Android Keystore and is not exportable.
 */
class SecureIptvStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("nattv_vault", Context.MODE_PRIVATE)

    @Synchronized
    fun load(): SavedAppState {
        val encoded = prefs.getString("vault", null) ?: return SavedAppState()
        return try {
            val packed = Base64.decode(encoded, Base64.NO_WRAP)
            require(packed.size > 12)
            val iv = packed.copyOfRange(0, 12)
            val encrypted = packed.copyOfRange(12, packed.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            decodeState(String(cipher.doFinal(encrypted), Charsets.UTF_8))
        } catch (_: Exception) {
            SavedAppState()
        }
    }

    @Synchronized
    fun save(state: SavedAppState) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(encodeState(state).toByteArray(Charsets.UTF_8))
        val packed = cipher.iv + encrypted
        check(prefs.edit().putString("vault", Base64.encodeToString(packed, Base64.NO_WRAP)).commit()) {
            "Could not save NAT TV account data."
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private fun encodeState(state: SavedAppState): String {
        val root = JSONObject()
        root.put("accounts", JSONArray().apply {
            state.accounts.forEach { a ->
                put(JSONObject().apply {
                    put("id", a.id); put("name", a.name); put("type", a.type)
                    put("url", a.serverUrl); put("username", a.username); put("password", a.password)
                })
            }
        })
        root.put("channels", JSONArray().apply {
            state.channels.forEach { c ->
                put(JSONObject().apply {
                    put("id", c.id); put("accountId", c.accountId); put("name", c.name)
                    put("url", c.streamUrl); put("logo", c.logoUrl); put("group", c.groupName)
                    put("tvgId", c.tvgId); put("favorite", c.isFavorite)
                })
            }
        })
        root.put("programmes", JSONArray().apply {
            state.programmes.forEach { p ->
                put(JSONObject().apply {
                    put("id", p.id); put("accountId", p.accountId); put("channelId", p.channelId)
                    put("title", p.title); put("description", p.description)
                    put("start", p.startUtcMillis); put("end", p.endUtcMillis)
                })
            }
        })
        root.put("epgUrl", state.epgUrl); root.put("epgUsername", state.epgUsername)
        root.put("epgPassword", state.epgPassword); root.put("lastChannelId", state.lastChannelId)
        return root.toString()
    }

    private fun decodeState(json: String): SavedAppState {
        val root = JSONObject(json)
        val accounts = mutableListOf<SavedIptvAccount>()
        val accountArray = root.optJSONArray("accounts") ?: JSONArray()
        for (i in 0 until accountArray.length()) {
            val a = accountArray.optJSONObject(i) ?: continue
            accounts += SavedIptvAccount(
                a.optString("id"), a.optString("name"), a.optString("type"),
                a.optString("url"), a.optString("username"), a.optString("password")
            )
        }
        val channels = mutableListOf<TvChannel>()
        val channelArray = root.optJSONArray("channels") ?: JSONArray()
        for (i in 0 until channelArray.length()) {
            val c = channelArray.optJSONObject(i) ?: continue
            channels += TvChannel(
                c.optString("id"), c.optString("accountId"), c.optString("name"),
                c.optString("url"), c.optString("logo").takeIf { it.isNotBlank() && it != "null" },
                c.optString("group").takeIf { it.isNotBlank() && it != "null" },
                c.optString("tvgId").takeIf { it.isNotBlank() && it != "null" },
                c.optBoolean("favorite")
            )
        }
        val programmes = mutableListOf<Program>()
        val programmeArray = root.optJSONArray("programmes") ?: JSONArray()
        for (i in 0 until programmeArray.length()) {
            val p = programmeArray.optJSONObject(i) ?: continue
            programmes += Program(
                p.optString("id"), p.optString("accountId"), p.optString("channelId"),
                p.optString("title"), p.optString("description").takeIf { it.isNotBlank() && it != "null" },
                p.optLong("start"), p.optLong("end")
            )
        }
        return SavedAppState(
            accounts, channels, programmes, root.optString("epgUrl"),
            root.optString("epgUsername"), root.optString("epgPassword"),
            root.optString("lastChannelId").takeIf { it.isNotBlank() && it != "null" }
        )
    }

    private companion object { const val KEY_ALIAS = "nattv_account_vault_v1" }
}
