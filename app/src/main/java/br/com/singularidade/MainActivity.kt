package br.com.singularidade

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.darkColorScheme

class MainActivity : ComponentActivity() {
    private val vm: AssistantViewModel by viewModels()

    private val microphone =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) vm.updateWake()
        }

    private val phone =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { vm.permissionResult() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                // Uma launcher nunca deve fechar com o gesto de voltar.
                BackHandler { vm.drawerOpen = false }
                LaunchedEffect(vm.permissionRequest) { vm.permissionRequest?.let { phone.launch(it) } }
                HomeScreen(vm, onOrbTap = ::talk)
                AnimatedVisibility(
                    visible = vm.drawerOpen,
                    enter = slideInVertically { it },
                    exit = slideOutVertically { it }
                ) {
                    AppDrawer(vm.apps) { vm.drawerOpen = false }
                }
            }
        }
        if (savedInstanceState == null) {
            if (intent.action == Intent.ACTION_ASSIST) talk()
            else if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                microphone.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        vm.drawerOpen = false
        if (intent.action == Intent.ACTION_ASSIST) talk()
    }

    override fun onResume() {
        super.onResume()
        vm.refreshApps()
        vm.setResumed(true)
    }

    override fun onPause() {
        vm.setResumed(false)
        super.onPause()
    }

    override fun onStop() {
        super.onStop()
        vm.pause()
    }

    private fun talk() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            vm.listen()
        } else {
            microphone.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
}
