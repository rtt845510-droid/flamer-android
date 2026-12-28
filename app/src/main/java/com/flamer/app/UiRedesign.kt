package com.flamer.app

import android.graphics.BitmapFactory
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

// FLAMER UI redesign — shared design tokens and reusable components.
internal val Bg = Color(0xFF0B0D10)
internal val Panel = Color(0xFF15181E)
internal val Raised = Color(0xFF1D2129)
internal val Orange = Color(0xFFF08A4B)
internal val White = Color(0xFFF5F7FA)
internal val Muted = Color(0xFF9AA1AC)
internal val Border = Color(0x12FFFFFF)
internal val SoftText = Color(0xFFBCC3CD)
internal val AccentSoft = Color(0x29F08A4B)
internal val Online = Color(0xFF4CC38A)

internal fun russianDialogCount(count: Int): String {
    val n = kotlin.math.abs(count) % 100
    val last = n % 10
    val word = when { n in 11..14 -> "диалогов"; last == 1 -> "диалог"; last in 2..4 -> "диалога"; else -> "диалогов" }
    return "$count $word"
}


@Composable
internal fun MessagePhotoTile(path: String, modifier: Modifier = Modifier) {
    val imageBitmap = remember(path) { try { BitmapFactory.decodeFile(path)?.asImageBitmap() } catch (_: Exception) { null } }
    var previewOpen by remember(path) { mutableStateOf(false) }
    if (imageBitmap != null) {
        Image(bitmap = imageBitmap, contentDescription = "Открыть фото на весь экран", contentScale = ContentScale.Crop,
            modifier = modifier.clip(RoundedCornerShape(11.dp)).clickable { previewOpen = true })
        if (previewOpen) Dialog(onDismissRequest = { previewOpen = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.96f)).clickable { previewOpen = false }, contentAlignment = Alignment.Center) {
                Image(bitmap = imageBitmap, contentDescription = "Полноэкранный просмотр фото", contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().fillMaxHeight(0.88f))
                Text("Закрыть", color = White, fontSize = 13.sp, modifier = Modifier.align(Alignment.BottomCenter).padding(24.dp))
            }
        }
    }
}


@Composable
internal fun LimitMetricCard(modifier: Modifier = Modifier, label: String, value: String, subtitle: String, fraction: Float?) {
    Column(modifier.clip(RoundedCornerShape(15.dp)).background(Raised).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, color = Muted, fontSize = 9.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text(value, color = White, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(subtitle, color = Muted, fontSize = 9.sp, maxLines = 2, lineHeight = 12.sp)
        fraction?.let { LinearProgressIndicator(progress = it, modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape), color = Orange, trackColor = Border) }
    }
}

@Composable
internal fun LimitSkeleton(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "limit_skeleton")
    val alpha by transition.animateFloat(initialValue = 0.28f, targetValue = 0.68f,
        animationSpec = infiniteRepeatable(tween(850), RepeatMode.Reverse), label = "skeleton_alpha")
    Column(modifier.clip(RoundedCornerShape(15.dp)).background(Raised).padding(12.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Box(Modifier.fillMaxWidth(0.62f).height(9.dp).clip(CircleShape).background(White.copy(alpha = alpha)))
        Box(Modifier.fillMaxWidth(0.78f).height(23.dp).clip(RoundedCornerShape(6.dp)).background(White.copy(alpha = alpha)))
        Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(White.copy(alpha = alpha * 0.7f)))
    }
}

