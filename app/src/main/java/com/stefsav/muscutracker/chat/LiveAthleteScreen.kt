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
    val fmt = SimpleDateFormat("dd/MM HH:mm", Locale.FRANCE)
    return fmt.format(Date(tsMs))
}

private fun formatDateOnly(tsMs: Long): String {
    if (tsMs <= 0L) return ""
    val fmt = SimpleDateFormat("dd/MM/yyyy", Locale.FRANCE)
    return fmt.format(Date(tsMs))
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

    val members by remember(directoryRepository, mySenderId) {
        directoryRepository.observeMembers(excludeSenderId = mySenderId)
    }.collectAsState(initial = emptyList())

    val member = remember(members, targetSenderId) {
        members.firstOrNull { it.senderId == targetSenderId }
    }

    val avatarBitmap by produceState<Bitmap?>(
        initialValue = null,
        key1 = targetSenderId,
        key2 = member?.avatarBase64
    ) {
        members.cacheAvatars(context)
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
    val isOnline = member?.let { (nowMs - it.updatedAtMs) <= 5 * 60 * 1000L } ?: false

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
        displayName = member?.displayName ?: "Athlète",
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
