package com.stefsav.muscutracker.chat

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

private const val FIT_SUBFOLDER = "MuscuTracker"

private fun sanitizeFitFileName(rawName: String?, fallbackId: String): String {
    val cleaned = rawName
        ?.trim()
        ?.replace(Regex("""[^A-Za-z0-9._-]"""), "_")
        ?.take(80)
        .orEmpty()
    val base = cleaned.ifBlank { "muscu_$fallbackId.fit" }
    return if (base.endsWith(".fit", ignoreCase = true)) base else "$base.fit"
}

private suspend fun saveFitAttachmentToDownloads(
    context: Context,
    fileName: String,
    base64Data: String
): Result<String> = withContext(Dispatchers.IO) {
    runCatching {
        val bytes = Base64.decode(base64Data, Base64.DEFAULT)
        if (bytes.isEmpty()) error("Fichier .FIT vide")

        val safeName = sanitizeFitFileName(fileName, UUID.randomUUID().toString().take(8))

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val relativePath = "${Environment.DIRECTORY_DOWNLOADS}/$FIT_SUBFOLDER"
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
                put(MediaStore.Downloads.RELATIVE_PATH, relativePath)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("Création impossible dans Téléchargements")
            resolver.openOutputStream(uri)?.use { it.write(bytes) }
                ?: error("Écriture impossible")
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            "$relativePath/$safeName"
        } else {
            @Suppress("DEPRECATION")
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                FIT_SUBFOLDER
            )
            if (!dir.exists()) dir.mkdirs()
            val outFile = File(dir, safeName)
            outFile.writeBytes(bytes)
            outFile.absolutePath
        }
    }
}

private suspend fun shareFitAttachment(
    context: Context,
    fileName: String,
    base64Data: String
): Result<Unit> = withContext(Dispatchers.IO) {
    runCatching {
        val bytes = Base64.decode(base64Data, Base64.DEFAULT)
        if (bytes.isEmpty()) error("Fichier .FIT vide")

        val safeName = sanitizeFitFileName(fileName, UUID.randomUUID().toString().take(8))
        val dir = File(context.cacheDir, "shared_fit").apply { mkdirs() }
        val outFile = File(dir, safeName)
        outFile.writeBytes(bytes)

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            outFile
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/octet-stream"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        withContext(Dispatchers.Main) {
            context.startActivity(Intent.createChooser(intent, "Importer $safeName"))
        }
    }
}

private fun formatPrivateChatTime(timestampMs: Long): String {
    if (timestampMs <= 0L) return ""
    return Instant.ofEpochMilli(timestampMs)
        .atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("HH:mm", Locale.FRANCE))
}

@Composable
private fun PrivateAuthorAvatar(
    author: String,
    avatarBase64: String?,
    inkBlackColor: Color,
    accentSurfaceColor: Color,
    modifier: Modifier = Modifier
) {
    val bitmap = remember(avatarBase64) {
        if (avatarBase64.isNullOrBlank()) null
        else runCatching {
            val bytes = Base64.decode(avatarBase64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull()
    }
    val initial = remember(author) {
        author.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    }

    Surface(
        modifier = modifier.size(30.dp),
        shape = CircleShape,
        color = accentSurfaceColor,
        border = BorderStroke(1.5.dp, inkBlackColor)
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = "Avatar de $author",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(accentSurfaceColor),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = initial,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Black,
                    color = inkBlackColor
                )
            }
        }
    }
}

@Composable
fun PrivateChatScreen(
    recipientSenderId: String,
    recipientName: String = "",
    defaultAuthorName: String,
    cardSurfaceColor: Color,
    creamSurfaceColor: Color,
    goldPillColor: Color,
    inkBlackColor: Color,
    whiteTextColor: Color,
    onBackToWorkout: () -> Unit,
    onOpenProfile: () -> Unit,
    repository: FirebasePrivateChatRepository = remember { FirebasePrivateChatRepository() },
    authorAvatarPath: String? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mySenderId = remember(context) { getOrCreateChatSenderId(context) }
    val cleanRecipientId = recipientSenderId.trim()

    var encodedAvatarBase64 by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(authorAvatarPath) {
        encodedAvatarBase64 = encodeAvatarBase64FromPath(authorAvatarPath)
    }

    var draftText by remember { mutableStateOf("") }
    var messages by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var isSending by remember { mutableStateOf(false) }
    var errorBanner by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()

    LaunchedEffect(mySenderId, cleanRecipientId) {
        if (cleanRecipientId.isBlank()) {
            messages = emptyList()
            isLoading = false
            return@LaunchedEffect
        }
        isLoading = true
        try {
            repository.observePrivateMessages(mySenderId, cleanRecipientId)
                .collectLatest { updated ->
                    isLoading = false
                    val hadNew = updated.size > messages.size ||
                        updated.lastOrNull()?.id != messages.lastOrNull()?.id
                    messages = updated
                    errorBanner = null
                    if (hadNew && updated.isNotEmpty()) {
                        listState.animateScrollToItem(updated.lastIndex)
                    }
                }
        } catch (e: Exception) {
            isLoading = false
            errorBanner = "Erreur tchat privé : ${e.message ?: "réseau indisponible"}"
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Tchat privé",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Black,
                    color = whiteTextColor
                )
                Text(
                    text = when {
                        cleanRecipientId.isBlank() -> "Aucun destinataire configuré"
                        recipientName.isNotBlank() -> "Avec $recipientName (${cleanRecipientId.take(6)})"
                        else -> "Avec ${cleanRecipientId.take(10)}…"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = creamSurfaceColor
                )
            }
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = creamSurfaceColor,
                border = BorderStroke(1.5.dp, inkBlackColor),
                onClick = onBackToWorkout
            ) {
                Text(
                    text = "Séance",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = inkBlackColor,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }

        if (cleanRecipientId.isBlank()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = creamSurfaceColor,
                border = BorderStroke(1.5.dp, inkBlackColor)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Renseigne l'ID destinataire privé dans ton profil pour recevoir et télécharger les fichiers .FIT.",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = inkBlackColor
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = goldPillColor,
                        border = BorderStroke(1.5.dp, inkBlackColor),
                        onClick = onOpenProfile
                    ) {
                        Text(
                            text = "Ouvrir le profil",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Black,
                            color = inkBlackColor,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }

        if (errorBanner != null) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFFDC2626),
                border = BorderStroke(1.5.dp, inkBlackColor)
            ) {
                Text(
                    text = errorBanner.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    color = whiteTextColor,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                )
            }
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            shape = RoundedCornerShape(18.dp),
            color = cardSurfaceColor
        ) {
            if (messages.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isLoading) "Chargement des messages privés..."
                        else "Aucun message privé ni bilan .FIT pour l'instant.",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = creamSurfaceColor,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(messages, key = { it.id }) { msg ->
                        val isMine = msg.senderId == mySenderId
                        val displayAuthor = msg.author.ifBlank { "Athlète" }
                        val effectiveAvatar = msg.authorAvatarBase64
                            ?: if (isMine) encodedAvatarBase64 else null
                        val hasFit = !msg.attachmentBase64.isNullOrBlank()
                        val fitName = sanitizeFitFileName(msg.attachmentName, msg.id.take(8))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            if (!isMine) {
                                PrivateAuthorAvatar(
                                    author = displayAuthor,
                                    avatarBase64 = effectiveAvatar,
                                    inkBlackColor = inkBlackColor,
                                    accentSurfaceColor = creamSurfaceColor,
                                    modifier = Modifier.padding(end = 6.dp)
                                )
                            }

                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (isMine) goldPillColor else creamSurfaceColor,
                                border = BorderStroke(1.5.dp, inkBlackColor),
                                modifier = Modifier.widthIn(max = 290.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = displayAuthor,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Black,
                                            color = inkBlackColor
                                        )
                                        Text(
                                            text = formatPrivateChatTime(msg.timestampMs),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = inkBlackColor.copy(alpha = 0.7f)
                                        )
                                    }

                                    if (msg.text.isNotBlank()) {
                                        Text(
                                            text = msg.text,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = inkBlackColor
                                        )
                                    }

                                    if (hasFit) {
                                        val b64 = msg.attachmentBase64.orEmpty()
                                        Text(
                                            text = "Fichier joint : $fitName",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Black,
                                            color = inkBlackColor
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Surface(
                                                shape = RoundedCornerShape(999.dp),
                                                color = if (isMine) creamSurfaceColor else goldPillColor,
                                                border = BorderStroke(1.5.dp, inkBlackColor),
                                                onClick = {
                                                    scope.launch {
                                                        val res = saveFitAttachmentToDownloads(context, fitName, b64)
                                                        res.onSuccess { dest ->
                                                            Toast.makeText(
                                                                context,
                                                                "Enregistré : $dest",
                                                                Toast.LENGTH_LONG
                                                            ).show()
                                                        }.onFailure { err ->
                                                            Toast.makeText(
                                                                context,
                                                                "Erreur .FIT : ${err.message}",
                                                                Toast.LENGTH_LONG
                                                            ).show()
                                                        }
                                                    }
                                                }
                                            ) {
                                                Text(
                                                    text = "Télécharger .FIT",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Black,
                                                    color = inkBlackColor,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                                )
                                            }
                                            Surface(
                                                shape = RoundedCornerShape(999.dp),
                                                color = whiteTextColor,
                                                border = BorderStroke(1.5.dp, inkBlackColor),
                                                onClick = {
                                                    scope.launch {
                                                        shareFitAttachment(context, fitName, b64)
                                                            .onFailure { err ->
                                                                Toast.makeText(
                                                                    context,
                                                                    "Partage impossible : ${err.message}",
                                                                    Toast.LENGTH_LONG
                                                                ).show()
                                                            }
                                                    }
                                                }
                                            ) {
                                                Text(
                                                    text = "Importer",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Black,
                                                    color = inkBlackColor,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (isMine) {
                                PrivateAuthorAvatar(
                                    author = displayAuthor,
                                    avatarBase64 = effectiveAvatar,
                                    inkBlackColor = inkBlackColor,
                                    accentSurfaceColor = goldPillColor,
                                    modifier = Modifier.padding(start = 6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = creamSurfaceColor
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = draftText,
                    onValueChange = { draftText = it.take(1200) },
                    placeholder = { Text("Message privé...") },
                    maxLines = 3,
                    enabled = cleanRecipientId.isNotBlank(),
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (draftText.isNotBlank() && !isSending && cleanRecipientId.isNotBlank())
                        Color(0xFF16A34A)
                    else
                        Color(0xFF9C9A96),
                    border = BorderStroke(2.dp, inkBlackColor),
                    enabled = draftText.isNotBlank() && !isSending && cleanRecipientId.isNotBlank(),
                    onClick = {
                        val cleanBody = draftText.trim()
                        if (cleanBody.isEmpty()) return@Surface
                        isSending = true
                        errorBanner = null
                        val msg = ChatMessage(
                            id = UUID.randomUUID().toString(),
                            senderId = mySenderId,
                            author = defaultAuthorName.trim().ifBlank { "Athlète" },
                            text = cleanBody,
                            timestampMs = System.currentTimeMillis(),
                            authorAvatarBase64 = encodedAvatarBase64
                        )
                        scope.launch {
                            val res = repository.sendPrivateMessage(mySenderId, cleanRecipientId, msg)
                            isSending = false
                            if (res.isFailure) {
                                errorBanner = "Envoi impossible : ${res.exceptionOrNull()?.message ?: "erreur"}"
                            } else {
                                draftText = ""
                            }
                        }
                    }
                ) {
                    Text(
                        text = if (isSending) "..." else "Envoyer",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Black,
                        color = whiteTextColor,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                }
            }
        }
    }
}
