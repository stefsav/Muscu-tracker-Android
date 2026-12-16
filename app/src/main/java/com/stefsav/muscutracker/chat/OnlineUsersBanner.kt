package com.stefsav.muscutracker.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
fun OnlineUsersBanner(modifier: Modifier = Modifier) {
    var onlineUsers by remember { mutableStateOf<List<OnlineUser>>(emptyList()) }

    DisposableEffect(Unit) {
        val listener = observeOnlineUsers { users ->
            onlineUsers = users
        }
        onDispose {
            removeOnlineUsersListener(listener)
        }
    }

    val label = if (onlineUsers.isEmpty()) {
        "Aucun membre en ligne"
    } else {
        val names = onlineUsers.joinToString(", ") { it.author }
        "En ligne (${onlineUsers.size}) : $names"
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .background(
                    color = if (onlineUsers.isNotEmpty()) Color(0xFF22C55E) else Color.Gray,
                    shape = CircleShape
                )
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
