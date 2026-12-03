package com.example.stopper.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.stopper.data.UnlockMethod
import com.example.stopper.ui.theme.StopperColors
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.random.Random

@Composable
fun UnlockChallengeDialog(
    method: UnlockMethod,
    waitSeconds: Int,
    lockUntilEpochMs: Long,
    verifyPin: (String) -> Boolean,
    onUnlocked: () -> Unit,
    onDismiss: () -> Unit
) {
    val now = System.currentTimeMillis()
    if (now < lockUntilEpochMs) {
        val formatter = remember {
            DateTimeFormatter.ofPattern("dd.MM.yyyy · HH:mm 'Uhr'")
        }
        val untilFormatted = remember(lockUntilEpochMs) {
            Instant.ofEpochMilli(lockUntilEpochMs)
                .atZone(ZoneId.systemDefault())
                .format(formatter)
        }
        AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = StopperColors.Surface,
            icon = { Icon(Icons.Rounded.Lock, contentDescription = null, tint = StopperColors.Crimson) },
            title = { Text("Hard-Lock aktiv", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Der Strikte Modus ist bis zum $untilFormatted fest verriegelt. " +
                        "Vorher ist keine Notfall-Entsperrung möglich.",
                    color = StopperColors.TextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = onDismiss) { Text("Verstanden") }
            }
        )
        return
    }

    // Bei App-Wechsel Dialog abbrechen (verhindert passives Hintergrund-Warten)
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                onDismiss()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    when (method) {
        UnlockMethod.WAIT_TIMER -> WaitTimerDialog(waitSeconds, onUnlocked, onDismiss)
        UnlockMethod.TYPE_CHALLENGE -> TypeCodeChallengeDialog(onUnlocked, onDismiss)
        UnlockMethod.MATH_CHALLENGE -> MathChallengeDialog(onUnlocked, onDismiss)
        UnlockMethod.PIN -> PinUnlockDialog(verifyPin, onUnlocked, onDismiss)
    }
}

@Composable
private fun WaitTimerDialog(
    totalSeconds: Int,
    onUnlocked: () -> Unit,
    onDismiss: () -> Unit
) {
    var remaining by remember { mutableIntStateOf(totalSeconds) }

    LaunchedEffect(totalSeconds) {
        while (remaining > 0) {
            delay(1000L)
            remaining -= 1
        }
        onUnlocked()
    }

    val progress = ((totalSeconds - remaining).toFloat() / totalSeconds.coerceAtLeast(1).toFloat())
        .coerceIn(0f, 1f)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StopperColors.Surface,
        icon = { Icon(Icons.Rounded.LockOpen, contentDescription = null, tint = StopperColors.Amber) },
        title = { Text("Notfall-Wartezeit", fontWeight = FontWeight.Bold) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Lass die App offen, bis der Timer abläuft. Ein Wechsel in eine andere App bricht den Vorgang ab.",
                    style = MaterialTheme.typography.bodySmall,
                    color = StopperColors.TextSecondary,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(20.dp))
                Text(
                    text = "${remaining}s",
                    fontSize = 36.sp,
                    fontWeight = FontWeight.Bold,
                    color = StopperColors.TextPrimary
                )
                Spacer(modifier = Modifier.height(12.dp))
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                    color = StopperColors.Amber,
                    trackColor = StopperColors.SurfaceElevated
                )
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Abbrechen") }
        }
    )
}

@Composable
private fun TypeCodeChallengeDialog(
    onUnlocked: () -> Unit,
    onDismiss: () -> Unit
) {
    val targetCode = remember {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789abcdefghjkmnpqrstuvwxyz"
        buildString(40) {
            repeat(40) { append(alphabet[Random.nextInt(alphabet.length)]) }
        }
    }
    val formattedTarget = remember(targetCode) {
        targetCode.chunked(5).joinToString(" ")
    }

    var typed by remember { mutableStateOf("") }
    var pasteWarning by remember { mutableStateOf(false) }

    val matchingPrefixLen = remember(typed, targetCode) {
        var count = 0
        while (count < typed.length && count < targetCode.length && typed[count] == targetCode[count]) {
            count++
        }
        count
    }
    val hasError = typed.length > matchingPrefixLen

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StopperColors.Surface,
        title = { Text("40-Zeichen-Challenge", fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Text(
                    text = "Tippe diesen Code exakt ab (Groß-/Kleinschreibung beachten, Leerzeichen weglassen):",
                    style = MaterialTheme.typography.bodySmall,
                    color = StopperColors.TextSecondary
                )
                Spacer(modifier = Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(StopperColors.SurfaceElevated)
                        .padding(12.dp)
                ) {
                    Text(
                        text = formattedTarget,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 14.sp,
                        lineHeight = 22.sp,
                        color = StopperColors.Amber,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = typed,
                    onValueChange = { incoming ->
                        val cleaned = incoming.replace(" ", "").replace("\n", "")
                        if (cleaned.length - typed.length > 2) {
                            pasteWarning = true
                        } else {
                            pasteWarning = false
                            typed = cleaned.take(40)
                            if (typed == targetCode) {
                                onUnlocked()
                            }
                        }
                    },
                    label = { Text("Eingabe (${matchingPrefixLen}/40 korrekt)") },
                    isError = hasError || pasteWarning,
                    supportingText = {
                        when {
                            pasteWarning -> Text("Einfügen (Copy/Paste) ist deaktiviert.", color = StopperColors.Crimson)
                            hasError -> Text("Tippfehler ab Zeichen ${matchingPrefixLen + 1}", color = StopperColors.Crimson)
                            else -> Text("Noch ${40 - matchingPrefixLen} Zeichen")
                        }
                    },
                    singleLine = false,
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Abbrechen") }
        }
    )
}

private data class MathProblem(val prompt: String, val answer: Int)

private fun generateMathProblem(): MathProblem {
    val a = Random.nextInt(14, 69)
    val b = Random.nextInt(4, 12)
    val c = Random.nextInt(11, 59)
    return if (Random.nextBoolean()) {
        MathProblem("$a × $b + $c =", a * b + c)
    } else {
        MathProblem("$a × $b − $c =", a * b - c)
    }
}

@Composable
private fun MathChallengeDialog(
    onUnlocked: () -> Unit,
    onDismiss: () -> Unit
) {
    var solvedCount by remember { mutableIntStateOf(0) }
    var problem by remember { mutableStateOf(generateMathProblem()) }
    var input by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StopperColors.Surface,
        title = { Text("Kopfrechnen (${solvedCount + 1}/5)", fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Text(
                    text = "Löse 5 Aufgaben hintereinander fehlerfrei. Eine falsche Antwort startet bei 1/5 neu.",
                    style = MaterialTheme.typography.bodySmall,
                    color = StopperColors.TextSecondary
                )
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = problem.prompt,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = StopperColors.TextPrimary,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it.filter { ch -> ch.isDigit() || ch == '-' } },
                    label = { Text("Ergebnis") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    isError = errorMsg != null,
                    supportingText = errorMsg?.let { { Text(it, color = StopperColors.Crimson) } },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val value = input.trim().toIntOrNull()
                    if (value == problem.answer) {
                        errorMsg = null
                        input = ""
                        if (solvedCount + 1 >= 5) {
                            onUnlocked()
                        } else {
                            solvedCount += 1
                            problem = generateMathProblem()
                        }
                    } else {
                        solvedCount = 0
                        input = ""
                        problem = generateMathProblem()
                        errorMsg = "Falsch! Zähler wurde auf 1/5 zurückgesetzt."
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = StopperColors.Crimson)
            ) {
                Text("Prüfen")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Abbrechen") }
        }
    )
}

@Composable
private fun PinUnlockDialog(
    verifyPin: (String) -> Boolean,
    onUnlocked: () -> Unit,
    onDismiss: () -> Unit
) {
    var pin by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StopperColors.Surface,
        title = { Text("PIN-Entsperrung", fontWeight = FontWeight.Bold) },
        text = {
            Column {
                OutlinedTextField(
                    value = pin,
                    onValueChange = {
                        wrong = false
                        pin = it.filter { ch -> ch.isDigit() }.take(8)
                    },
                    label = { Text("PIN eingeben") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    isError = wrong,
                    supportingText = if (wrong) {
                        { Text("Falsche PIN.", color = StopperColors.Crimson) }
                    } else null,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (verifyPin(pin)) onUnlocked() else {
                        wrong = true
                        pin = ""
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = StopperColors.Crimson)
            ) {
                Text("Entsperren")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Abbrechen") }
        }
    )
}

@Composable
fun OverlayPreviewDialog(
    quote: String,
    cooldownSeconds: Int,
    streakDays: Long,
    blocksToday: Int,
    replacementAppName: String?,
    onDismiss: () -> Unit
) {
    var secLeft by remember { mutableIntStateOf(cooldownSeconds.coerceAtMost(5)) }

    LaunchedEffect(Unit) {
        while (secLeft > 0) {
            delay(1000L)
            secLeft -= 1
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(StopperColors.Background)
                .padding(28.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = "CLEAN-STREAK: $streakDays TAGE · HEUTE ABGEWEHRT: $blocksToday",
                    fontSize = 11.sp,
                    color = StopperColors.TextSecondary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(StopperColors.SurfaceElevated)
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                )
                Spacer(modifier = Modifier.height(24.dp))
                Text(
                    text = "VORSCHAU: STOPP",
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    color = StopperColors.Crimson
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Blockierte Website: example.com",
                    fontSize = 15.sp,
                    color = StopperColors.TextSecondary
                )
                Spacer(modifier = Modifier.height(24.dp))
                Box(
                    modifier = Modifier
                        .size(140.dp)
                        .clip(CircleShape)
                        .background(StopperColors.CrimsonSoft),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (secLeft % 2 == 0) "Einatmen" else "Ausatmen",
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
                Spacer(modifier = Modifier.height(24.dp))
                Text(
                    text = "„$quote“",
                    fontSize = 17.sp,
                    fontStyle = FontStyle.Italic,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(28.dp))
                val label = if (replacementAppName != null) "Weiter zu $replacementAppName" else "Zurück in Sicherheit"
                Button(
                    onClick = onDismiss,
                    enabled = secLeft <= 0,
                    colors = ButtonDefaults.buttonColors(containerColor = StopperColors.Crimson)
                ) {
                    Text(if (secLeft > 0) "Durchatmen ($secLeft s)..." else label)
                }
                Spacer(modifier = Modifier.height(10.dp))
                TextButton(onClick = onDismiss) {
                    Text("Vorschau schließen", color = StopperColors.TextSecondary)
                }
            }
        }
    }
}
