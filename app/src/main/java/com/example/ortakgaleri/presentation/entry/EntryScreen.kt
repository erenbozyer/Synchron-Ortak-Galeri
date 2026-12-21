package com.example.ortakgaleri.presentation.entry

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/**
 * Flow 4 — entry: choose admin or guest, sign in, then continue to the gallery.
 *
 * Admin needs a name plus the demo password (`1234`); guest needs a name plus a
 * six-digit folder code. "Hızlı Yönetici Demo" signs in with one tap.
 */
@Composable
fun EntryScreen(
    onSignedIn: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: EntryViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(state.signedIn) {
        if (state.signedIn) onSignedIn()
    }

    Scaffold(modifier = modifier.fillMaxSize()) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Spacer(Modifier.height(24.dp))
            Text("Synchron Ortak Galeri", style = MaterialTheme.typography.headlineMedium)
            Text(
                text = "Etkinlik fotoğraflarını tek yerde toplayın",
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )

            state.error?.let { error ->
                Text(
                    text = error,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            when (state.mode) {
                EntryMode.CHOICE -> ChoiceContent(
                    onAdmin = { viewModel.selectMode(EntryMode.ADMIN) },
                    onGuest = { viewModel.selectMode(EntryMode.GUEST) },
                    onQuickAdminDemo = { viewModel.quickAdminDemo() },
                )

                EntryMode.ADMIN -> AdminContent(
                    state = state,
                    onNameChange = { viewModel.onAdminNameChange(it) },
                    onPasswordChange = { viewModel.onAdminPasswordChange(it) },
                    onSubmit = { viewModel.signInAsAdmin() },
                    onBack = { viewModel.backToChoice() },
                )

                EntryMode.GUEST -> GuestContent(
                    state = state,
                    onNameChange = { viewModel.onGuestNameChange(it) },
                    onCodeChange = { viewModel.onGuestCodeChange(it) },
                    onSubmit = { viewModel.joinAsGuest() },
                    onBack = { viewModel.backToChoice() },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChoiceContent(
    onAdmin: () -> Unit,
    onGuest: () -> Unit,
    onQuickAdminDemo: () -> Unit,
) {
    Card(onClick = onAdmin, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Yönetici", style = MaterialTheme.typography.titleMedium)
            Text(
                "Klasör oluştur, sil ve klasör kodlarını paylaş.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
    Card(onClick = onGuest, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Misafir", style = MaterialTheme.typography.titleMedium)
            Text(
                "6 haneli klasör koduyla katıl ve fotoğraf yükle.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
    Spacer(Modifier.height(8.dp))
    Button(onClick = onQuickAdminDemo, modifier = Modifier.fillMaxWidth()) {
        Text("Hızlı Yönetici Demo")
    }
}

@Composable
private fun AdminContent(
    state: EntryUiState,
    onNameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onBack: () -> Unit,
) {
    Text("Yönetici Girişi", style = MaterialTheme.typography.titleLarge)
    OutlinedTextField(
        value = state.adminName,
        onValueChange = onNameChange,
        label = { Text("Ad") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = state.adminPassword,
        onValueChange = onPasswordChange,
        label = { Text("Şifre") },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = Modifier.fillMaxWidth(),
    )
    Button(onClick = onSubmit, modifier = Modifier.fillMaxWidth()) {
        Text("Giriş Yap")
    }
    Text(
        "Demo şifresi: ${EntryViewModel.DEMO_PASSWORD}",
        style = MaterialTheme.typography.labelSmall,
    )
    TextButton(onClick = onBack) { Text("← Geri") }
}

@Composable
private fun GuestContent(
    state: EntryUiState,
    onNameChange: (String) -> Unit,
    onCodeChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onBack: () -> Unit,
) {
    Text("Misafir Girişi", style = MaterialTheme.typography.titleLarge)
    OutlinedTextField(
        value = state.guestName,
        onValueChange = onNameChange,
        label = { Text("Ad") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = state.guestCode,
        onValueChange = onCodeChange,
        label = { Text("6 haneli klasör kodu") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth(),
    )
    Button(onClick = onSubmit, modifier = Modifier.fillMaxWidth()) {
        Text("Katıl")
    }
    Text(
        "Klasör kodu yöneticinin paylaştığı 6 haneli koddur.",
        style = MaterialTheme.typography.labelSmall,
        textAlign = TextAlign.Center,
    )
    TextButton(onClick = onBack) { Text("← Geri") }
}
