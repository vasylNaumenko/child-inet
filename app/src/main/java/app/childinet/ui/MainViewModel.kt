package app.childinet.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.childinet.ChildInetApp
import app.childinet.R
import app.childinet.data.Preset
import app.childinet.data.Schedule
import app.childinet.data.Storage
import app.childinet.describe
import app.childinet.router.Profile
import app.childinet.router.ProfileDevice
import app.childinet.router.RouterState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDateTime

enum class Screen { Onboarding, Home, Settings }

/** Steps of the first-run setup wizard. */
enum class WizardStep {
    Welcome, Router, Profiles, Permissions;

    val prev: WizardStep? get() = entries.getOrNull(ordinal - 1)
    val next: WizardStep? get() = entries.getOrNull(ordinal + 1)
}

data class ProfileCard(
    val id: String,
    val name: String,
    val devices: List<ProfileDevice>,
    /** Paused on the router; null if unknown (no connection). */
    val blocked: Boolean?,
    val schedule: Schedule?,
    val preset: Preset,
    val busy: Boolean,
    /** The router's Internet Allowed Time blocks the profile right now (its own "Bed Time"). */
    val outsideAllowedTime: Boolean = false,
)

/** Router connection status shown in the header. */
enum class Link { Connecting, Online, Offline }

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val graph = (app as ChildInetApp).graph
    private val storage = graph.storage
    private val controller = graph.controller

    var screen by mutableStateOf(if (storage.onboarded) Screen.Home else Screen.Onboarding)
        private set

    var wizardStep by mutableStateOf(WizardStep.Welcome)
        private set

    private val routerState = MutableStateFlow<RouterState?>(null)
    private val busy = MutableStateFlow<Set<String>>(emptySet())
    private var lastRefreshAt = 0L

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    private val _routerError = MutableStateFlow<String?>(null)
    val routerError: StateFlow<String?> = _routerError.asStateFlow()

    /** Profiles from the router for the wizard step; null until loaded. */
    val routerProfiles: StateFlow<List<Profile>?> = routerState.map { it?.profiles }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val link: StateFlow<Link> = combine(routerState, _routerError) { state, error ->
        when {
            error != null -> Link.Offline
            state != null -> Link.Online
            else -> Link.Connecting
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, Link.Connecting)

    val parentalOff: StateFlow<Boolean> = routerState.map { it?.parentalControlsOn == false }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    /** Profiles from the router; the cached list while there is no connection. */
    val cards: StateFlow<List<ProfileCard>> =
        combine(storage.profiles, storage.schedules, storage.presets, routerState, busy) { cached, schedules, presets, state, busyIds ->
            val profiles = state?.profiles ?: cached.map { Profile(it.id, it.name, null, emptyList()) }
            val now = LocalDateTime.now()
            profiles.map { p ->
                ProfileCard(
                    id = p.id,
                    name = p.name,
                    devices = p.devices,
                    blocked = p.internetBlocked,
                    schedule = schedules[p.id],
                    preset = presets[p.id] ?: Storage.DEFAULT_PRESET,
                    busy = p.id in busyIds,
                    outsideAllowedTime = p.allowedAt(now.dayOfWeek.value, now.hour) == false,
                )
            }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Error of the last router check in settings or the wizard. */
    var connectError by mutableStateOf<String?>(null)
        private set
    var connecting by mutableStateOf(false)
        private set

    val savedHost: String get() = storage.host
    val hasPassword: Boolean get() = storage.hasPassword()

    init {
        viewModelScope.launch(Dispatchers.IO) { attempt { controller.restoreTimers() } }
        // A timer finished in the background (its schedule disappeared): the router state changed, re-read it.
        viewModelScope.launch {
            storage.schedules.map { it.keys }
                .runningFold(emptySet<String>() to emptySet<String>()) { (_, prev), now -> prev to now }
                .drop(2)
                .collect { (prev, now) -> if (screen == Screen.Home && (prev - now).isNotEmpty()) refresh(force = true) }
        }
    }

    /** Re-reads the router. Skipped if it was read moments ago, unless [force]d. Never logs out other admins. */
    fun refresh(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!storage.hasPassword() || _refreshing.value || (!force && now - lastRefreshAt < MIN_REFRESH_GAP_MS)) return
        lastRefreshAt = now
        viewModelScope.launch {
            _refreshing.value = true
            attempt { withContext(Dispatchers.IO) { controller.loadState() } }
                .onSuccess {
                    routerState.value = it
                    _routerError.value = null
                }
                .onFailure { _routerError.value = it.describe(getApplication()) }
            _refreshing.value = false
        }
    }

    /** Let them play for [playMinutes] (0 = block right away), then [offMinutes] offline; remembers the sliders. */
    fun start(id: String, playMinutes: Int, offMinutes: Int) = act(id, blockedAfter = playMinutes == 0) {
        storage.savePreset(id, Preset(playMinutes, offMinutes))
        controller.start(id, playMinutes, offMinutes)
    }

    /** End play time now and start the break; the sliders stay as they were. */
    fun stopNow(id: String, offMinutes: Int) = act(id, blockedAfter = true) { controller.start(id, 0, offMinutes) }

    fun allow(id: String) = act(id, blockedAfter = false) { controller.allow(id) }

    fun block(id: String) = act(id, blockedAfter = true) { controller.block(id) }

    /** No router call: just moves the block moment. */
    fun extend(id: String, minutes: Int) = background { controller.extend(id, minutes) }

    fun cancelTimer(id: String) = background { controller.cancelTimer(id) }

    fun enableParentalControls() {
        viewModelScope.launch {
            attempt { withContext(Dispatchers.IO) { controller.enableParentalControls() } }
                .onSuccess { _messages.send(text(R.string.msg_parental_enabled)) }
                .onFailure { _messages.send(it.describe(getApplication())) }
            refresh(force = true)
        }
    }

    fun wizardGo(step: WizardStep) {
        connectError = null
        wizardStep = step
        if (step == WizardStep.Profiles) refresh(force = true)
    }

    fun finishOnboarding() {
        background { storage.onboarded = true }
        screen = Screen.Home
    }

    fun restartOnboarding() {
        wizardStep = WizardStep.Welcome
        screen = Screen.Onboarding
    }

    fun openSettings() {
        connectError = null
        screen = Screen.Settings
    }

    fun closeSettings() {
        if (storage.hasPassword()) screen = Screen.Home
    }

    /** Checks the router with these credentials; saves them only if the login works. */
    fun connect(host: String, password: String) {
        if (connecting) return
        viewModelScope.launch {
            connecting = true
            connectError = null
            attempt { withContext(Dispatchers.IO) { controller.connect(host, password) } }
                .onSuccess { state ->
                    routerState.value = state
                    _routerError.value = null
                    lastRefreshAt = System.currentTimeMillis()
                    if (screen == Screen.Onboarding) {
                        wizardStep = WizardStep.Profiles
                    } else {
                        screen = Screen.Home
                        _messages.send(text(R.string.msg_connected, state.profiles.size))
                    }
                }
                .onFailure { connectError = it.describe(getApplication()) }
            connecting = false
        }
    }

    /** Router command for one profile: the card shows progress, the result is applied right away. */
    private fun act(id: String, blockedAfter: Boolean, action: suspend () -> Unit) {
        if (id in busy.value) return
        viewModelScope.launch {
            busy.update { it + id }
            attempt { withContext(Dispatchers.IO) { action() } }
                .onSuccess {
                    routerState.update { s ->
                        s?.copy(profiles = s.profiles.map { if (it.id == id) it.copy(internetBlocked = blockedAfter) else it })
                    }
                    _routerError.value = null
                }
                .onFailure { _messages.send(it.describe(getApplication())) }
            busy.update { it - id }
        }
    }

    private fun background(block: suspend () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) { attempt { block() } }
    }

    private fun text(id: Int, vararg args: Any): String = getApplication<Application>().getString(id, *args)

    private companion object {
        const val MIN_REFRESH_GAP_MS = 10_000L
    }
}

/** Like runCatching, but lets coroutine cancellation through. */
private suspend fun <T> attempt(block: suspend () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }
