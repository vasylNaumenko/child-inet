package app.childinet.router

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** A router error; the UI builds the localized text from [reason]. */
class RouterException(val reason: Reason, val detail: String? = null, cause: Throwable? = null) :
    Exception(reason.name + (detail?.let { ": $it" } ?: ""), cause) {
    enum class Reason {
        Unreachable, NotTpLink, WrongPassword, LockedOut, Busy, LoginRejected,
        BadResponse, RouterError, NoPassword, SessionClosed, Protocol,
    }

    /** Worth retrying later: the router was away or busy, not misconfigured. */
    val transient: Boolean
        get() = reason in setOf(Reason.Unreachable, Reason.Busy, Reason.SessionClosed, Reason.BadResponse)
}

data class ProfileDevice(val name: String, val mac: String)

/** A TP-Link parental control profile; the internet pause applies to the whole profile. */
data class Profile(
    val id: String,
    val name: String,
    val internetBlocked: Boolean?,
    val devices: List<ProfileDevice>,
    /** The router's "Internet Allowed Time": 7 days (Monday first) × 24 hours, true = allowed; null if unknown. */
    val allowedHours: List<List<Boolean>>? = null,
) {
    /**
     * Whether the router's Allowed Time lets this profile online at [hour] on [dayOfWeek] (1 = Monday … 7 = Sunday).
     * Outside it the router blocks the profile by itself ("Bed Time"), even when it isn't paused.
     */
    fun allowedAt(dayOfWeek: Int, hour: Int): Boolean? = allowedHours?.getOrNull(dayOfWeek - 1)?.getOrNull(hour)
}

data class RouterState(val parentalControlsOn: Boolean?, val profiles: List<Profile>)

/**
 * Client for the TP-Link Archer web API (verified against AX23 v2, firmware 1.10.x).
 * Each operation is its own session: login → requests → logout. The router allows a single
 * administrator, so a long-lived session would keep a person locked out of the web interface.
 * Reads never push another administrator out; commands do (the parent asked for them).
 */
class TpLinkClient(host: String, private val password: String) {
    private val base = "http://" + host.trim().removePrefix("http://").removePrefix("https://").trimEnd('/')

    /** [takeOver]: log out another administrator if one is logged in, instead of failing with Busy. */
    suspend fun state(takeOver: Boolean = false): RouterState = session(takeOver) {
        val enabled = runCatching { read(PATROL_ENABLE).opt("enable").asBool() }.getOrNull()
        RouterState(enabled, parseProfiles(load(PATROL_OWNERS)))
    }

    suspend fun setInternetBlocked(profileId: String, blocked: Boolean) = session(takeOver = true) {
        write(PATROL_BLOCK, listOf("owner_id" to profileId, "internet_blocked" to blocked))
        Unit
    }

    suspend fun enableParentalControls() = session(takeOver = true) {
        write(PATROL_ENABLE, listOf("enable" to "on"))
        Unit
    }

    /** Raw response, for debugging the protocol from tests. */
    internal suspend fun debugCall(path: String, operation: String): String = session(takeOver = true) {
        call(path, listOf("operation" to operation)).toString(2)
    }

    // Interruptible, so a caller's timeout can stop a stuck request.
    private suspend fun <T> session(takeOver: Boolean, block: Session.() -> T): T = lock.withLock {
        runInterruptible(Dispatchers.IO) {
            val s = login(takeOver)
            try {
                s.block()
            } finally {
                runCatching { s.logout() }
            }
        }
    }

    // ---- login ----

    private fun login(takeOver: Boolean): Session {
        val keys = plainPost("/login?form=keys")
        val pwdKey = keys.optJSONArray("password")?.toRsaKey()
            ?: throw RouterException(RouterException.Reason.NotTpLink, base)
        // Like the web UI: first without confirm; if someone else is logged in, retry with confirm=true.
        return loginAttempt(pwdKey, confirm = false)
            ?: (if (takeOver) loginAttempt(pwdKey, confirm = true) else null)
            ?: throw RouterException(RouterException.Reason.Busy)
    }

    private fun loginAttempt(pwdKey: RsaKey, confirm: Boolean): Session? {
        val auth = plainPost("/login?form=auth")
        val signKey = auth.optJSONArray("key")?.toRsaKey()
            ?: throw RouterException(RouterException.Reason.Protocol, "no signing key")
        val crypto = TpLinkCrypto(TpLinkCrypto.passwordHash(password), auth.optLong("seq"), signKey)
        val cookies = mutableMapOf<String, String>()
        val body = TpLinkCrypto.form(
            listOf(
                "password" to TpLinkCrypto.rsaEncryptHex(password, pwdKey),
                "operation" to "login",
                "confirm" to if (confirm) true else null,
            )
        )
        val r = encryptedPost(crypto, "", "/login?form=login", body, withAesKey = true, cookies)
        if (r.optBoolean("success", false)) {
            val stok = r.optJSONObject("data")?.optString("stok").orEmpty()
            if (stok.isEmpty()) throw RouterException(RouterException.Reason.Protocol, "no session token")
            return Session(crypto, stok, cookies)
        }
        val data = r.optJSONObject("data")
        when (r.errorCode()) {
            "user conflict" -> if (!confirm) return null
            "login failed" -> {
                val left = data?.optInt("attemptsAllowed", -1) ?: -1
                throw RouterException(RouterException.Reason.WrongPassword, left.takeIf { it >= 0 }?.toString())
            }
            "exceeded max attempts" -> throw RouterException(RouterException.Reason.LockedOut)
        }
        throw RouterException(RouterException.Reason.LoginRejected, r.errorCode().ifEmpty { "?" })
    }

    private inner class Session(
        val crypto: TpLinkCrypto,
        val stok: String,
        val cookies: MutableMap<String, String>,
    ) {
        fun read(path: String): JSONObject = call(path, listOf("operation" to "read")).optJSONObject("data") ?: JSONObject()

        fun load(path: String): Any? = call(path, listOf("operation" to "load")).opt("data")

        fun write(path: String, params: List<Pair<String, Any?>>): JSONObject =
            call(path, listOf("operation" to "write") + params)

        fun call(path: String, params: List<Pair<String, Any?>>): JSONObject {
            val r = encryptedPost(crypto, stok, path, TpLinkCrypto.form(params), withAesKey = false, cookies)
            if (!r.optBoolean("success", false)) {
                throw RouterException(RouterException.Reason.RouterError, r.errorCode().ifEmpty { "?" })
            }
            return r
        }

        fun logout() {
            encryptedPost(crypto, stok, "/admin/system?form=logout", "", withAesKey = false, cookies)
        }
    }

    // ---- HTTP ----

    /** Unencrypted pre-login requests; returns the data field. */
    private fun plainPost(path: String): JSONObject {
        val (_, text) = httpPost("$base/cgi-bin/luci/;stok=$path", "operation=read", null)
        val json = parseJson(text) ?: throw RouterException(RouterException.Reason.NotTpLink, base)
        return json.optJSONObject("data") ?: JSONObject()
    }

    private fun encryptedPost(
        crypto: TpLinkCrypto,
        stok: String,
        path: String,
        plain: String,
        withAesKey: Boolean,
        cookies: MutableMap<String, String>,
    ): JSONObject {
        val (code, text) = httpPost("$base/cgi-bin/luci/;stok=$stok$path", crypto.encryptRequest(plain, withAesKey), cookies)
        if (code == 403) throw RouterException(RouterException.Reason.SessionClosed)
        val outer = parseJson(text)
            // On errors (HTTP 500) the router returns the encrypted body without the {"data": …} wrapper.
            ?: return runCatching { JSONObject(crypto.aesDecrypt(text)) }.getOrElse {
                throw RouterException(RouterException.Reason.BadResponse, "HTTP $code")
            }
        val sealed = outer.opt("data") as? String ?: return outer
        return runCatching { JSONObject(crypto.aesDecrypt(sealed)) }
            .getOrElse { JSONObject().put("success", false).put("errorCode", "timeout") }
    }

    private fun httpPost(url: String, body: String, cookies: MutableMap<String, String>?): Pair<Int, String> {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 3_000
            c.readTimeout = 5_000
            c.useCaches = false
            c.instanceFollowRedirects = false
            c.requestMethod = "POST"
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            c.setRequestProperty("Cache-Control", "no-cache")
            c.setRequestProperty("Origin", base)
            c.setRequestProperty("Referer", "$base/webpages/index.html")
            if (!cookies.isNullOrEmpty()) {
                c.setRequestProperty("Cookie", cookies.entries.joinToString("; ") { "${it.key}=${it.value}" })
            }
            c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = c.responseCode
            if (cookies != null) {
                c.headerFields.filterKeys { it.equals("Set-Cookie", ignoreCase = true) }.values.flatten().forEach { h ->
                    val pair = h.substringBefore(';')
                    val name = pair.substringBefore('=').trim()
                    if (name.isNotEmpty() && pair.contains('=')) cookies[name] = pair.substringAfter('=').trim()
                }
            }
            val stream = if (code >= 400) c.errorStream else c.inputStream
            return code to (stream?.bufferedReader()?.use { it.readText() }.orEmpty())
        } catch (e: IOException) {
            throw RouterException(RouterException.Reason.Unreachable, base, e)
        } finally {
            c.disconnect()
        }
    }

    companion object {
        /** One router, one administrator: sessions from all clients (e.g. old and new password) take turns. */
        private val lock = Mutex()

        private const val PATROL_ENABLE = "/admin/smart_network?form=patrol_enable"
        private const val PATROL_OWNERS = "/admin/smart_network?form=patrol_owner_list"
        private const val PATROL_BLOCK = "/admin/smart_network?form=patrol_owner_block"

        internal fun parseProfiles(data: Any?): List<Profile> {
            val arr = when (data) {
                is JSONArray -> data
                is JSONObject -> data.optJSONArray("list") ?: data.optJSONArray("data") ?: JSONArray()
                else -> JSONArray()
            }
            return (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = o.opt("owner_id")?.toString()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val clients = o.optJSONArray("client_list") ?: JSONArray()
                Profile(
                    id = id,
                    name = o.optString("name").ifBlank { "#$id" },
                    internetBlocked = o.opt("internet_blocked").asBool(),
                    devices = (0 until clients.length()).mapNotNull { j ->
                        val d = clients.optJSONObject(j) ?: return@mapNotNull null
                        val mac = d.optString("mac").uppercase()
                        ProfileDevice(d.optString("name").ifBlank { mac }, mac)
                    },
                    allowedHours = parseAllowedHours(o),
                )
            }
        }

        /** `mon_time` … `sun_time`: 24 flags per day, 1 = internet allowed that hour. Null if any day is missing. */
        private fun parseAllowedHours(o: JSONObject): List<List<Boolean>>? =
            listOf("mon", "tue", "wed", "thu", "fri", "sat", "sun").map { day ->
                val hours = o.optJSONArray("${day}_time")?.takeIf { it.length() == 24 } ?: return null
                (0 until 24).map { h -> hours.opt(h).asBool() == true }
            }

        private fun Any?.asBool(): Boolean? = when (this) {
            is Boolean -> this
            is Number -> toInt() != 0
            is String -> when (lowercase()) {
                "true", "on", "1", "yes" -> true
                "false", "off", "0", "no" -> false
                else -> null
            }
            else -> null
        }

        private fun JSONArray.toRsaKey(): RsaKey? =
            if (length() >= 2) RsaKey(optString(0), optString(1)) else null

        /** The error code may come in any of these fields; the web UI merges them the same way. */
        private fun JSONObject.errorCode(): String =
            listOf("errorCode", "error", "error_code", "errorcode")
                .firstNotNullOfOrNull { k -> opt(k)?.toString()?.takeIf { it.isNotBlank() && it != "null" } }
                ?: optJSONObject("data")?.opt("errorcode")?.toString().orEmpty()

        private fun parseJson(s: String): JSONObject? = runCatching { JSONObject(s) }.getOrNull()
    }
}
