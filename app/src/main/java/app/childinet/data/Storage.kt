package app.childinet.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** A parental control profile as last seen on the router. */
data class SavedProfile(val id: String, val name: String)

/**
 * A profile timer with two phases:
 * playing: online until [blockAt], then offline for [offMinutes];
 * on a break: offline until [unblockAt].
 */
data class Schedule(
    /** Start of the current phase; the countdown ring progress is measured from it. */
    val phaseStart: Long,
    val blockAt: Long? = null,
    val unblockAt: Long? = null,
    val offMinutes: Int,
) {
    val playing: Boolean get() = blockAt != null
    val nextAt: Long? get() = blockAt ?: unblockAt
}

/** Slider positions of a profile, remembered between launches. */
data class Preset(val playMinutes: Int, val offMinutes: Int)

/**
 * Settings, the last known profile list, timers and sliders.
 * Written with commit(): receivers change timers too, and the process may die right after.
 */
class Storage(context: Context) {
    private val prefs = context.getSharedPreferences("childinet", Context.MODE_PRIVATE)

    private val _profiles = MutableStateFlow(readProfiles())
    val profiles: StateFlow<List<SavedProfile>> = _profiles.asStateFlow()

    private val _schedules = MutableStateFlow(readSchedules())
    val schedules: StateFlow<Map<String, Schedule>> = _schedules.asStateFlow()

    private val _presets = MutableStateFlow(readPresets())
    val presets: StateFlow<Map<String, Preset>> = _presets.asStateFlow()

    val host: String get() = prefs.getString(K_HOST, null) ?: DEFAULT_HOST

    fun hasPassword(): Boolean = prefs.contains(K_PASSWORD)

    fun password(): String? = prefs.getString(K_PASSWORD, null)?.let(SecretBox::decrypt)

    /** An empty password keeps the saved one. */
    fun saveRouter(host: String, password: String) {
        val sealed = password.takeIf { it.isNotEmpty() }?.let(SecretBox::encrypt)
        prefs.edit(commit = true) {
            putString(K_HOST, host)
            if (sealed != null) putString(K_PASSWORD, sealed)
        }
    }

    fun nameOf(profileId: String): String = _profiles.value.firstOrNull { it.id == profileId }?.name ?: "#$profileId"

    /** Setup wizard completed. Installs configured before the wizard existed count as completed. */
    var onboarded: Boolean
        get() = prefs.getBoolean(K_ONBOARDED, hasPassword())
        set(value) = prefs.edit(commit = true) { putBoolean(K_ONBOARDED, value) }

    @Synchronized
    fun saveProfiles(list: List<SavedProfile>) {
        if (list == _profiles.value) return
        val json = JSONArray(list.map { JSONObject().put("id", it.id).put("name", it.name) })
        prefs.edit(commit = true) { putString(K_PROFILES, json.toString()) }
        _profiles.value = list
    }

    @Synchronized
    fun setSchedule(id: String, schedule: Schedule) = writeSchedules(_schedules.value + (id to schedule))

    @Synchronized
    fun clearSchedule(id: String) {
        if (_schedules.value.containsKey(id)) writeSchedules(_schedules.value - id)
    }

    @Synchronized
    fun savePreset(id: String, preset: Preset) {
        val next = _presets.value + (id to preset)
        val json = JSONObject().apply { next.forEach { (k, p) -> put(k, JSONObject().put("p", p.playMinutes).put("o", p.offMinutes)) } }
        prefs.edit(commit = true) { putString(K_PRESETS, json.toString()) }
        _presets.value = next
    }

    private fun writeSchedules(map: Map<String, Schedule>) {
        val json = JSONObject().apply {
            map.forEach { (id, s) ->
                put(
                    id,
                    JSONObject().put("s", s.phaseStart).put("m", s.offMinutes)
                        .apply { s.blockAt?.let { put("b", it) }; s.unblockAt?.let { put("u", it) } },
                )
            }
        }
        prefs.edit(commit = true) { putString(K_SCHEDULES, json.toString()) }
        _schedules.value = map
    }

    private fun readProfiles(): List<SavedProfile> = runCatching {
        val arr = JSONArray(prefs.getString(K_PROFILES, "[]"))
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            SavedProfile(o.getString("id"), o.getString("name"))
        }
    }.getOrDefault(emptyList())

    private fun readSchedules(): Map<String, Schedule> = runCatching {
        val o = JSONObject(prefs.getString(K_SCHEDULES, "{}")!!)
        o.keys().asSequence().associateWith { id ->
            val s = o.getJSONObject(id)
            Schedule(
                phaseStart = s.getLong("s"),
                blockAt = if (s.has("b")) s.getLong("b") else null,
                unblockAt = if (s.has("u")) s.getLong("u") else null,
                offMinutes = s.getInt("m"),
            )
        }
    }.getOrDefault(emptyMap())

    private fun readPresets(): Map<String, Preset> = runCatching {
        val o = JSONObject(prefs.getString(K_PRESETS, "{}")!!)
        o.keys().asSequence().associateWith { id ->
            val p = o.getJSONObject(id)
            Preset(p.getInt("p"), p.getInt("o"))
        }
    }.getOrDefault(emptyMap())

    companion object {
        const val DEFAULT_HOST = "192.168.0.1"
        val DEFAULT_PRESET = Preset(playMinutes = 30, offMinutes = 15)
        private const val K_HOST = "host"
        private const val K_PASSWORD = "password"
        private const val K_PROFILES = "profiles"
        private const val K_SCHEDULES = "schedules"
        private const val K_PRESETS = "presets"
        private const val K_ONBOARDED = "onboarded"
    }
}
