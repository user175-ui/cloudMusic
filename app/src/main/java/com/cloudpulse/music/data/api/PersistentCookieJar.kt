package com.cloudpulse.music.data.api

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import java.util.concurrent.ConcurrentHashMap

/**
 * 持久化网易云 CookieJar：支持自动保存扫码登录下发的 Cookie，也支持手动导入 MUSIC_U。
 */
class PersistentCookieJar(
    private val dataStore: DataStore<Preferences>
) : CookieJar {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cookieMap = ConcurrentHashMap<String, String>()

    companion object {
        private val KEY_COOKIES = stringPreferencesKey("netease_cookies_raw")
        private const val DOMAIN = "music.163.com"
    }

    init {
        runBlocking {
            val saved = dataStore.data.first()[KEY_COOKIES].orEmpty()
            parseAndStore(saved)
        }
        if (!cookieMap.containsKey("os")) {
            cookieMap["os"] = "pc"
            cookieMap["appver"] = "3.0.18.203152"
        }
    }

    private fun isTrustedHost(host: String): Boolean {
        return host.equals(DOMAIN, ignoreCase = true) ||
            host.endsWith(".$DOMAIN", ignoreCase = true)
    }

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (cookies.isEmpty() || !isTrustedHost(url.host)) return
        var changed = false
        for (c in cookies) {
            if (c.value.isNotBlank()) {
                cookieMap[c.name] = c.value
                changed = true
            }
        }
        if (changed) persistAsync()
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        if (!isTrustedHost(url.host)) return emptyList()
        return cookieMap.entries.map { (name, value) ->
            Cookie.Builder()
                .name(name)
                .value(value)
                .domain(DOMAIN)
                .path("/")
                .build()
        }
    }

    fun getCsrfToken(): String = cookieMap["__csrf"].orEmpty()

    fun hasMusicU(): Boolean = !cookieMap["MUSIC_U"].isNullOrBlank()

    fun importRawCookie(rawInput: String) {
        val cleaned = rawInput.trim()
        if (cleaned.isBlank()) return
        if (!cleaned.contains("=")) {
            cookieMap["MUSIC_U"] = cleaned
        } else {
            parseAndStore(cleaned)
        }
        persistAsync()
    }

    fun clearAuthCookies() {
        cookieMap.remove("MUSIC_U")
        cookieMap.remove("__csrf")
        cookieMap.remove("MUSIC_A")
        persistAsync()
    }

    private fun parseAndStore(raw: String) {
        if (raw.isBlank()) return
        raw.split(";").forEach { segment ->
            val idx = segment.indexOf('=')
            if (idx > 0) {
                val name = segment.substring(0, idx).trim()
                val value = segment.substring(idx + 1).trim()
                if (name.isNotEmpty() && value.isNotEmpty()) {
                    cookieMap[name] = value
                }
            }
        }
    }

    private fun persistAsync() {
        val serialized = cookieMap.entries.joinToString("; ") { "${it.key}=${it.value}" }
        scope.launch {
            dataStore.edit { prefs -> prefs[KEY_COOKIES] = serialized }
        }
    }
}
