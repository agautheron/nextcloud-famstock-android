package io.github.agautheron.famstock.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            FamStockTheme {
                FamStockRoot()
            }
        }
    }
}

@Composable
fun FamStockRoot(vm: AppViewModel = viewModel()) {
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        vm.messages.collect { m ->
            snackbar.showSnackbar(if (m.arg != null) context.getString(m.text, m.arg) else context.getString(m.text))
        }
    }
    BackHandler(enabled = vm.canGoBack) { vm.back() }
    when (val screen = vm.screen) {
        Screen.AddAccount -> LoginScreen(vm, snackbar)
        Screen.Inventory -> InventoryScreen(vm, snackbar)
        is Screen.Edit -> ItemScreen(vm, screen, snackbar)
    }
}
