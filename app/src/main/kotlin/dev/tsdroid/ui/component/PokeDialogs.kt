package dev.tsdroid.ui.component

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.tsdroid.data.IncomingPoke
import dev.tsdroid.data.PokeRules
import dev.tsdroid.han.R
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Dialog for sending a TeamSpeak poke (`clientpoke`) with an optional message.
 *
 * TeamSpeak 3 enforces a 100-byte UTF-8 ceiling on the poke text; we show the
 * live UTF-8 byte count without interrupting IME composition and allow sending
 * an empty message directly.
 */
@Composable
fun SendPokeDialog(
    targetNickname: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember(targetNickname) { mutableStateOf("") }
    val normalized = PokeRules.normalizeMessage(text)
    val byteCount = PokeRules.utf8ByteLength(normalized)
    val tooLong = byteCount > PokeRules.MAX_MESSAGE_BYTES

    GlassDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.poke_dialog_title, targetNickname),
        body = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { raw ->
                        text = raw.replace("\r\n", " ").replace('\r', ' ').replace('\n', ' ')
                    },
                    label = { Text(stringResource(R.string.poke_message_label)) },
                    placeholder = { Text(stringResource(R.string.poke_message_placeholder)) },
                    maxLines = 3,
                    isError = tooLong,
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.26f),
                        focusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.44f),
                    ),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(
                            if (tooLong) R.string.poke_message_too_long else R.string.poke_message_hint,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (tooLong) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "$byteCount/${PokeRules.MAX_MESSAGE_BYTES}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (tooLong) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm(normalized)
                    onDismiss()
                },
                enabled = !tooLong,
            ) {
                Text(stringResource(R.string.poke_send))
            }
        },
    )
}

/**
 * Modal alert displayed when another member pokes the local user while on ServerScreen.
 */
@Composable
fun IncomingPokeDialog(
    poke: IncomingPoke,
    senderName: String,
    totalPending: Int,
    canPokeBack: Boolean,
    canPrivateMessage: Boolean,
    onDismiss: () -> Unit,
    onDismissAll: () -> Unit,
    onPokeBack: () -> Unit,
    onPrivateMessage: () -> Unit,
) {
    val baseTitle = stringResource(R.string.poke_received_title, senderName)
    val title = if (totalPending > 1) "$baseTitle (1/$totalPending)" else baseTitle
    val timeLabel = remember(poke.timestamp) {
        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(poke.timestamp))
    }

    GlassDialog(
        onDismissRequest = onDismiss,
        title = title,
        body = {
            Column(modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                if (poke.message.isNotBlank()) {
                    Text(
                        text = poke.message,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                } else {
                    Text(
                        text = stringResource(R.string.poke_received_empty_message),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = timeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (totalPending > 1) {
                        TextButton(onClick = onDismissAll) {
                            Text(stringResource(R.string.poke_dismiss_all, totalPending))
                        }
                    }
                }
            }
        },
        dismissButton = {
            if (canPrivateMessage) {
                TextButton(onClick = onPrivateMessage) {
                    Text(stringResource(R.string.tab_private))
                }
            }
            if (canPokeBack) {
                TextButton(onClick = onPokeBack) {
                    Text(stringResource(R.string.poke_back))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.poke_acknowledge))
            }
        },
    )
}

/**
 * Short double-tap vibration + default notification tone for an incoming foreground poke,
 * respecting the system ringer mode (silent mode produces neither sound nor vibration).
 */
@Suppress("DEPRECATION")
internal fun triggerPokeAlert(context: Context) {
    val audioManager = context.getSystemService(AudioManager::class.java)
    val ringerMode = audioManager?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL
    if (ringerMode == AudioManager.RINGER_MODE_SILENT) return

    runCatching {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            context.getSystemService(Vibrator::class.java)
        }
        if (vibrator != null && vibrator.hasVibrator()) {
            val effect = VibrationEffect.createWaveform(longArrayOf(0L, 60L, 70L, 60L), -1)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                vibrator.vibrate(
                    effect,
                    VibrationAttributes.Builder()
                        .setUsage(VibrationAttributes.USAGE_NOTIFICATION)
                        .build(),
                )
            } else {
                vibrator.vibrate(
                    effect,
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
            }
        }
    }

    if (ringerMode == AudioManager.RINGER_MODE_NORMAL &&
        (audioManager?.getStreamVolume(AudioManager.STREAM_NOTIFICATION) ?: 1) > 0
    ) {
        runCatching {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION) ?: return@runCatching
            val ringtone = RingtoneManager.getRingtone(context, uri) ?: return@runCatching
            ringtone.audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            ringtone.play()
        }
    }
}
