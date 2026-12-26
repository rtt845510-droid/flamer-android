package com.flamer.app

import android.content.Context
import android.content.Intent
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
                { createChat() },
                {
                    val text = draft.trim()
                    if (text.isNotEmpty() && !sending) {
                        val id = active?.id ?: ""
                        if (id.isNotBlank()) {
                            val old = active?.messages.orEmpty()
                            saveMessages(id, old + Msg(text, true), if (old.isEmpty()) text.take(42) else null)
                            draft = ""; sending = true
                            scope.launch {
                                try {
                                    val answer = sendToFlamerCore(text)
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
                onSend = {
                    val question = voiceDraft.trim()
                    if (question.isNotEmpty() && !voiceSending) {
                        voiceSending = true; voiceReply = ""; voiceError = ""
                        scope.launch {
                            try { voiceReply = sendToFlamerCore(question) }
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
    sending: Boolean, onNew: () -> Unit, onSend: () -> Unit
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
            FlameBuddy(sending, Modifier.size(38.dp), if (sending) "thinking" else if (draft.isNotBlank()) "listening" else "calm")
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
                            FlameBuddy(sending, Modifier.padding(top = 4.dp).size(29.dp), if (sending) "thinking" else "calm")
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

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp)
                .clip(RoundedCornerShape(26.dp)).background(Raised).padding(start = 17.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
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
                onClick = onSend, enabled = draft.isNotBlank() && !sending,
                modifier = Modifier.size(43.dp).clip(CircleShape).background(if (draft.isNotBlank() && !sending) Orange else Color(0xFF41434A))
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
    val transition = rememberInfiniteTransition(label = "flamer_buddy")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (thinking) 900 else 2600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "living_motion"
    )
    val blink by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(90, delayMillis = 3600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "blink"
    )
    val breathe = kotlin.math.sin(phase * 2f * Math.PI).toFloat()
    val scale = 1f + breathe * if (thinking) 0.045f else 0.018f

    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val sway = kotlin.math.sin(phase * 2f * Math.PI).toFloat()
        val tilt = if (mood == "thinking") -0.035f else if (mood == "listening") 0.025f else 0f
        val cx = w * (0.5f + tilt + sway * 0.018f)

        // Мягкое свечение — огонёк не плоская наклейка, а светящийся персонаж.
        drawCircle(
            color = Color(0xFFFF7139).copy(alpha = if (thinking) 0.22f else 0.13f),
            radius = w * (0.47f + breathe * 0.015f),
            center = androidx.compose.ui.geometry.Offset(cx, h * 0.56f)
        )

        val body = Path().apply {
            moveTo(cx, h * (0.035f + sway * 0.018f))
            cubicTo(w * 0.62f, h * 0.20f, w * 0.91f, h * 0.29f, w * 0.84f, h * 0.63f)
            cubicTo(w * 0.80f, h * 0.88f, w * 0.66f, h * 0.97f, cx, h * 0.96f)
            cubicTo(w * 0.27f, h * 0.98f, w * 0.10f, h * 0.79f, w * 0.15f, h * 0.55f)
            cubicTo(w * 0.18f, h * 0.37f, w * 0.35f, h * 0.29f, w * (0.38f - sway * 0.025f), h * 0.16f)
            cubicTo(w * 0.43f, h * 0.25f, w * 0.48f, h * 0.25f, cx, h * (0.035f + sway * 0.018f))
            close()
        }
        // Руки и ладони: поза зависит от эмоции, а движение — от фазы анимации.
        val armWave = kotlin.math.sin(phase * 2f * Math.PI).toFloat()
        val leftShoulder = androidx.compose.ui.geometry.Offset(w * 0.19f, h * 0.64f)
        val rightShoulder = androidx.compose.ui.geometry.Offset(w * 0.81f, h * 0.64f)
        val leftHand: androidx.compose.ui.geometry.Offset
        val rightHand: androidx.compose.ui.geometry.Offset
        when (mood) {
            "happy", "excited" -> {
                leftHand = androidx.compose.ui.geometry.Offset(w * 0.055f, h * (0.34f + armWave * 0.055f))
                rightHand = androidx.compose.ui.geometry.Offset(w * 0.945f, h * (0.34f - armWave * 0.055f))
            }
            "listening" -> {
                leftHand = androidx.compose.ui.geometry.Offset(w * 0.055f, h * 0.57f)
                rightHand = androidx.compose.ui.geometry.Offset(w * 0.91f, h * (0.25f + armWave * 0.025f))
            }
            "thinking" -> {
                leftHand = androidx.compose.ui.geometry.Offset(w * 0.075f, h * 0.78f)
                rightHand = androidx.compose.ui.geometry.Offset(w * 0.72f, h * 0.39f)
            }
            "error" -> {
                leftHand = androidx.compose.ui.geometry.Offset(w * 0.06f, h * 0.78f)
                rightHand = androidx.compose.ui.geometry.Offset(w * 0.94f, h * 0.78f)
            }
            else -> {
                leftHand = androidx.compose.ui.geometry.Offset(w * 0.055f, h * (0.76f + armWave * 0.018f))
                rightHand = androidx.compose.ui.geometry.Offset(w * 0.945f, h * (0.76f - armWave * 0.018f))
            }
        }
        val armPaint = Brush.linearGradient(listOf(Color(0xFFFFD49A), Orange, Color(0xFFCF482D)))
        val armStroke = androidx.compose.ui.graphics.drawscope.Stroke(
            width = w * 0.075f,
            cap = StrokeCap.Round,
            join = androidx.compose.ui.graphics.StrokeJoin.Round
        )
        val leftArm = Path().apply {
            moveTo(leftShoulder.x, leftShoulder.y)
            cubicTo(w * 0.11f, h * 0.66f, leftHand.x - w * 0.025f, leftHand.y + h * 0.07f, leftHand.x, leftHand.y)
        }
        val rightArm = Path().apply {
            moveTo(rightShoulder.x, rightShoulder.y)
            cubicTo(w * 0.89f, h * 0.66f, rightHand.x + w * 0.025f, rightHand.y + h * 0.07f, rightHand.x, rightHand.y)
        }
        drawPath(leftArm, armPaint, style = armStroke)
        drawPath(rightArm, armPaint, style = armStroke)
        drawCircle(Color(0xFFFFD49A), w * 0.058f, leftHand)
        drawCircle(Color(0xFFFFD49A), w * 0.058f, rightHand)

        drawPath(
            body,
            Brush.verticalGradient(
                colors = listOf(Color(0xFFFFE0A6), Color(0xFFFF9A4D), Orange, Color(0xFFB93626))
            )
        )

        // Внутреннее тёплое ядро.
        drawOval(
            color = Color(0xFFFFD49A).copy(alpha = 0.45f),
            topLeft = androidx.compose.ui.geometry.Offset(w * 0.29f, h * 0.48f),
            size = androidx.compose.ui.geometry.Size(w * 0.42f, h * 0.39f)
        )

        val eyeY = h * if (mood == "thinking") 0.53f else 0.56f
        val eyeW = w * 0.105f
        val eyeH = h * 0.105f * blink
        val eyeColor = Color(0xFF552B22)
        val leftEye = androidx.compose.ui.geometry.Offset(w * 0.385f, eyeY)
        val rightEye = androidx.compose.ui.geometry.Offset(w * 0.615f, eyeY)
        drawOval(eyeColor, androidx.compose.ui.geometry.Offset(leftEye.x - eyeW / 2f, leftEye.y - eyeH / 2f),
            androidx.compose.ui.geometry.Size(eyeW, eyeH.coerceAtLeast(h * 0.012f)))
        drawOval(eyeColor, androidx.compose.ui.geometry.Offset(rightEye.x - eyeW / 2f, rightEye.y - eyeH / 2f),
            androidx.compose.ui.geometry.Size(eyeW, eyeH.coerceAtLeast(h * 0.012f)))

        val mouth = Path().apply {
            val y = h * 0.715f
            when (mood) {
                "thinking" -> {
                    moveTo(w * 0.45f, y)
                    cubicTo(w * 0.49f, y - h * 0.025f, w * 0.53f, y - h * 0.025f, w * 0.57f, y)
                }
                "listening" -> {
                    moveTo(w * 0.445f, y - h * 0.01f)
                    cubicTo(w * 0.49f, y + h * 0.055f, w * 0.53f, y + h * 0.055f, w * 0.575f, y - h * 0.01f)
                }
                "happy" -> {
                    moveTo(w * 0.42f, y - h * 0.015f)
                    cubicTo(w * 0.47f, y + h * 0.09f, w * 0.55f, y + h * 0.09f, w * 0.59f, y - h * 0.015f)
                }
                else -> {
                    moveTo(w * 0.445f, y)
                    cubicTo(w * 0.48f, y + h * 0.045f, w * 0.52f, y + h * 0.045f, w * 0.555f, y)
                }
            }
        }
        drawPath(
            mouth,
            color = eyeColor,
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = w * 0.035f, cap = StrokeCap.Round)
        )

        // Маленький блик делает взгляд менее похожим на две нарисованные точки.
        if (blink > 0.5f) {
            drawCircle(Color.White.copy(alpha = 0.8f), w * 0.018f,
                androidx.compose.ui.geometry.Offset(leftEye.x - w * 0.018f, leftEye.y - h * 0.018f))
            drawCircle(Color.White.copy(alpha = 0.8f), w * 0.018f,
                androidx.compose.ui.geometry.Offset(rightEye.x - w * 0.018f, rightEye.y - h * 0.018f))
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
    onSend: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) onListenError("Нужно разрешение на микрофон для голосового режима.")
    }
    val recognizer = remember(context) {
        if (SpeechRecognizer.isRecognitionAvailable(context)) SpeechRecognizer.createSpeechRecognizer(context) else null
    }
    val tts = remember(context) { TextToSpeech(context) {} }
    DisposableEffect(recognizer) { onDispose { recognizer?.destroy() } }
    DisposableEffect(tts) { onDispose { tts.stop(); tts.shutdown() } }
    DisposableEffect(recognizer) {
        recognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: android.os.Bundle?) { onListeningChanged(true) }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { onListeningChanged(false) }
            override fun onError(errorCode: Int) {
                onListeningChanged(false)
                onListenError(when (errorCode) {
                    SpeechRecognizer.ERROR_NO_MATCH -> "Не расслышал. Попробуй ещё раз."
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Не услышал речь."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Нет разрешения на микрофон."
                    else -> "Распознавание не удалось. Попробуй ещё раз."
                })
            }
            override fun onResults(results: android.os.Bundle?) {
                onListeningChanged(false)
                results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let(onRecognized)
            }
            override fun onPartialResults(partialResults: android.os.Bundle?) {}
            override fun onEvent(eventType: Int, params: android.os.Bundle?) {}
        })
        onDispose { }
    }
    LaunchedEffect(reply) {
        if (reply.isNotBlank()) {
            tts.language = Locale("ru", "RU")
            tts.speak(reply, TextToSpeech.QUEUE_FLUSH, null, "flamer_voice_reply")
        }
    }
    Column(
        modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Голосовой режим", color = White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
        Text("Говори с FLAMER — он распознает речь и озвучит ответ.", color = Muted, fontSize = 14.sp)
        Spacer(Modifier.height(4.dp))
        FlameBuddy(sending || listening, Modifier.size(145.dp), when {
            listening -> "listening"
            sending -> "thinking"
            reply.isNotBlank() -> "happy"
            else -> "calm"
        })
        Text(when {
            listening -> "Слушаю тебя…"
            sending -> "Обдумываю ответ…"
            reply.isNotBlank() -> "Ответ готов — слушай."
            else -> "Нажми на микрофон и говори."
        }, color = if (listening) Orange else White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Surface(color = Panel, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("ТВОЯ ФРАЗА", color = Orange, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text(draft.ifBlank { "Здесь появится распознанная речь." }, color = if (draft.isBlank()) Muted else White, fontSize = 15.sp)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = {
                if (recognizer == null) onListenError("На устройстве недоступно распознавание речи.")
                else if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ru-RU")
                        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                    }
                    recognizer.startListening(intent)
                } else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }, enabled = !sending, colors = ButtonDefaults.buttonColors(containerColor = Orange)) {
                Icon(if (listening) Icons.Default.MicOff else Icons.Default.Mic, null)
                Spacer(Modifier.width(8.dp)); Text(if (listening) "Слушаю" else "Говорить")
            }
            Button(onClick = onSend, enabled = draft.isNotBlank() && !sending, colors = ButtonDefaults.buttonColors(containerColor = Raised)) {
                Text(if (sending) "Жди…" else "Отправить")
            }
        }
        if (error.isNotBlank()) Text(error, color = Color(0xFFFF8A75), fontSize = 13.sp)
        if (reply.isNotBlank()) {
            Surface(color = Panel, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("ОТВЕТ FLAMER", color = Orange, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text(reply, color = White, fontSize = 14.sp, lineHeight = 21.sp)
                    TextButton(onClick = { tts.language = Locale("ru", "RU"); tts.speak(reply, TextToSpeech.QUEUE_FLUSH, null, "flamer_voice_repeat") }) {
                        Icon(Icons.Default.Mic, null); Spacer(Modifier.width(6.dp)); Text("Повторить голосом")
                    }
                }
            }
        }
        Text("Распознавание и озвучивание используют системные службы Android.", color = Muted, fontSize = 11.sp)
    }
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
        Text("FLAMER · 0.5.0", color = Muted, fontSize = 12.sp)
    }
}

private suspend fun sendToFlamerCore(message: String): String = withContext(Dispatchers.IO) {
    val base = BuildConfig.FLAMER_API_BASE_URL.trim().trimEnd('/')
    if (base.isBlank()) throw IllegalStateException("Адрес AI Core не задан.")
    val connection = (URL("$base/v1/chat").openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"; connectTimeout = 20000; readTimeout = 90000; doOutput = true
        setRequestProperty("Content-Type", "application/json; charset=utf-8")
    }
    try {
        val body = JSONObject().put("message", message).toString()
        connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        val status = connection.responseCode
        val stream = if (status in 200..299) connection.inputStream else connection.errorStream
        val responseText = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        val json = if (responseText.isNotBlank()) JSONObject(responseText) else JSONObject()
        if (status !in 200..299) throw IllegalStateException(json.optString("detail").ifBlank { "Ошибка сервера ($status)." })
        json.optString("reply").ifBlank { throw IllegalStateException("Сервер вернул пустой ответ.") }
    } finally { connection.disconnect() }
}
