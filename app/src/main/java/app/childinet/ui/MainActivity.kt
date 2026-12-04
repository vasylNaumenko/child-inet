package app.childinet.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay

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

    when (vm.screen) {
        Screen.Onboarding -> {
            val step = vm.wizardStep
            BackHandler(enabled = step != WizardStep.Welcome) {
                vm.wizardGo(WizardStep.entries[step.ordinal - 1])
            }
            val profiles by vm.routerProfiles.collectAsStateWithLifecycle()
            val parentalOff by vm.parentalOff.collectAsStateWithLifecycle()
            val refreshing by vm.refreshing.collectAsStateWithLifecycle()
            val routerError by vm.routerError.collectAsStateWithLifecycle()
            OnboardingScreen(
                step = step,
                snackbar = snackbar,
                initialHost = vm.savedHost,
                hasPassword = vm.hasPassword,
                connectBusy = vm.settingsBusy,
                connectResult = vm.settingsResult,
                profiles = profiles,
                parentalOff = parentalOff,
                refreshing = refreshing,
                routerError = routerError,
                onGo = vm::wizardGo,
                onConnect = vm::saveSettings,
                onCheckAgain = vm::refresh,
                onEnableParental = vm::enableParentalControls,
                onFinish = vm::finishOnboarding,
            )
        }

        Screen.Settings -> {
            BackHandler(enabled = vm.hasPassword) { vm.closeSettings() }
            SettingsScreen(
                initialHost = vm.savedHost,
                hasPassword = vm.hasPassword,
                busy = vm.settingsBusy,
                result = vm.settingsResult,
                snackbar = snackbar,
                onBack = vm::closeSettings,
                onSave = vm::saveSettings,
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
            // While the screen is visible, sync with the router every 30 seconds.
            val lifecycleOwner = LocalLifecycleOwner.current
            LaunchedEffect(lifecycleOwner) {
                lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                    while (true) {
                        vm.refresh()
                        delay(30_000)
                    }
                }
            }
            val cards by vm.cards.collectAsStateWithLifecycle()
            val routerError by vm.routerError.collectAsStateWithLifecycle()
            val link by vm.link.collectAsStateWithLifecycle()
            val parentalOff by vm.parentalOff.collectAsStateWithLifecycle()
            val refreshing by vm.refreshing.collectAsStateWithLifecycle()
            HomeScreen(
                cards = cards,
                routerError = routerError,
                link = link,
                parentalOff = parentalOff,
                refreshing = refreshing,
                snackbar = snackbar,
                onRefresh = vm::refresh,
                onSettings = vm::openSettings,
                onEnableParental = vm::enableParentalControls,
                onStart = vm::start,
                onExtend = vm::extend,
                onCancelTimer = vm::cancelTimer,
                onAllow = vm::allow,
                onBlock = vm::block,
            )
        }
    }
}

@Composable
private fun NotificationPermissionRequest() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}
