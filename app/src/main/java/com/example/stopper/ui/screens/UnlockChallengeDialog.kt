package com.example.stopper.ui.screens

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.example.stopper.StopperUiState
import com.example.stopper.data.UnlockMethod
import com.example.stopper.ui.theme.StopperColors
import kotlinx.coroutines.delay
import java.util.concurrent.TimeUnit
import kotlin.random.Random

@Composable
fun UnlockChallengeDialog(
    method: UnlockMethod,
    waitSeconds: Int,
    lockUntilEpochMs: Long,
    verifyPin: (String) -> Boolean,
    pinBlockedSeconds: () -> Long,
    onOpenRescue: () -> Unit,
    onUnlocked: () -> Unit,
    onDismiss: () -> Unit
) {
    if (System.currentTimeMillis() < lockUntilEpochMs) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Hard-Lock aktiv") },
            text = {
                Text("Bis ${formatDateTime(lockUntilEpochMs)} ist keine normale Entsperrung möglich. Bei Problemen hilft der Notfall-Stopp.")
            },
            confirmButton = { TextButton(onClick = onDismiss) { Text("Verstanden") } },
            dismissButton = { TextButton(onClick = onOpenRescue) { Text("Notfall-Stopp") } }
        )
        return
    }

    // Wechsel in eine andere App bricht ab. Das Display bleibt solange an, damit nicht schon die
    // Bildschirmsperre die Entsperrung unmöglich macht.
    val dismiss by rememberUpdatedState(onDismiss)
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { dismiss() }
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    when (method) {
        UnlockMethod.WAIT_TIMER -> WaitTimerDialog(waitSeconds, onUnlocked, onDismiss)
        UnlockMethod.TYPE_CHALLENGE -> TypeCodeDialog(onUnlocked, onDismiss)
        UnlockMethod.MATH_CHALLENGE -> MathDialog(onUnlocked, onDismiss)
        UnlockMethod.PIN -> PinDialog(verifyPin, pinBlockedSeconds, onOpenRescue, onUnlocked, onDismiss)
    }
}

@Composable
private fun ChallengeDialog(
    title: String,
    onDismiss: () -> Unit,
    confirmButton: @Composable () -> Unit = {},
    content: @Composable () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        // Ein versehentlicher Tipp daneben soll den Fortschritt nicht löschen.
        properties = DialogProperties(dismissOnClickOutside = false),
        title = { Text(title) },
        text = { Column(modifier = Modifier.verticalScroll(rememberScrollState())) { content() } },
        confirmButton = confirmButton,
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } }
    )
}

@Composable
private fun WaitTimerDialog(totalSeconds: Int, onUnlocked: () -> Unit, onDismiss: () -> Unit) {
    val totalMs = totalSeconds * 1000L
    var remainingMs by remember { mutableLongStateOf(totalMs) }
    val unlocked by rememberUpdatedState(onUnlocked)

    LaunchedEffect(totalMs) {
        val end = SystemClock.elapsedRealtime() + totalMs
        while (true) {
            remainingMs = end - SystemClock.elapsedRealtime()
            if (remainingMs <= 0) break
            delay(250L)
        }
        unlocked()
    }

    val seconds = (remainingMs.coerceAtLeast(0L) + 999L) / 1000L
    ChallengeDialog("Kurz warten", onDismiss) {
        Text("Lass die App offen, bis die Zeit abgelaufen ist. Beim Wechsel in eine andere App beginnt sie von vorn.")
        Text(
            "%d:%02d".format(seconds / 60, seconds % 60),
            style = MaterialTheme.typography.displaySmall,
            color = StopperColors.TextPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp)
        )
        LinearProgressIndicator(
            progress = { 1f - remainingMs.toFloat() / totalMs },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

private const val CODE_LENGTH = 40

@Composable
private fun TypeCodeDialog(onUnlocked: () -> Unit, onDismiss: () -> Unit) {
    val target = remember {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789abcdefghjkmnpqrstuvwxyz"
        buildString { repeat(CODE_LENGTH) { append(alphabet.random()) } }
    }
    var typed by remember { mutableStateOf("") }
    var pasted by remember { mutableStateOf(false) }
    val correct = typed.commonPrefixWith(target).length
    val hasError = typed.length > correct

    ChallengeDialog("Code abtippen", onDismiss) {
        Text("Groß- und Kleinschreibung zählt, Leerzeichen kannst du weglassen.")
        Text(
            target.chunked(5).joinToString(" "),
            fontFamily = FontFamily.Monospace,
            lineHeight = 24.sp,
            color = StopperColors.Amber,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp)
                .clip(MaterialTheme.shapes.small)
                .background(StopperColors.SurfaceElevated)
                .padding(12.dp)
        )
        OutlinedTextField(
            value = typed,
            onValueChange = { input ->
                val cleaned = input.filterNot { it.isWhitespace() }.take(CODE_LENGTH)
                pasted = cleaned.length - typed.length > 2
                if (!pasted) {
                    typed = cleaned
                    if (typed == target) onUnlocked()
                }
            },
            isError = hasError || pasted,
            supportingText = {
                Text(
                    when {
                        pasted -> "Einfügen ist nicht möglich."
                        hasError -> "Tippfehler ab Zeichen ${correct + 1}"
                        else -> "$correct von $CODE_LENGTH richtig"
                    }
                )
            },
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Ascii
            ),
            maxLines = 3,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

private class MathProblem {
    private val a = Random.nextInt(14, 69)
    private val b = Random.nextInt(4, 12)
    private val c = Random.nextInt(11, 59)
    private val plus = Random.nextBoolean()
    val prompt = "$a × $b ${if (plus) "+" else "−"} $c"
    val answer = if (plus) a * b + c else a * b - c
}

private const val MATH_ROUNDS = 5

@Composable
private fun MathDialog(onUnlocked: () -> Unit, onDismiss: () -> Unit) {
    var solved by remember { mutableIntStateOf(0) }
    var problem by remember { mutableStateOf(MathProblem()) }
    var input by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }

    ChallengeDialog(
        title = "Aufgabe ${solved + 1} von $MATH_ROUNDS",
        onDismiss = onDismiss,
        confirmButton = {
            Button(
                onClick = {
                    failed = input.toIntOrNull() != problem.answer
                    solved = if (failed) 0 else solved + 1
                    input = ""
                    if (solved == MATH_ROUNDS) {
                        solved = MATH_ROUNDS - 1
                        onUnlocked()
                    } else {
                        problem = MathProblem()
                    }
                },
                enabled = input.isNotEmpty()
            ) { Text("Prüfen") }
        }
    ) {
        Text("Löse fünf Aufgaben hintereinander. Nach einem Fehler geht es von vorn los.")
        Text(
            problem.prompt,
            style = MaterialTheme.typography.headlineMedium,
            color = StopperColors.TextPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp)
        )
        OutlinedTextField(
            value = input,
            onValueChange = { text ->
                failed = false
                input = text.filter { it in '0'..'9' || it == '-' }.take(6)
            },
            label = { Text("Ergebnis") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            isError = failed,
            supportingText = if (failed) ({ Text("Leider falsch, es geht von vorn los.") }) else null,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun PinDialog(
    verifyPin: (String) -> Boolean,
    blockedSeconds: () -> Long,
    onOpenRescue: () -> Unit,
    onUnlocked: () -> Unit,
    onDismiss: () -> Unit
) {
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    ChallengeDialog(
        title = "PIN eingeben",
        onDismiss = onDismiss,
        confirmButton = {
            Button(
                onClick = {
                    if (verifyPin(pin)) {
                        onUnlocked()
                    } else {
                        val blocked = blockedSeconds()
                        error = if (blocked > 0) "Zu viele Versuche. Warte $blocked Sekunden." else "Falsche PIN."
                        pin = ""
                    }
                },
                enabled = pin.length >= 4
            ) { Text("Entsperren") }
        }
    ) {
        PinField(pin, "PIN", error) {
            pin = it
            error = null
        }
        TextButton(onClick = onOpenRescue) { Text("PIN vergessen? Notfall-Stopp öffnen") }
    }
}

@Composable
fun OverlayPreviewDialog(quote: String, state: StopperUiState, replacementName: String?, onDismiss: () -> Unit) {
    var secondsLeft by remember { mutableIntStateOf(state.overlayCooldownSeconds.coerceAtMost(5)) }
    LaunchedEffect(Unit) {
        while (secondsLeft > 0) {
            delay(1_000L)
            secondsLeft -= 1
        }
    }
    val days = TimeUnit.MILLISECONDS.toDays((System.currentTimeMillis() - state.streakStartEpochMs).coerceAtLeast(0L))

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(StopperColors.Background)
                .systemBarsPadding()
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "Streak: ${if (days == 1L) "1 Tag" else "$days Tage"}  ·  Heute abgewehrt: ${state.blocksToday}",
                    style = MaterialTheme.typography.bodySmall,
                    color = StopperColors.TextSecondary
                )
                Spacer(modifier = Modifier.height(24.dp))
                Text("Website blockiert", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = StopperColors.TextPrimary)
                Text("Vorschau: example.com", color = StopperColors.TextSecondary)
                Spacer(modifier = Modifier.height(24.dp))
                Box(
                    modifier = Modifier.size(170.dp).clip(CircleShape).background(StopperColors.GreenSoft),
                    contentAlignment = Alignment.Center
                ) { Text("Einatmen", fontWeight = FontWeight.Bold, color = StopperColors.TextPrimary) }
                Spacer(modifier = Modifier.height(24.dp))
                Text("„$quote“", style = MaterialTheme.typography.titleMedium, fontStyle = FontStyle.Italic, color = StopperColors.TextPrimary, textAlign = TextAlign.Center)
            }
            Button(
                onClick = onDismiss,
                enabled = secondsLeft <= 0,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
            ) {
                Text(
                    when {
                        secondsLeft > 0 -> "Durchatmen … $secondsLeft s"
                        replacementName != null -> "Weiter zu $replacementName"
                        else -> "Zurück in Sicherheit"
                    }
                )
            }
            TextButton(onClick = onDismiss) { Text("Vorschau schließen") }
        }
    }
}
