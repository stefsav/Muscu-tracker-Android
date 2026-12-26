package com.stefsav.muscutracker.chat

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val RECENT_PR_WINDOW_MS = 7L * 24L * 60L * 60L * 1000L

data class AthleteRecordItem(
    val id: String,
    val label: String,
    val value: String,
    val dateLabel: String = "",
    val isRecent: Boolean = false
)

data class LiveAthleteUiState(
    val senderId: String,
    val displayName: String,
    val isOnline: Boolean,
    val isInWorkout: Boolean,
    val workoutTitle: String = "",
    val currentExercise: String = "",
    val feedbackNote: String = "",
    val updatedLabel: String = "",
    val avatarBitmap: Bitmap? = null,
    val accentColor: Color = Color(0xFF2563EB),
    val records: List<AthleteRecordItem> = emptyList(),
    val recentNotes: List<String> = emptyList()
)

private fun decodeBase64Avatar(raw: String?): Bitmap? {
    if (raw.isNullOrBlank()) return null
    return try {
        val clean = raw.substringAfter("base64,", raw)
        val bytes = Base64.decode(clean, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    } catch (_: Exception) {
        null
    }
}

private fun formatTimestampShort(tsMs: Long): String {
    if (tsMs <= 0L) return ""
    return SimpleDateFormat("dd/MM HH:mm", Locale.FRANCE).format(Date(tsMs))
}

private fun formatDateOnly(tsMs: Long): String {
    if (tsMs <= 0L) return ""
    return SimpleDateFormat("dd/MM/yyyy", Locale.FRANCE).format(Date(tsMs))
}

@Composable
fun LiveAthleteRoute(
    targetSenderId: String,
    mySenderId: String,
    accentColor: Color,
    onOpenPrivateChat: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    directoryRepository: ChatDirectoryRepository = remember { ChatDirectoryRepository() },
    liveRepository: LiveAthleteRepository = remember { LiveAthleteRepository() }
) {
    val context: Context = LocalContext.current

    val allMembers by remember(directoryRepository) {
        directoryRepository.observeMembers(excludeSenderId = "")
    }.collectAsState(initial = emptyList())

    val member = remember(allMembers, targetSenderId) {
        allMembers.firstOrNull { it.senderId == targetSenderId }
    }

    val avatarBitmap by produceState<Bitmap?>(
        initialValue = null,
        key1 = targetSenderId,
        key2 = member?.avatarBase64
    ) {
        allMembers.cacheAvatars(context)
        value = decodeBase64Avatar(member?.avatarBase64)
            ?: context.getSharedPreferences("muscu_tracker_chat_prefs", Context.MODE_PRIVATE)
                .getString("avatar_b64_$targetSenderId", null)
                .let(::decodeBase64Avatar)
    }

    val session by remember(liveRepository, targetSenderId) {
        liveRepository.observeLiveSession(targetSenderId)
    }.collectAsState(initial = LiveSessionSnapshot(senderId = targetSenderId))

    val rawRecords by remember(liveRepository, targetSenderId) {
        liveRepository.observeRecords(targetSenderId)
    }.collectAsState(initial = emptyList())

    val nowMs = System.currentTimeMillis()
    val isOnline = targetSenderId == mySenderId ||
        (member?.let { (nowMs - it.updatedAtMs) <= 5 * 60 * 1000L } ?: false)

    val uiRecords = remember(rawRecords, nowMs) {
        rawRecords.map { rec ->
            val formattedValue = if (rec.unit.isNotBlank()) "${rec.value} ${rec.unit}" else rec.value
            AthleteRecordItem(
                id = rec.id,
                label = rec.label,
                value = formattedValue,
                dateLabel = formatDateOnly(rec.achievedAtMs),
                isRecent = rec.achievedAtMs > 0L && (nowMs - rec.achievedAtMs) <= RECENT_PR_WINDOW_MS
            )
        }
    }

    val state = LiveAthleteUiState(
        senderId = targetSenderId,
        displayName = member?.displayName?.ifBlank { null } ?: if (targetSenderId == mySenderId) "Moi" else "Athlète",
        isOnline = isOnline,
        isInWorkout = session.active,
        workoutTitle = session.workoutTitle,
        currentExercise = session.currentExercise,
        feedbackNote = session.feedbackNote,
        updatedLabel = formatTimestampShort(session.updatedAtMs),
        avatarBitmap = avatarBitmap,
        accentColor = accentColor,
        records = uiRecords,
        recentNotes = session.recentNotes
    )

    LiveAthleteScreen(
        state = state,
        onOpenPrivateChat = onOpenPrivateChat,
        onBack = onBack,
        modifier = modifier
    )
}

@Composable
fun LiveAthleteScreen(
    state: LiveAthleteUiState,
    onOpenPrivateChat: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = state.accentColor.copy(alpha = 0.14f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val bmp = state.avatarBitmap
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = state.displayName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(state.accentColor),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = state.displayName.take(1).uppercase(),
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = state.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        val statusText = when {
                            state.isInWorkout -> "En séance"
                            state.isOnline -> "En ligne"
                            else -> "Hors ligne"
                        }
                        Text(
                            text = if (state.updatedLabel.isNotBlank()) "$statusText • ${state.updatedLabel}" else statusText,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }

        item {
            Card(shape = RoundedCornerShape(16.dp)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Retour de séance",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    if (state.workoutTitle.isNotBlank()) {
                        Text(text = "Séance : ${state.workoutTitle}")
                    }
                    if (state.currentExercise.isNotBlank()) {
                        Text(text = "En cours : ${state.currentExercise}")
                    }
                    Text(
                        text = state.feedbackNote.ifBlank { "Aucun retour publié pour l'instant." },
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }

        item {
            Text(
                text = "Records (PR)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
        }

        if (state.records.isEmpty()) {
            item {
                Text(
                    text = "Aucun record enregistré.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        } else {
            items(state.records, key = { it.id }) { record ->
                Card(shape = RoundedCornerShape(12.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = record.label, fontWeight = FontWeight.SemiBold)
                            if (record.dateLabel.isNotBlank()) {
                                Text(text = record.dateLabel, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        Text(
                            text = if (record.isRecent) "PR • ${record.value}" else record.value,
                            fontWeight = FontWeight.Bold,
                            color = state.accentColor
                        )
                    }
                }
            }
        }

        if (state.recentNotes.isNotEmpty()) {
            item {
                Text(
                    text = "Derniers retours",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            items(state.recentNotes) { note ->
                Card(shape = RoundedCornerShape(12.dp)) {
                    Text(
                        text = note,
                        modifier = Modifier.padding(12.dp),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { onOpenPrivateChat(state.senderId) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Message privé")
                }
                OutlinedButton(
                    onClick = onBack,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Retour")
                }
            }
        }
    }
}
