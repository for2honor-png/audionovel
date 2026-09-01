package com.audionovel.app.ui.debug

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.audionovel.app.audio.PlaybackSpeeds
import kotlinx.coroutines.delay
import kotlin.math.abs

/**
 * Temporary M4 player harness — pick a book, play it, work the transport. Not the
 * real Player screen (that is M5); **this whole `ui/debug` package is removed then.**
 */
@Composable
fun DebugPlayerScreen(viewModel: DebugPlayerViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(state.player.isPlaying) {
        if (state.player.isPlaying) {
            while (true) {
                viewModel.tick()
                delay(500)
            }
        }
    }

    Scaffold { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .padding(16.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("M4 debug player", style = MaterialTheme.typography.titleLarge)

            Text("Offline sample (no network)", style = MaterialTheme.typography.titleSmall)
            Button(onClick = viewModel::addToneSample) { Text("Add tone sample book") }

            HorizontalDivider()

            GenerateSection(
                apiKeySet = state.apiKeySet,
                generating = state.generating,
                error = state.generateError,
                onSaveKey = viewModel::saveApiKey,
                onGenerate = viewModel::generateFromText,
            )

            HorizontalDivider()

            Text("Books", style = MaterialTheme.typography.titleSmall)
            if (state.books.isEmpty()) {
                Text("None yet — add a sample or generate from text.")
            } else {
                state.books.forEach { book ->
                    BookCard(book = book, onPlay = { viewModel.playBook(book.id) })
                }
            }

            if (state.player.hasContent) {
                HorizontalDivider()
                TransportSection(
                    player = state.player,
                    onPlayPause = viewModel::playPause,
                    onSeekBack = viewModel::seekBack,
                    onSeekForward = viewModel::seekForward,
                    onSeekTo = viewModel::seekTo,
                    onPrev = viewModel::prevChapter,
                    onNext = viewModel::nextChapter,
                    onSpeed = viewModel::setSpeed,
                    onSleep = viewModel::setSleepTimer,
                )
            }
        }
    }
}

@Composable
private fun GenerateSection(
    apiKeySet: Boolean,
    generating: Boolean,
    error: String?,
    onSaveKey: (String) -> Unit,
    onGenerate: (String) -> Unit,
) {
    var key by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }

    Text("Generate from text (uses the network)", style = MaterialTheme.typography.titleSmall)
    Text(
        if (apiKeySet) "API key: set" else "API key: not set",
        style = MaterialTheme.typography.bodySmall,
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        OutlinedTextField(
            value = key,
            onValueChange = { key = it },
            label = { Text("Gemini API key") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.weight(1f),
        )
        OutlinedButton(onClick = { onSaveKey(key); key = "" }) { Text("Save") }
    }
    OutlinedTextField(
        value = text,
        onValueChange = { text = it },
        label = { Text("Paste text to narrate") },
        minLines = 3,
        modifier = Modifier.fillMaxWidth(),
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Button(onClick = { onGenerate(text) }, enabled = !generating) { Text("Generate") }
        if (generating) CircularProgressIndicator(modifier = Modifier.padding(4.dp))
    }
    if (error != null) {
        Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun BookCard(book: BookRow, onPlay: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(12.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(book.title, style = MaterialTheme.typography.bodyLarge)
                Text(
                    "${book.status} · ${formatMs(book.durationMs)}",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Button(onClick = onPlay, enabled = book.playable) { Text("Play") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TransportSection(
    player: PlayerSnapshot,
    onPlayPause: () -> Unit,
    onSeekBack: () -> Unit,
    onSeekForward: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSpeed: (Float) -> Unit,
    onSleep: (Int) -> Unit,
) {
    Text(player.bookTitle.ifBlank { "—" }, style = MaterialTheme.typography.titleMedium)
    Text(
        "${player.chapterTitle.ifBlank { "—" }}  ·  ch ${player.chapterIndex + 1}/${player.chapterCount}",
        style = MaterialTheme.typography.bodyMedium,
    )

    var scrub by remember { mutableStateOf<Float?>(null) }
    val duration = player.durationMs.coerceAtLeast(1L)
    Slider(
        value = (scrub ?: player.positionMs.toFloat()).coerceIn(0f, duration.toFloat()),
        onValueChange = { scrub = it },
        onValueChangeFinished = {
            scrub?.let { onSeekTo(it.toLong()) }
            scrub = null
        },
        valueRange = 0f..duration.toFloat(),
    )
    Text(
        "${formatMs((scrub ?: player.positionMs.toFloat()).toLong())} / ${formatMs(player.durationMs)}",
        style = MaterialTheme.typography.bodySmall,
    )

    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        OutlinedButton(onClick = onPrev) { Text("|<") }
        OutlinedButton(onClick = onSeekBack) { Text("-15") }
        Button(onClick = onPlayPause) { Text(if (player.isPlaying) "Pause" else "Play") }
        OutlinedButton(onClick = onSeekForward) { Text("+15") }
        OutlinedButton(onClick = onNext) { Text(">|") }
    }

    Text("Speed", style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PlaybackSpeeds.PRESETS.forEach { preset ->
            FilterChip(
                selected = abs(player.speed - preset) < 0.01f,
                onClick = { onSpeed(preset) },
                label = { Text("${preset}x") },
            )
        }
    }

    Text("Sleep timer", style = MaterialTheme.typography.titleSmall)
    var sleep by remember { mutableIntStateOf(0) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(0, 15, 30, 60).forEach { minutes ->
            FilterChip(
                selected = sleep == minutes,
                onClick = { sleep = minutes; onSleep(minutes) },
                label = { Text(if (minutes == 0) "Off" else "${minutes}m") },
            )
        }
    }
}

private fun formatMs(ms: Long): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}
