package app.childinet.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.childinet.ChildInetApp
import app.childinet.R
import app.childinet.describe
import app.childinet.data.Preset
import app.childinet.data.Schedule
import app.childinet.data.Storage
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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Screen { Onboarding, Home, Settings }

/** Steps of the first-run setup wizard. */
enum class WizardStep { Welcome, Router, Profiles, Permissions }

data class ProfileCard(
    val id: String,
    val name: String,
    val devices: List<ProfileDevice>,
    /** Paused on the router; null if unknown (no connection). */
    val blocked: Boolean?,
    val schedule: Schedule?,
    val preset: Preset,
    val busy: Boolean,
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

    /** Profiles from the router for the wizard step; null until loaded. */
    val routerProfiles: StateFlow<List<Profile>?> = routerState.map { it?.profiles }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    private val _routerError = MutableStateFlow<String?>(null)
    val routerError: StateFlow<String?> = _routerError.asStateFlow()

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
            profiles.map { p ->
                ProfileCard(
                    id = p.id,
                    name = p.name,
                    devices = p.devices,
                    blocked = p.internetBlocked,
                    schedule = schedules[p.id],
                    preset = presets[p.id] ?: Storage.DEFAULT_PRESET,
                    busy = p.id in busyIds,
                )
            }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    var settingsBusy by mutableStateOf(false)
        private set
    var settingsResult by mutableStateOf<Pair<Boolean, String>?>(null)
        private set

    val savedHost: String get() = storage.host
    val hasPassword: Boolean get() = storage.hasPassword()

    init {
        viewModelScope.launch(Dispatchers.IO) { runCatching { controller.restoreTimers() } }
        // A timer fired in the background: sync with the router.
        viewModelScope.launch {
            storage.schedules.map { m -> m.mapValues { it.value.playing } }.distinctUntilChanged().drop(1).collect {
                if (screen == Screen.Home) refresh()
            }
        }
    }

    fun refresh() {
        if (!storage.hasPassword() || _refreshing.value) return
        viewModelScope.launch {
            _refreshing.value = true
            try {
                routerState.value = withContext(Dispatchers.IO) { controller.loadState() }
                _routerError.value = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _routerError.value = e.userMessage()
            } finally {
                _refreshing.value = false
            }
        }
    }

    /** Let them play for [playMinutes] (0 = block right away), then [offMinutes] offline. */
    fun start(id: String, playMinutes: Int, offMinutes: Int) =
        act(id, blockedAfter = playMinutes == 0) { controller.start(id, playMinutes, offMinutes) }

    fun allow(id: String) = act(id, blockedAfter = false) { controller.allow(id) }

    fun block(id: String) = act(id, blockedAfter = true) { controller.block(id) }

    /** No router call: just moves the block moment. */
    fun extend(id: String, minutes: Int) {
        viewModelScope.launch(Dispatchers.IO) { controller.extend(id, minutes) }
    }

    fun cancelTimer(id: String) {
        viewModelScope.launch(Dispatchers.IO) { controller.cancelTimer(id) }
    }

    fun enableParentalControls() {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { controller.enableParentalControls() }
                _messages.send(text(R.string.msg_parental_enabled))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _messages.send(e.describe(getApplication()))
            }
            refresh()
        }
    }

    fun wizardGo(step: WizardStep) {
        settingsResult = null
        wizardStep = step
        if (step == WizardStep.Profiles) refresh()
    }

    fun finishOnboarding() {
        storage.onboarded = true
        screen = Screen.Home
        refresh()
    }

    fun restartOnboarding() {
        wizardStep = WizardStep.Welcome
        screen = Screen.Onboarding
    }

    private fun act(id: String, blockedAfter: Boolean, action: suspend () -> Unit) {
        if (id in busy.value) return
        viewModelScope.launch {
            busy.update { it + id }
            try {
                withContext(Dispatchers.IO) { action() }
                // Show the new state right away, then sync with the router.
                routerState.update { s ->
                    s?.copy(profiles = s.profiles.map { if (it.id == id) it.copy(internetBlocked = blockedAfter) else it })
                }
                _routerError.value = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _messages.send(e.userMessage())
            } finally {
                busy.update { it - id }
            }
            refresh()
        }
    }

    fun openSettings() {
        settingsResult = null
        screen = Screen.Settings
    }

    fun closeSettings() {
        if (storage.hasPassword()) screen = Screen.Home
    }

    fun saveSettings(host: String, password: String) {
        if (settingsBusy) return
        viewModelScope.launch {
            settingsBusy = true
            settingsResult = null
            try {
                val state = withContext(Dispatchers.IO) {
                    storage.saveRouter(host, password)
                    graph.routers.reset()
                    controller.loadState()
                }
                routerState.value = state
                _routerError.value = null
                if (screen == Screen.Onboarding) {
                    wizardStep = WizardStep.Profiles
                } else {
                    screen = Screen.Home
                    _messages.send(text(R.string.msg_connected, state.profiles.size))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                settingsResult = false to e.userMessage()
            } finally {
                settingsBusy = false
            }
        }
    }

    private fun Exception.userMessage(): String = describe(getApplication())

    private fun text(id: Int, vararg args: Any): String = getApplication<Application>().getString(id, *args)
}
