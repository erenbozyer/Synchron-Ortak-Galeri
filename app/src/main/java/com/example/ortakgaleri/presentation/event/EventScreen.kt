package com.example.ortakgaleri.presentation.event

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ortakgaleri.domain.state.Active
import com.example.ortakgaleri.domain.state.Ended
import com.example.ortakgaleri.domain.state.EventState
import com.example.ortakgaleri.domain.state.Expired
import com.example.ortakgaleri.domain.state.Scheduled

/**
 * Flow 2 — event room: start a time-bounded event, display the generated
 * six-digit invite code and a live countdown driven by the event state.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: EventViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var eventName by remember { mutableStateOf("") }
    var durationMinutes by remember { mutableStateOf("60") }

    DisposableEffect(Unit) {
        onDispose { viewModel.stopCountdown() }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("Etkinlik Başlat") },
                navigationIcon = {
                    TextButton(onClick = onBack) { Text("← Geri") }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = eventName,
                onValueChange = { eventName = it },
                label = { Text("Etkinlik adı") },
                singleLine = true,
                enabled = !state.isBusy,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = durationMinutes,
                onValueChange = { durationMinutes = it.filter(Char::isDigit) },
                label = { Text("Süre (dakika)") },
                singleLine = true,
                enabled = !state.isBusy,
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = {
                    viewModel.startEvent(
                        name = eventName,
                        durationMinutes = durationMinutes.toLongOrNull() ?: 60L,
                    )
                },
                enabled = !state.isBusy,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Etkinliği Başlat") }

            if (state.isBusy) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    LinearProgressIndicator(modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    Text("Etkinlik oluşturuluyor…", style = MaterialTheme.typography.bodySmall)
                }
            }

            state.message?.let { message ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = message,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { viewModel.clearMessage() }) { Text("Kapat") }
                }
            }

            if (state.eventId == null) {
                Text(
                    text = "Henüz bir etkinlik başlatılmadı. Etkinlik adı ve süre girip " +
                        "\"Etkinliği Başlat\" butonuna dokunun.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (state.eventId != null) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(state.name, style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = stateLabel(state.state),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        state.inviteCode?.let { code ->
                            Text("Katılım kodu", style = MaterialTheme.typography.labelLarge)
                            Text(
                                text = code,
                                style = MaterialTheme.typography.displayMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                "Bu 6 haneli kodla etkinliğe katılabilirsiniz.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = "${countdownLabel(state.state)}: ${formatCountdown(state.remainingMillis)}",
                            style = MaterialTheme.typography.headlineSmall,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
        }
    }
}

private fun stateLabel(state: EventState?): String = when (state) {
    null -> ""
    Scheduled -> "Başlamayı bekliyor"
    Active -> "Etkinlik devam ediyor"
    Ended -> "Etkinlik bitti (salt okunur)"
    Expired -> "Etkinlik süresi doldu"
}

private fun countdownLabel(state: EventState?): String = when (state) {
    Scheduled -> "Başlamaya kalan"
    Active -> "Kalan süre"
    Ended, Expired -> "Süre doldu"
    null -> "Kalan süre"
}

/** Formats a millisecond duration as HH:MM:SS (or MM:SS under one hour). */
internal fun formatCountdown(remainingMillis: Long): String {
    val totalSeconds = (remainingMillis.coerceAtLeast(0L)) / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0) {
        "%02d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%02d:%02d".format(minutes, seconds)
    }
}
