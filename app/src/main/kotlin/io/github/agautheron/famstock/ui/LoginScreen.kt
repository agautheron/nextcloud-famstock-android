@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.agautheron.famstock.ui

import android.content.Context
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import io.github.agautheron.famstock.R

private fun openInBrowser(context: Context, url: String) {
    runCatching { CustomTabsIntent.Builder().build().launchUrl(context, url.toUri()) }
}

@Composable
fun LoginScreen(vm: AppViewModel, snackbar: SnackbarHostState) {
    val context = LocalContext.current
    var server by rememberSaveable { mutableStateOf("") }
    val state = vm.login

    LaunchedEffect(state) {
        if (state is LoginState.Waiting) openInBrowser(context, state.loginUrl)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.add_account)) },
                navigationIcon = {
                    if (vm.canGoBack) {
                        IconButton(onClick = { vm.back() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
            Text(stringResource(R.string.login_intro), style = MaterialTheme.typography.bodyLarge)
            OutlinedTextField(
                value = server,
                onValueChange = { server = it },
                label = { Text(stringResource(R.string.server_address)) },
                placeholder = { Text("cloud.example.org") },
                singleLine = true,
                enabled = state !is LoginState.Waiting && state !is LoginState.Working,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { vm.startLogin(server) }),
                modifier = Modifier.fillMaxWidth(),
            )
            if (server.trim().startsWith("http://")) {
                Text(stringResource(R.string.login_http_warning), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            when (state) {
                LoginState.Idle, is LoginState.Failed -> {
                    if (state is LoginState.Failed) {
                        Text(stringResource(state.message), color = MaterialTheme.colorScheme.error)
                    }
                    Button(onClick = { vm.startLogin(server) }, enabled = server.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.login_button))
                    }
                }
                LoginState.Working -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(24.dp))
                    Spacer(Modifier.size(12.dp))
                    Text(stringResource(R.string.login_connecting))
                }
                is LoginState.Waiting -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(24.dp))
                        Spacer(Modifier.size(12.dp))
                        Text(stringResource(R.string.login_waiting))
                    }
                    OutlinedButton(onClick = { openInBrowser(context, state.loginUrl) }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.login_open_browser))
                    }
                    TextButton(onClick = { vm.cancelLogin() }) { Text(stringResource(R.string.cancel)) }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.login_requirements), style = MaterialTheme.typography.bodySmall)
        }
    }
}
