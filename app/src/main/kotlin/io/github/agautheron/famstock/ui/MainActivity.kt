package io.github.agautheron.famstock.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import io.github.agautheron.famstock.data.LoanReminders
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.viewmodel.compose.viewModel

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) openLink(intent)
        setContent {
            FamStockTheme {
                FamStockRoot(vm)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openLink(intent)
    }

    /** A reminder notification was tapped: open its item. */
    private fun openLink(intent: Intent?) {
        intent?.getStringExtra(LoanReminders.EXTRA_LINK)?.let { vm.openScanned(it) }
    }
}

@Composable
fun FamStockRoot(vm: AppViewModel = viewModel()) {
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    LaunchedEffect(Unit) {
        vm.messages.collect { m ->
            snackbar.showSnackbar(if (m.arg != null) resources.getString(m.text, m.arg) else resources.getString(m.text))
        }
    }
    val context = LocalContext.current
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.refresh()
    }
    LaunchedEffect(Unit) {
        vm.askNotifications.collect {
            val prefs = context.getSharedPreferences("reminders", Context.MODE_PRIVATE)
            if (Build.VERSION.SDK_INT >= 33 && !prefs.getBoolean("permission-asked", false) &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                prefs.edit().putBoolean("permission-asked", true).apply()
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
    BackHandler(enabled = vm.canGoBack) { vm.back() }
    when (val screen = vm.screen) {
        Screen.AddAccount -> LoginScreen(vm, snackbar)
        Screen.Inventory -> InventoryScreen(vm, snackbar)
        is Screen.Edit -> ItemScreen(vm, screen, snackbar)
    }
}
