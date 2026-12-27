package com.flamer.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.media.MediaPlayer
import android.util.Base64
import java.io.File
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.RecognitionListener
import android.speech.tts.TextToSpeech
import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import java.util.Locale
import android.os.Bundle
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Bg = Color(0xFF101114)
private val Panel = Color(0xFF1B1D22)
private val Raised = Color(0xFF25282E)
private val Orange = Color(0xFFFF7139)
private val White = Color(0xFFF4F4F5)
private val Muted = Color(0xFF969AA4)
private const val PREFS = "flamer_chats"
private const val DATA = "sessions"

data class Msg(val text: String, val user: Boolean)
data class Session(val id: String, val title: String, val updated: Long, val messages: List<Msg>)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                background = Bg, surface = Panel, primary = Orange,
                onBackground = White, onSurface = White
            )) { FlamerApp(applicationContext) }
        }
    }
}

private fun readChats(context: Context): List<Session> = try {
    val array = JSONArray(context.getSharedPreferences(PREFS, 0).getString(DATA, "[]"))
    (0 until array.length()).map { i ->
        val item = array.getJSONObject(i)
        val arr = item.optJSONArray("messages") ?: JSONArray()
        val msgs = (0 until arr.length()).map { j ->
            val m = arr.getJSONObject(j); Msg(m.optString("text"), m.optBoolean("user"))
        }
        Session(item.optString("id"), item.optString("title"), item.optLong("updated"), msgs)
    }.sortedByDescending { it.updated }
} catch (_: Exception) { emptyList() }

private fun writeChats(context: Context, chats: List<Session>) {
    val array = JSONArray()
    chats.forEach { chat ->
        val msgs = JSONArray()
        chat.messages.forEach { msgs.put(JSONObject().put("text", it.text).put("user", it.user)) }
        array.put(JSONObject().put("id", chat.id).put("title", chat.title).put("updated", chat.updated).put("messages", msgs))
    }
    context.getSharedPreferences(PREFS, 0).edit().putString(DATA, array.toString()).apply()
}

@Composable
private fun FlamerApp(context: Context) {
    val chats = remember { mutableStateListOf<Session>().apply { addAll(readChats(context)) } }
    var activeId by remember { mutableStateOf(chats.firstOrNull()?.id ?: "") }
    var tab by remember { mutableIntStateOf(0) }
    var draft by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var voiceDraft by remember { mutableStateOf("") }
    var voiceReply by remember { mutableStateOf("") }
    var voiceSending by remember { mutableStateOf(false) }
    var voiceListening by remember { mutableStateOf(false) }
    var voiceError by remember { mutableStateOf("") }
    var attachedImage by remember { mutableStateOf<Uri?>(null) }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { attachedImage = it }
    var deleting by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val active = chats.firstOrNull { it.id == activeId }

    fun persist() = writeChats(context, chats.toList())
    fun createChat() {
        val id = UUID.randomUUID().toString()
        chats.add(0, Session(id, "Новый чат", System.currentTimeMillis(), emptyList()))
        activeId = id; tab = 0; persist()
    }
    fun saveMessages(id: String, messages: List<Msg>, title: String? = null) {
        val index = chats.indexOfFirst { it.id == id }
        if (index >= 0) {
            val old = chats[index]
            chats[index] = old.copy(title = title ?: old.title, updated = System.currentTimeMillis(), messages = messages)
            val sorted = chats.sortedByDescending { it.updated }
            chats.clear(); chats.addAll(sorted); persist()
        }
    }

    LaunchedEffect(Unit) { if (chats.isEmpty()) createChat() }

    Scaffold(
        containerColor = Bg,
        bottomBar = {
            NavigationBar(containerColor = Color(0xFF15171B)) {
                NavigationBarItem(tab == 0, { tab = 0 }, icon = { Icon(Icons.Default.ChatBubbleOutline, null) }, label = { Text("Чат") })
                NavigationBarItem(tab == 1, { tab = 1 }, icon = { Icon(Icons.Default.History, null) }, label = { Text("История") })
                NavigationBarItem(tab == 2, { tab = 2 }, icon = { Icon(Icons.Default.Mic, null) }, label = { Text("Голос") })
                NavigationBarItem(tab == 3, { tab = 3 }, icon = { Icon(Icons.Default.Settings, null) }, label = { Text("Настройки") })
            }
        }
    ) { padding ->
        when (tab) {
            0 -> ChatScreen(
                Modifier.padding(padding), active, draft, { draft = it }, sending,
                attachedImage != null,
                { imagePicker.launch("image/*") },
                { attachedImage = null },
                { createChat() },
                {
                    val text = draft.trim().ifBlank { if (attachedImage != null) "Подробно проанализируй это изображение." else "" }
                    val imageToSend = attachedImage
                    if ((text.isNotEmpty() || imageToSend != null) && !sending) {
                        val id = active?.id ?: ""
                        if (id.isNotBlank()) {
                            val userText = if (imageToSend != null) "📷 Изображение\n$text" else text
                            val old = active?.messages.orEmpty()
                            saveMessages(id, old + Msg(userText, true), if (old.isEmpty()) text.take(42) else null)
                            draft = ""; attachedImage = null; sending = true
                            scope.launch {
                                try {
                                    val answer = sendToFlamerCore(text, context, imageToSend)
                                    val current = chats.firstOrNull { it.id == id }?.messages.orEmpty()
                                    saveMessages(id, current + Msg(answer, false))
                                } catch (e: Exception) {
                                    val current = chats.firstOrNull { it.id == id }?.messages.orEmpty()
                                    saveMessages(id, current + Msg("Не удалось получить ответ: " + (e.message ?: "проверь подключение"), false))
                                } finally { sending = false }
                            }
                        }
                    }
                }
            )
            1 -> HistoryScreen(Modifier.padding(padding), chats, { activeId = it; tab = 0 }, { deleting = it }, { createChat() })
            2 -> VoiceScreen(
                Modifier.padding(padding), voiceDraft, voiceReply, voiceSending, voiceListening, voiceError,
                onRecognized = { voiceDraft = it; voiceError = "" },
                onListeningChanged = { voiceListening = it },
                onListenError = { voiceError = it; voiceListening = false },
                onSend = { question ->
                    if (question.isNotBlank() && !voiceSending) {
                        voiceSending = true; voiceReply = ""; voiceError = ""
                        scope.launch {
                            try { voiceReply = sendToFlamerCore(question, context) }
                            catch (e: Exception) { voiceError = e.message ?: "Не удалось получить ответ" }
                            finally { voiceSending = false }
                        }
                    }
                }
            )
            else -> SettingsScreen(Modifier.padding(padding))
        }
    }

    deleting?.let { id ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Удалить диалог?") },
            text = { Text("Переписка будет удалена с этого устройства.") },
            confirmButton = {
                TextButton(onClick = {
                    chats.removeAll { it.id == id }; persist()
                    if (activeId == id) activeId = chats.firstOrNull()?.id ?: ""
                    deleting = null
                }) { Text("Удалить", color = Orange) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Отмена") } }
        )
    }
}

@Composable
private fun ChatScreen(
    modifier: Modifier, chat: Session?, draft: String, onDraft: (String) -> Unit,
    sending: Boolean, imageAttached: Boolean, onPickImage: () -> Unit, onClearImage: () -> Unit,
    onNew: () -> Unit, onSend: () -> Unit
) {
    val lastAssistant = chat?.messages?.lastOrNull()?.takeIf { !it.user }?.text
    var typingTarget by remember { mutableStateOf<String?>(null) }
    var typingText by remember { mutableStateOf("") }
    LaunchedEffect(lastAssistant) {
        if (lastAssistant != null) {
            typingTarget = lastAssistant
            typingText = ""
            for (i in lastAssistant.indices) {
                typingText = lastAssistant.substring(0, i + 1)
                kotlinx.coroutines.delay(13)
            }
        } else { typingTarget = null; typingText = "" }
    }
    Column(modifier.fillMaxSize().imePadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FlameBuddy(sending, Modifier.size(54.dp), if (sending) "thinking_hard" else lastAssistant?.let { gestureForText(it) } ?: if (draft.isNotBlank()) "listening" else "idle")
            Spacer(Modifier.width(10.dp))
            Text("FLAMER", color = White, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp)
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onNew) { Icon(Icons.Default.Add, "Новый чат", tint = White) }
        }

        val messages = chat?.messages.orEmpty()
        if (messages.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    FlameBuddy(false, Modifier.size(104.dp), "happy")
                    Text("Привет. Я FLAMER.", color = White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                    Text("О чём поговорим?", color = Muted, fontSize = 15.sp)
                }
            }
        } else {
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth().padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(15.dp)
            ) {
                itemsIndexed(messages) { index, msg ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = if (msg.user) Arrangement.End else Arrangement.Start,
                        verticalAlignment = Alignment.Top
                    ) {
                        if (!msg.user) {
                            FlameBuddy(sending, Modifier.padding(top = 4.dp).size(38.dp), if (sending && index == messages.lastIndex) "thinking_hard" else gestureForText(msg.text))
                            Spacer(Modifier.width(8.dp))
                        }
                        Surface(
                            color = if (msg.user) Color(0xFF303238) else Bg,
                            shape = RoundedCornerShape(18.dp)
                        ) {
                            Text(if (index == messages.lastIndex && !msg.user && typingTarget == msg.text) typingText else msg.text, color = White, fontSize = 15.sp, lineHeight = 22.sp,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp))
                        }
                    }
                }
                if (sending) {
                    item { Row(verticalAlignment = Alignment.CenterVertically) {
                        FlameBuddy(true, Modifier.size(29.dp), "thinking"); Spacer(Modifier.width(8.dp))
                        Text("Думаю…", color = Muted, fontSize = 13.sp)
                    } }
                }
            }
        }

        if (imageAttached) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.AddPhotoAlternate, null, tint = Orange, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Фото прикреплено — FLAMER сможет его изучить", color = Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
                TextButton(onClick = onClearImage) { Text("Убрать", color = Orange) }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp)
                .clip(RoundedCornerShape(26.dp)).background(Raised).padding(start = 17.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onPickImage, enabled = !sending, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Default.AddPhotoAlternate, "Прикрепить фото", tint = if (sending) Muted else Orange)
            }
            BasicTextField(
                value = draft, onValueChange = onDraft,
                modifier = Modifier.weight(1f).padding(vertical = 11.dp),
                textStyle = TextStyle(color = White, fontSize = 15.sp),
                cursorBrush = Brush.verticalGradient(listOf(Orange, Color(0xFFFFB17F))),
                maxLines = 5,
                decorationBox = { inner ->
                    Box { if (draft.isEmpty()) Text("Сообщение для FLAMER", color = Muted, fontSize = 15.sp); inner() }
                }
            )
            IconButton(
                onClick = onSend, enabled = (draft.isNotBlank() || imageAttached) && !sending,
                modifier = Modifier.size(43.dp).clip(CircleShape).background(if ((draft.isNotBlank() || imageAttached) && !sending) Orange else Color(0xFF41434A))
            ) { Icon(Icons.AutoMirrored.Filled.Send, null, tint = White) }
        }
    }
}

@Composable
private fun FlameBuddy(
    thinking: Boolean,
    modifier: Modifier = Modifier,
    mood: String = if (thinking) "thinking" else "calm"
) {
    val transition = rememberInfiniteTransition(label = "flamer_alive")
    val phase by transition.animateFloat(
        0f, (2f * Math.PI).toFloat(),
        infiniteRepeatable(tween(
            durationMillis = when (mood) {
                "excited", "happy", "talking" -> 850
                "thinking" -> 1250
                "listening" -> 1750
                else -> 2300
            }, easing = LinearEasing
        )), label = "body_motion"
    )
    val blink by transition.animateFloat(
        1f, 0.08f,
        infiniteRepeatable(
            animation = keyframes { durationMillis = 4200; 1f at 0; 1f at 3850; 0.08f at 3920; 1f at 4000 },
            repeatMode = RepeatMode.Restart
        ), label = "blink"
    )
    val mouthPulse by transition.animateFloat(
        0.12f, 1f,
        infiniteRepeatable(tween(190, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "mouth"
    )
    val t = phase
    val wave = kotlin.math.sin(t).toFloat()
    val wave2 = kotlin.math.sin(t * 1.7f + 0.8f).toFloat()
    val speaking = mood in setOf("talking", "listening", "explaining", "teach", "presenting")
    val mouthOpen = if (speaking) 0.045f + mouthPulse * 0.105f else if (mood in setOf("excited", "surprised", "celebrate", "success")) 0.10f else 0.035f
    val pose = GESTURE_POSES[mood] ?: GESTURE_POSES["idle"]!!
    val leftX by animateFloatAsState(pose.lx, animationSpec = tween(420, easing = FastOutSlowInEasing), label = "left_hand_x")
    val leftY by animateFloatAsState(pose.ly, animationSpec = tween(420, easing = FastOutSlowInEasing), label = "left_hand_y")
    val rightX by animateFloatAsState(pose.rx, animationSpec = tween(420, easing = FastOutSlowInEasing), label = "right_hand_x")
    val rightY by animateFloatAsState(pose.ry, animationSpec = tween(420, easing = FastOutSlowInEasing), label = "right_hand_y")
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val bob = wave * h * if (mood == "excited" || mood == "happy") 0.035f else 0.018f
        val cx = w * 0.5f + wave2 * w * 0.018f
        val bodyTop = h * 0.035f + bob
        val eyeColor = Color(0xFF54271F)
        val glowAlpha = when (mood) {
            "thinking", "thinking_hard", "analyze", "searching" -> 0.25f
            "talking", "listening", "explaining", "teach", "presenting" -> 0.30f
            "excited", "happy", "celebrate", "success", "welcome" -> 0.34f
            else -> 0.20f
        }
        drawCircle(Color(0xFFFF7139).copy(alpha = glowAlpha), w * (0.48f + wave * 0.025f), androidx.compose.ui.geometry.Offset(cx, h * 0.55f + bob))
        drawCircle(Color(0xFFFFB36B).copy(alpha = 0.10f), w * 0.34f, androidx.compose.ui.geometry.Offset(cx, h * 0.55f + bob))

        // Arms are separate animated limbs, not static decorations.
        val shoulderY = h * 0.62f + bob
        val leftShoulder = androidx.compose.ui.geometry.Offset(w * 0.22f, shoulderY)
        val rightShoulder = androidx.compose.ui.geometry.Offset(w * 0.78f, shoulderY)
        val leftHand = androidx.compose.ui.geometry.Offset(w * (leftX + wave * if (mood in setOf("wave", "greeting", "celebrate", "goodbye")) 0.018f else 0.003f), h * (leftY + bob / h))
        val rightHand = androidx.compose.ui.geometry.Offset(w * (rightX + wave2 * if (mood in setOf("wave", "greeting", "goodbye")) 0.018f else 0.003f), h * (rightY + bob / h))
        val armBrush = Brush.linearGradient(listOf(Color(0xFFFFE0A6), Color(0xFFFF9A4D), Color(0xFFE6532D)))
        val armStyle = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.072f, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)
        val leftArm = Path().apply {
            moveTo(leftShoulder.x, leftShoulder.y)
            cubicTo(w * (0.10f + wave * 0.025f), h * 0.68f + bob, leftHand.x - w * 0.04f, leftHand.y + h * 0.12f, leftHand.x, leftHand.y)
        }
        val rightArm = Path().apply {
            moveTo(rightShoulder.x, rightShoulder.y)
            cubicTo(w * (0.90f - wave * 0.025f), h * 0.68f + bob, rightHand.x + w * 0.04f, rightHand.y + h * 0.12f, rightHand.x, rightHand.y)
        }
        drawPath(leftArm, armBrush, style = armStyle)
        drawPath(rightArm, armBrush, style = armStyle)
        drawCircle(Color(0xFFFFD49A), w * 0.060f, leftHand)
        drawCircle(Color(0xFFFFD49A), w * 0.060f, rightHand)
        if (mood in setOf("presenting", "explaining", "welcome", "celebrate", "success", "warning", "stop", "greeting", "wave", "teach", "motivate")) {
            for (i in -1..1) {
                val dx = w * i * 0.025f
                drawLine(Color(0xFFFFD49A), androidx.compose.ui.geometry.Offset(leftHand.x + dx, leftHand.y - h * 0.025f), androidx.compose.ui.geometry.Offset(leftHand.x + dx * 1.25f, leftHand.y - h * 0.085f), strokeWidth = w * 0.018f, cap = StrokeCap.Round)
                drawLine(Color(0xFFFFD49A), androidx.compose.ui.geometry.Offset(rightHand.x + dx, rightHand.y - h * 0.025f), androidx.compose.ui.geometry.Offset(rightHand.x + dx * 1.25f, rightHand.y - h * 0.085f), strokeWidth = w * 0.018f, cap = StrokeCap.Round)
            }
        }
        drawCircle(Color.White.copy(alpha = 0.30f), w * 0.023f, androidx.compose.ui.geometry.Offset(leftHand.x - w * 0.015f, leftHand.y - h * 0.015f))
        drawCircle(Color.White.copy(alpha = 0.30f), w * 0.023f, androidx.compose.ui.geometry.Offset(rightHand.x - w * 0.015f, rightHand.y - h * 0.015f))

        val body = Path().apply {
            moveTo(cx, bodyTop)
            cubicTo(w * 0.64f, h * 0.19f + bob, w * 0.91f, h * 0.30f + bob, w * 0.85f, h * 0.62f + bob)
            cubicTo(w * 0.82f, h * 0.88f + bob, w * 0.65f, h * 0.97f + bob, cx, h * 0.96f + bob)
            cubicTo(w * 0.28f, h * 0.98f + bob, w * 0.10f, h * 0.80f + bob, w * 0.15f, h * 0.55f + bob)
            cubicTo(w * 0.18f, h * 0.36f + bob, w * 0.35f, h * 0.28f + bob, w * 0.39f, h * 0.15f + bob)
            cubicTo(w * 0.44f, h * 0.24f + bob, w * 0.48f, h * 0.25f + bob, cx, bodyTop)
            close()
        }
        drawPath(body, Brush.verticalGradient(listOf(Color(0xFFFFE8B8), Color(0xFFFFB45F), Color(0xFFFF7139), Color(0xFFC83D28))))
        drawOval(Color(0xFFFFE0A6).copy(alpha = 0.42f), androidx.compose.ui.geometry.Offset(w * 0.29f, h * 0.48f + bob), androidx.compose.ui.geometry.Size(w * 0.42f, h * 0.38f))

        val eyeY = h * (if (mood in setOf("thinking", "thinking_hard", "analyze", "curious")) 0.525f else 0.55f) + bob
        val eyeW = w * 0.105f
        val eyeH = (h * 0.11f * blink).coerceAtLeast(h * 0.012f)
        val eyeOffset = if (mood in setOf("happy", "excited", "celebrate", "success", "laugh")) h * 0.015f else 0f
        val leftEye = androidx.compose.ui.geometry.Offset(w * 0.385f, eyeY + eyeOffset)
        val rightEye = androidx.compose.ui.geometry.Offset(w * 0.615f, eyeY + eyeOffset)
        drawOval(eyeColor, androidx.compose.ui.geometry.Offset(leftEye.x - eyeW / 2f, leftEye.y - eyeH / 2f), androidx.compose.ui.geometry.Size(eyeW, eyeH))
        drawOval(eyeColor, androidx.compose.ui.geometry.Offset(rightEye.x - eyeW / 2f, rightEye.y - eyeH / 2f), androidx.compose.ui.geometry.Size(eyeW, eyeH))

        val mouthY = h * 0.70f + bob
        if (speaking || mood in setOf("excited", "surprised", "celebrate", "success", "laugh")) {
            drawOval(eyeColor, androidx.compose.ui.geometry.Offset(w * 0.455f, mouthY - h * mouthOpen * 0.35f), androidx.compose.ui.geometry.Size(w * 0.09f, h * mouthOpen))
            drawOval(Color(0xFFFFA18A), androidx.compose.ui.geometry.Offset(w * 0.475f, mouthY + h * mouthOpen * 0.16f), androidx.compose.ui.geometry.Size(w * 0.05f, h * mouthOpen * 0.24f))
        } else {
            val smile = Path().apply {
                moveTo(w * 0.43f, mouthY)
                cubicTo(w * 0.47f, mouthY + h * 0.065f, w * 0.54f, mouthY + h * 0.065f, w * 0.58f, mouthY)
            }
            drawPath(smile, eyeColor, style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.032f, cap = StrokeCap.Round))
        }
        if (blink > 0.5f) {
            drawCircle(Color.White.copy(alpha = 0.85f), w * 0.018f, androidx.compose.ui.geometry.Offset(leftEye.x - w * 0.018f, leftEye.y - h * 0.02f))
            drawCircle(Color.White.copy(alpha = 0.85f), w * 0.018f, androidx.compose.ui.geometry.Offset(rightEye.x - w * 0.018f, rightEye.y - h * 0.02f))
        }
    }
}

@Composable
private fun VoiceScreen(
    modifier: Modifier,
    draft: String,
    reply: String,
    sending: Boolean,
    listening: Boolean,
    error: String,
    onRecognized: (String) -> Unit,
    onListeningChanged: (Boolean) -> Unit,
    onListenError: (String) -> Unit,
    onSend: (String) -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val latestSend by rememberUpdatedState(onSend)
    val latestRecognized by rememberUpdatedState(onRecognized)
    val latestListening by rememberUpdatedState(onListeningChanged)
    val latestError by rememberUpdatedState(onListenError)
    var active by remember { mutableStateOf(false) }
    var speaking by remember { mutableStateOf(false) }
    var lastSpokenReply by remember { mutableStateOf("") }
    val latestActive by rememberUpdatedState(active)
    val latestSending by rememberUpdatedState(sending)
    val recognizer = remember(context) {
        if (SpeechRecognizer.isRecognitionAvailable(context)) SpeechRecognizer.createSpeechRecognizer(context) else null
    }
    val tts = remember(context) { TextToSpeech(context) {} }
    val startListening = remember(recognizer) {
        {
            if (latestActive && !latestSending && recognizer != null) {
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ru-RU")
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                }
                try { recognizer.startListening(intent); latestListening(true) }
                catch (_: Exception) { latestError("Не удалось включить микрофон. Попробую ещё раз.") }
            } else if (recognizer == null) latestError("На устройстве недоступно распознавание речи.")
        }
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) { active = true; latestError("") }
        else latestError("Нужно разрешение на микрофон для голосового режима.")
    }

    DisposableEffect(recognizer) {
        recognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: android.os.Bundle?) { latestListening(true) }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { latestListening(false) }
            override fun onError(errorCode: Int) {
                latestListening(false)
                if (latestActive && !latestSending && errorCode != SpeechRecognizer.ERROR_CLIENT) {
                    if (errorCode != SpeechRecognizer.ERROR_NO_MATCH && errorCode != SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                        latestError("Связь с микрофоном прервалась. Перезапускаю прослушивание…")
                    }
                    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                        if (latestActive && !latestSending) startListening()
                    }, 650)
                }
            }
            override fun onResults(results: android.os.Bundle?) {
                latestListening(false)
                val phrase = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()
                if (phrase.isNotBlank()) {
                    latestRecognized(phrase)
                    latestError("")
                    latestSend(phrase)
                } else if (latestActive) {
                    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ startListening() }, 350)
                }
            }
            override fun onPartialResults(partialResults: android.os.Bundle?) {}
            override fun onEvent(eventType: Int, params: android.os.Bundle?) {}
        })
        onDispose { recognizer?.cancel(); recognizer?.destroy() }
    }

    LaunchedEffect(active, sending, reply) {
        if (!active) {
            recognizer?.cancel()
            latestListening(false)
            return@LaunchedEffect
        }
        if (sending) {
            lastSpokenReply = ""
            recognizer?.cancel()
            latestListening(false)
            return@LaunchedEffect
        }
        if (reply.isBlank()) {
            lastSpokenReply = ""
            kotlinx.coroutines.delay(250)
            startListening()
            return@LaunchedEffect
        }
        if (reply == lastSpokenReply) {
            kotlinx.coroutines.delay(250)
            startListening()
            return@LaunchedEffect
        }
        lastSpokenReply = reply

        recognizer?.cancel()
        latestListening(false)
        speaking = true
        try {
            val audioFile = withContext(Dispatchers.IO) { requestNeuralVoice(context, reply) }
            val player = MediaPlayer.create(context, android.net.Uri.fromFile(audioFile))
                ?: throw IllegalStateException("Не удалось открыть аудио")
            try {
                kotlinx.coroutines.suspendCancellableCoroutine<Unit> { continuation ->
                    player.setOnCompletionListener {
                        if (continuation.isActive) continuation.resume(Unit)
                    }
                    player.setOnErrorListener { _, _, _ ->
                        if (continuation.isActive) continuation.resumeWith(Result.failure(IllegalStateException("Ошибка воспроизведения")))
                        true
                    }
                    continuation.invokeOnCancellation { try { player.stop() } catch (_: Exception) {} }
                    player.start()
                }
            } finally { player.release(); audioFile.delete() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            latestError("Piper временно недоступен: включаю резервный голос Android.")
            kotlinx.coroutines.suspendCancellableCoroutine<Unit> { continuation ->
                tts.language = Locale("ru", "RU")
                tts.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) {
                        if (continuation.isActive) continuation.resume(Unit)
                    }
                    override fun onError(utteranceId: String?) {
                        if (continuation.isActive) continuation.resume(Unit)
                    }
                })
                tts.speak(reply, TextToSpeech.QUEUE_FLUSH, null, "flamer_voice_fallback")
            }
        } finally {
            speaking = false
            if (latestActive) {
                kotlinx.coroutines.delay(350)
                startListening()
            }
        }
    }

    DisposableEffect(tts) {
        onDispose { tts.stop(); tts.shutdown() }
    }

    Column(
        modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("FLAMER VOICE", color = Orange, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
        Spacer(Modifier.height(8.dp))
        Text(if (active) "Разговор без лишних нажатий" else "Голосовой разговор", color = White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(20.dp))
        FlameBuddy(sending || listening || speaking, Modifier.size(230.dp), when {
            sending -> "thinking_hard"
            speaking -> gestureForText(reply).let { if (it == "calm") "explaining" else it }
            listening -> "listening"
            active -> "greeting"
            else -> "idle"
        })
        Spacer(Modifier.height(16.dp))
        Text(when {
            !active -> "Нажми «Начать разговор»"
            listening -> "Слушаю тебя…"
            sending -> "Думаю над ответом…"
            speaking -> "Отвечаю голосом"
            else -> "Я рядом. Говори."
        }, color = if (listening) Orange else White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(12.dp))
        Surface(color = Panel, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("ТЫ", color = Orange, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Text(draft.ifBlank { "Твоя речь появится здесь…" }, color = if (draft.isBlank()) Muted else White, fontSize = 14.sp)
                if (reply.isNotBlank()) {
                    Divider(color = Raised)
                    Text("FLAMER", color = Orange, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Text(reply, color = White, fontSize = 14.sp, lineHeight = 20.sp, maxLines = 5, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (error.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(error, color = Color(0xFFFF8A75), fontSize = 12.sp)
        }
        Spacer(Modifier.height(14.dp))
        Button(
            onClick = {
                if (active) {
                    active = false
                    recognizer?.cancel()
                    tts.stop()
                    latestListening(false)
                } else if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    lastSpokenReply = reply
                    active = true
                    latestError("")
                } else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            },
            enabled = !sending,
            colors = ButtonDefaults.buttonColors(containerColor = if (active) Color(0xFF3A3C43) else Orange)
        ) {
            Icon(if (active) Icons.Default.MicOff else Icons.Default.Mic, null)
            Spacer(Modifier.width(8.dp))
            Text(if (active) "Завершить разговор" else "Начать разговор")
        }
        Text("После старта FLAMER сам слушает и отвечает", color = Muted, fontSize = 11.sp)
    }
}

private fun ttsLanguageReady(context: Context) {
    // The fallback engine is configured when a reply needs to be spoken.
}

private suspend fun requestNeuralVoice(context: Context, text: String): File = withContext(Dispatchers.IO) {
    val base = BuildConfig.FLAMER_API_BASE_URL.trim().trimEnd('/')
    if (base.isBlank()) throw IllegalStateException("Адрес AI Core не задан.")
    val connection = (URL("$base/v1/voice").openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        connectTimeout = 20000
        readTimeout = 120000
        doOutput = true
        setRequestProperty("Content-Type", "application/json; charset=utf-8")
    }
    try {
        val body = JSONObject().put("text", text).toString()
        connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        val status = connection.responseCode
        if (status !in 200..299) {
            val message = connection.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            throw IllegalStateException("Сервер озвучки ответил: $status $message")
        }
        val bytes = connection.inputStream.use { it.readBytes() }
        if (bytes.isEmpty()) throw IllegalStateException("Сервер вернул пустое аудио.")
        File.createTempFile("flamer_voice_", ".wav", context.cacheDir).also { it.writeBytes(bytes) }
    } finally { connection.disconnect() }
}

@Composable
private fun HistoryScreen(
    modifier: Modifier, chats: List<Session>, onOpen: (String) -> Unit,
    onDelete: (String) -> Unit, onNew: () -> Unit
) {
    Column(modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 15.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("История", color = White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onNew) { Icon(Icons.Default.Add, "Новый чат", tint = Orange) }
        }
        if (chats.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Здесь появятся твои диалоги", color = Muted)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(chats, key = { it.id }) { chat ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Panel)
                            .clickable { onOpen(chat.id) }.padding(start = 15.dp, end = 5.dp, top = 12.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(chat.title, color = White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(chat.messages.size.toString() + " сообщений", color = Muted, fontSize = 11.sp)
                        }
                        IconButton(onClick = { onDelete(chat.id) }) {
                            Icon(Icons.Default.DeleteOutline, "Удалить", tint = Muted)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsScreen(modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Настройки", color = White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Surface(color = Panel, shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(17.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("FLAMER AI CORE", color = Orange, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text("Модель подключена через Groq", color = White, fontSize = 15.sp)
                Text("flamer-ai-core.onrender.com", color = Muted, fontSize = 12.sp)
            }
        }
        Surface(color = Panel, shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(17.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("ИСТОРИЯ ДИАЛОГОВ", color = Orange, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text("Переписки сохраняются локально на этом устройстве.", color = White, fontSize = 14.sp)
                Text("Синхронизации между устройствами пока нет.", color = Muted, fontSize = 12.sp)
            }
        }
        Text("FLAMER · 0.6.0", color = Muted, fontSize = 12.sp)
    }
}

private suspend fun sendToFlamerCore(message: String, context: Context, imageUri: Uri? = null): String = withContext(Dispatchers.IO) {
    val base = BuildConfig.FLAMER_API_BASE_URL.trim().trimEnd('/')
    if (base.isBlank()) throw IllegalStateException("Адрес AI Core не задан.")
    val connection = (URL("$base/v1/chat").openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"; connectTimeout = 20000; readTimeout = 120000; doOutput = true
        setRequestProperty("Content-Type", "application/json; charset=utf-8")
    }
    try {
        val body = JSONObject().put("message", message)
        if (imageUri != null) {
            val mime = context.contentResolver.getType(imageUri) ?: "image/jpeg"
            if (mime !in setOf("image/jpeg", "image/jpg", "image/png", "image/webp", "image/gif")) throw IllegalArgumentException("Поддерживаются фото JPEG, PNG, WebP и GIF.")
            val bytes = context.contentResolver.openInputStream(imageUri)?.use { it.readBytes() }
                ?: throw IllegalStateException("Не удалось открыть выбранное фото.")
            if (bytes.isEmpty() || bytes.size > 7 * 1024 * 1024) throw IllegalArgumentException("Размер фото должен быть не больше 7 МБ.")
            val supportedMime = if (mime == "image/jpg") "image/jpeg" else mime
            val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
            body.put("image_data", "data:$supportedMime;base64,$encoded")
        }
        connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        val status = connection.responseCode
        val stream = if (status in 200..299) connection.inputStream else connection.errorStream
        val responseText = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        val json = if (responseText.isNotBlank()) JSONObject(responseText) else JSONObject()
        if (status !in 200..299) throw IllegalStateException(json.optString("detail").ifBlank { "Ошибка сервера ($status)." })
        json.optString("reply").ifBlank { throw IllegalStateException("Сервер вернул пустой ответ.") }
    } finally { connection.disconnect() }
}
