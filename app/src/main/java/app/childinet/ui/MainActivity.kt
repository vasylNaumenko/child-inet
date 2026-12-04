package app.childinet.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.childinet.control.Notifier

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        setContent { ChildInetTheme { App() } }
    }
}

@Composable
private fun App(vm: MainViewModel = viewModel()) {
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }

    val refreshing by vm.refreshing.collectAsStateWithLifecycle()
    val routerError by vm.routerError.collectAsStateWithLifecycle()
    val parentalOff by vm.parentalOff.collectAsStateWithLifecycle()

    when (vm.screen) {
        Screen.Onboarding -> {
            val step = vm.wizardStep
            BackHandler(enabled = step.prev != null) { step.prev?.let(vm::wizardGo) }
            val profiles by vm.routerProfiles.collectAsStateWithLifecycle()
            OnboardingScreen(
                step = step,
                snackbar = snackbar,
                initialHost = vm.savedHost,
                hasPassword = vm.hasPassword,
                connecting = vm.connecting,
                connectError = vm.connectError,
                profiles = profiles,
                parentalOff = parentalOff,
                refreshing = refreshing,
                routerError = routerError,
                onGo = vm::wizardGo,
                onConnect = vm::connect,
                onCheckAgain = { vm.refresh(force = true) },
                onEnableParental = vm::enableParentalControls,
                onFinish = vm::finishOnboarding,
            )
        }

        Screen.Settings -> {
            BackHandler(enabled = vm.hasPassword) { vm.closeSettings() }
            SettingsScreen(
                initialHost = vm.savedHost,
                hasPassword = vm.hasPassword,
                connecting = vm.connecting,
                connectError = vm.connectError,
                snackbar = snackbar,
                onBack = vm::closeSettings,
                onSave = vm::connect,
                onOpenAppSettings = {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                    )
                },
                onRerunSetup = vm::restartOnboarding,
            )
        }

        Screen.Home -> {
            NotificationPermissionRequest()
            // Re-read the router whenever the screen comes back; the countdowns themselves run locally.
            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refresh() }
            val cards by vm.cards.collectAsStateWithLifecycle()
            val link by vm.link.collectAsStateWithLifecycle()
            HomeScreen(
                cards = cards,
                routerError = routerError,
                link = link,
                parentalOff = parentalOff,
                refreshing = refreshing,
                snackbar = snackbar,
                onRefresh = { vm.refresh(force = true) },
                onSettings = vm::openSettings,
                onEnableParental = vm::enableParentalControls,
                onStart = vm::start,
                onStopNow = vm::stopNow,
                onExtend = vm::extend,
                onCancelTimer = vm::cancelTimer,
                onAllow = vm::allow,
                onBlock = vm::block,
            )
        }
    }
}

/** Asks once per launch if notifications can't be shown (the wizard asks first). */
@Composable
private fun NotificationPermissionRequest() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (!Notifier.canPost(context)) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}
