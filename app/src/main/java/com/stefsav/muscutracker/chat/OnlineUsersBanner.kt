package com.stefsav.muscutracker.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun OnlineUsersBanner(
    modifier: Modifier = Modifier,
    accentColor: Color = Color(0xFFF7B500),
    onSelectAthlete: ((senderId: String) -> Unit)? = null
) {
    val context = LocalContext.current
    var onlineUsers by remember { mutableStateOf<List<OnlineUser>>(emptyList()) }

    DisposableEffect(context) {
        val listener = observeOnlineUsers(cacheContext = context) { users ->
            onlineUsers = users
        }
        onDispose {
            removeOnlineUsersListener(listener)
        }
    }

    if (onlineUsers.isEmpty()) return

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFFF6EAD1),
        border = BorderStroke(2.dp, Color(0xFF121212))
    ) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items(onlineUsers, key = { it.senderId }) { user ->
                val chipModifier = if (onSelectAthlete != null) {
                    Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable { onSelectAthlete(user.senderId) }
                } else {
                    Modifier.clip(RoundedCornerShape(999.dp))
                }

                Surface(
                    modifier = chipModifier,
                    shape = RoundedCornerShape(999.dp),
                    color = accentColor,
                    border = BorderStroke(1.5.dp, Color(0xFF121212))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(Color(0xFF16A34A), CircleShape)
                        )
                        Text(
                            text = user.author.ifBlank { "Athlète" },
                            style = TextStyle(
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Black,
                                color = Color(0xFF121212)
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
