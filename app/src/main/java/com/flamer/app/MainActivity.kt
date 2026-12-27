package com.flamer.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.media.MediaPlayer
import android.media.AudioAttributes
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
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.zIndex
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGestures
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
    var buddyGesture by remember { mutableStateOf("idle") }
    var buddyHint by remember { mutableStateOf<String?>(null) }
    var buddyX by remember { mutableFloatStateOf(-1f) }
    var buddyY by remember { mutableFloatStateOf(-1f) }
    var draggingBuddy by remember { mutableStateOf(false) }
    var expandedTerm by remember { mutableStateOf(false) }
    var movingToCorner by remember { mutableStateOf(false) }
    val smartTerm = remember(lastAssistant) { findExplainableTerm(lastAssistant.orEmpty()) }
    val termHintVisible = smartTerm != null && !sending && typingTarget == null

    LaunchedEffect(termHintVisible) {
        if (!termHintVisible) expandedTerm = false
    }

    LaunchedEffect(lastAssistant) {
        if (lastAssistant != null) {
            typingTarget = lastAssistant
            typingText = ""
            var i = 0
            while (i < lastAssistant.length) {
                val next = (i + 2).coerceAtMost(lastAssistant.length)
                typingText = lastAssistant.substring(0, next)
                i = next
                kotlinx.coroutines.delay(11)
            }
            kotlinx.coroutines.delay(220)
            typingTarget = null
            typingText = ""
        } else {
            typingTarget = null
            typingText = ""
        }
    }

    val isTypingReply = typingTarget != null && typingTarget == lastAssistant && !sending
    val isDocked = sending || isTypingReply

    LaunchedEffect(sending, isTypingReply, lastAssistant) {
        if (sending) {
            movingToCorner = true
            buddyHint = "Уже бегу…"
            buddyGesture = "curious"
            kotlinx.coroutines.delay(850L)
            if (sending) buddyGesture = "thinking"
            kotlinx.coroutines.delay(1050L)
            if (sending) buddyGesture = "thinking_hard"
            kotlinx.coroutines.delay(1200L)
            if (sending) buddyGesture = "searching"
        } else {
            movingToCorner = false
            buddyHint = null
            buddyGesture = if (isTypingReply) "talking"
                else lastAssistant?.let { gestureForText(it) } ?: "idle"
        }
    }

    LaunchedEffect(buddyHint) {
        if (buddyHint != null) {
            kotlinx.coroutines.delay(4200)
            buddyHint = null
            buddyGesture = lastAssistant?.let { gestureForText(it) } ?: "idle"
        }
    }

    Column(modifier.fillMaxSize().imePadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("FLAMER", color = White, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.4.sp)
                Text("ТВОЙ ИИ-КОМПАНЬОН", color = Muted, fontSize = 9.sp, letterSpacing = 1.5.sp)
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onNew) { Icon(Icons.Default.Add, "Новый чат", tint = White) }
        }

        val messages = chat?.messages.orEmpty()
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val maxX = (maxWidth - 86.dp).value.coerceAtLeast(0f)
            val maxY = (maxHeight - 86.dp).value.coerceAtLeast(0f)
            val density = androidx.compose.ui.platform.LocalDensity.current
            val listState = androidx.compose.foundation.lazy.rememberLazyListState()

            LaunchedEffect(maxX, maxY) {
                // Home position: bottom-right corner.
                buddyX = (maxX - 2f).coerceAtLeast(0f)
                buddyY = (maxY - 2f).coerceAtLeast(0f)
            }

            LaunchedEffect(isDocked, termHintVisible, draggingBuddy, maxX, maxY, messages.size) {
                if (isDocked || termHintVisible) {
                    // Thinking and contextual hints happen at his home spot, bottom-right.
                    buddyX = (maxX - 2f).coerceAtLeast(0f)
                    buddyY = (maxY - 2f).coerceAtLeast(0f)
                } else if (!draggingBuddy) {
                    buddyX = (maxX - 2f).coerceAtLeast(0f)
                    buddyY = (maxY - 2f).coerceAtLeast(0f)
                    while (true) {
                        // Frequent little pet-like behaviors, staying close to his home corner.
                        kotlinx.coroutines.delay(kotlin.random.Random.nextLong(1500L, 3000L))
                        if (!isDocked && !termHintVisible && !draggingBuddy) {
                            val action = listOf("sniff", "explore", "alert", "groom", "rest", "curious", "binky", "peek", "wiggle", "stretch", "bounce", "dance", "yawn", "tilt", "look", "playful", "shy", "happy", "surprised", "laugh", "wink").random()
                            buddyGesture = action

                            // Short explorations around the bottom-right home area only.
                            val roamX = (maxX - 112f).coerceAtLeast(0f)
                            val roamY = (maxY - 126f).coerceAtLeast(0f)
                            val nextX = roamX + kotlin.random.Random.nextFloat() * (maxX - roamX).coerceAtLeast(0f)
                            val nextY = roamY + kotlin.random.Random.nextFloat() * (maxY - roamY).coerceAtLeast(0f)
                            if (action in listOf("explore", "sniff", "binky", "curious", "alert", "peek", "wiggle", "bounce", "dance", "playful", "look")) {
                                buddyX = nextX
                                buddyY = nextY
                            }

                            val actionDuration = when (action) {
                                "binky" -> 1050L
                                "explore" -> 1800L
                                "sniff" -> 1450L
                                "groom" -> 1750L
                                "rest" -> 2300L
                                "alert" -> 1200L
                                "peek" -> 1000L
                                "wiggle" -> 900L
                                "stretch" -> 1900L
                                "bounce" -> 950L
                                "dance" -> 2100L
                                "yawn" -> 1700L
                                "tilt" -> 1200L
                                "look" -> 1100L
                                "playful" -> 1450L
                                "shy" -> 1600L
                                "happy" -> 1300L
                                "surprised" -> 950L
                                "laugh" -> 1250L
                                "wink" -> 900L
                                else -> 1500L
                            }

                            // Spontaneous remarks stay occasional and only appear in the buddy bubble.
                            if (messages.isNotEmpty() && buddyHint == null &&
                                kotlin.random.Random.nextFloat() < if (action in listOf("curious", "alert", "playful", "happy", "surprised")) 0.24f else 0.08f) {
                                buddyHint = listOf(
                                    "О, что это у нас? 👀",
                                    "Погоди… хочу кое-что проверить.",
                                    "Кажется, я заметил интересную штуку!",
                                    "Хм. Любопытно получается.",
                                    "Так-так, дай-ка посмотрю поближе.",
                                    "У меня тут появилась мысль!",
                                    "Ой, кажется, я кое-что понял!",
                                    "А если посмотреть с другой стороны?",
                                    "Мне надо это исследовать!",
                                    "Ха! Вот это интересно!"
                                ).random()
                            }
                            kotlinx.coroutines.delay(actionDuration)
                            if (!isDocked && !termHintVisible && !draggingBuddy) {
                                buddyGesture = if (kotlin.random.Random.nextFloat() < 0.10f) "sleepy" else "calm"
                            }
                        }
                    }
                }
            }

            val animatedX by animateFloatAsState(
                targetValue = buddyX.coerceIn(0f, maxX),
                animationSpec = tween(if (draggingBuddy) 0 else if (isDocked || termHintVisible) 1200 else 1450, easing = FastOutSlowInEasing),
                label = "flamer_roam_x"
            )
            val animatedY by animateFloatAsState(
                targetValue = buddyY.coerceIn(0f, maxY),
                animationSpec = tween(if (draggingBuddy) 0 else if (isDocked || termHintVisible) 1200 else 1450, easing = FastOutSlowInEasing),
                label = "flamer_roam_y"
            )

            if (messages.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        Text("Привет. Я FLAMER.", color = White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                        Text("Коснись Огонька или напиши мне.", color = Muted, fontSize = 14.sp)
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().padding(horizontal = 17.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(17.dp),
                    contentPadding = PaddingValues(top = if (isDocked || termHintVisible) 142.dp else 12.dp, bottom = 22.dp)
                ) {
                    itemsIndexed(messages) { index, msg ->
                        if (msg.user) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                Surface(
                                    color = Color(0xFF25272D),
                                    shape = RoundedCornerShape(22.dp)
                                ) {
                                    Text(msg.text, color = Color(0xFFE7E7E9), fontSize = 15.sp, lineHeight = 23.sp,
                                        modifier = Modifier.widthIn(max = 300.dp).padding(horizontal = 17.dp, vertical = 13.dp))
                                }
                            }
                        } else {
                            Column(Modifier.fillMaxWidth().padding(end = 24.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(7.dp).clip(CircleShape).background(Orange))
                                    Spacer(Modifier.width(8.dp))
                                    Text("FLAMER", color = Color(0xFFE7B09A), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.0.sp)
                                }
                                Spacer(Modifier.height(7.dp))
                                val shownText = if (index == messages.lastIndex && typingTarget == msg.text) typingText else msg.text
                                MarkdownAssistantText(shownText)
                            }
                        }
                    }
                    if (sending) {
                        item {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                                Text("Огонёк думает", color = Muted, fontSize = 13.sp)
                                Spacer(Modifier.width(8.dp))
                                Text("•••", color = Orange, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                LaunchedEffect(messages.size, sending) {
                    val lastIndex = messages.lastIndex + if (sending) 1 else 0
                    if (lastIndex >= 0) listState.animateScrollToItem(lastIndex)
                }
            }

            if (termHintVisible && smartTerm != null) {
                Column(
                    Modifier.align(Alignment.TopEnd).padding(top = 7.dp, end = 8.dp).widthIn(max = 255.dp).zIndex(8f),
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        color = Color(0xFF292B31),
                        shape = RoundedCornerShape(topStart = 17.dp, topEnd = 17.dp, bottomStart = 17.dp, bottomEnd = 5.dp),
                        shadowElevation = 5.dp,
                        modifier = Modifier.clickable { expandedTerm = !expandedTerm }
                    ) {
                        Column(Modifier.padding(horizontal = 13.dp, vertical = 10.dp)) {
                            Text("Хм, «" + smartTerm.first + "»…", color = Color(0xFFFFC5A8), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Text(if (expandedTerm) "Скрыть объяснение" else "Могу объяснить, что это такое  ↗",
                                color = Color(0xFFE6E6E8), fontSize = 12.sp, lineHeight = 17.sp)
                        }
                    }
                    if (expandedTerm) {
                        Surface(color = Color(0xFF202228), shape = RoundedCornerShape(15.dp), shadowElevation = 5.dp) {
                            Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text(smartTerm.first, color = Color(0xFFFFC5A8), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                Text(smartTerm.second, color = Color(0xFFE1E2E5), fontSize = 12.sp, lineHeight = 18.sp)
                            }
                        }
                    }
                }
            }

            if (buddyHint != null) {
                val bubbleX = (animatedX - 138f).coerceAtLeast(4f)
                val bubbleY = (animatedY - 78f).coerceAtLeast(4f)
                Box(
                    modifier = Modifier
                        .offset(x = bubbleX.dp, y = bubbleY.dp)
                        .widthIn(max = 224.dp)
                        .zIndex(6f)
                ) {
                    Surface(
                        color = Color(0xFF292B32),
                        shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 6.dp),
                        shadowElevation = 8.dp
                    ) {
                        Text(
                            buddyHint!!,
                            color = White,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp)
                        )
                    }
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .offset(x = (-9).dp, y = 4.dp)
                            .size(11.dp)
                            .graphicsLayer { rotationZ = 45f }
                            .background(Color(0xFF292B32))
                    )
                }
            }

            Box(
                modifier = Modifier
                    .offset(x = animatedX.dp, y = animatedY.dp)
                    .size(82.dp)
                    .zIndex(5f)
                    .pointerInput(maxX, maxY) {
                        detectDragGestures(
                            onDragStart = { draggingBuddy = true },
                            onDragEnd = {
                                draggingBuddy = false
                                buddyX = maxX
                                buddyY = (maxY - 8f).coerceAtLeast(8f)
                            },
                            onDragCancel = {
                                draggingBuddy = false
                                buddyX = maxX
                                buddyY = (maxY - 8f).coerceAtLeast(8f)
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                val dx = with(density) { dragAmount.x.toDp().value }
                                val dy = with(density) { dragAmount.y.toDp().value }
                                buddyX = (buddyX + dx).coerceIn(0f, maxX)
                                buddyY = (buddyY + dy).coerceIn(0f, maxY)
                            }
                        )
                    }
                    .clickable {
                        val lines = listOf(
                            "О! Ты меня заметил 😄",
                            "Я тут кое-что обдумывал. Есть идея!",
                            "Хочешь, покажу, что мне показалось интересным?",
                            "Я слушаю. И мне правда любопытно.",
                            "Кажется, мы можем копнуть глубже 👀"
                        )
                        buddyHint = lines.random()
                        buddyGesture = "curious"
                    },
                contentAlignment = Alignment.Center
            ) {
                FlameBuddy(sending || isTypingReply, Modifier.fillMaxSize(), buddyGesture, isTypingReply)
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
private fun MarkdownAssistantText(raw: String) {
    val lines = raw.replace("\r\n", "\n").split("\n")
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        var index = 0
        while (index < lines.size) {
            val line = lines[index].trimEnd()
            if (line.trim().startsWith(96.toChar().toString().repeat(3))) {
                val fence = line.trim().removePrefix(96.toChar().toString().repeat(3)).trim()
                val language = fence.substringBefore(" ").ifBlank { "code" }
                index++
                val codeLines = mutableListOf<String>()
                while (index < lines.size && !lines[index].trim().startsWith(96.toChar().toString().repeat(3))) {
                    codeLines.add(lines[index])
                    index++
                }
                if (index < lines.size) index++
                CodeSnippetCard(language, codeLines.joinToString("\n"))
            } else {
                when {
                    line.isBlank() -> Spacer(Modifier.height(3.dp))
                    line.startsWith("### ") -> Text(formatAssistantInline(line.removePrefix("### ")), color = Color(0xFFF0D6CA), fontSize = 16.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold)
                    line.startsWith("## ") -> Text(formatAssistantInline(line.removePrefix("## ")), color = White, fontSize = 19.sp, lineHeight = 27.sp, fontWeight = FontWeight.SemiBold)
                    line.startsWith("# ") -> Text(formatAssistantInline(line.removePrefix("# ")), color = White, fontSize = 21.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold)
                    line.startsWith(">") -> Surface(color = Color(0xFF1B1D22), shape = RoundedCornerShape(9.dp)) {
                        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.Top) {
                            Box(Modifier.width(3.dp).height(28.dp).clip(CircleShape).background(Orange))
                            Spacer(Modifier.width(9.dp))
                            Text(formatAssistantInline(line.removePrefix(">").trim()), color = Color(0xFFD8DADE), fontSize = 14.sp, lineHeight = 21.sp)
                        }
                    }
                    line.startsWith("- ") || line.startsWith("* ") || line.startsWith("• ") -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                        Text("•", color = Orange, fontSize = 17.sp, modifier = Modifier.padding(end = 9.dp))
                        Text(formatAssistantInline(line.drop(2)), color = Color(0xFFE6E6E8), fontSize = 15.sp, lineHeight = 25.sp, modifier = Modifier.weight(1f))
                    }
                    else -> {
                        val prefix = line.takeWhile { it.isDigit() || it == '.' || it == ')' }
                        if (prefix.isNotBlank() && prefix.any { it.isDigit() } && prefix.length <= 5 && line.drop(prefix.length).startsWith(" ")) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                                Text(prefix, color = Orange, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 9.dp))
                                Text(formatAssistantInline(line.drop(prefix.length).trimStart()), color = Color(0xFFE6E6E8), fontSize = 15.sp, lineHeight = 25.sp, modifier = Modifier.weight(1f))
                            }
                        } else {
                            Text(formatAssistantInline(line), color = Color(0xFFE6E6E8), fontSize = 15.sp, lineHeight = 25.sp)
                        }
                    }
                }
                index++
            }
        }
    }
}

@Composable
private fun CodeSnippetCard(language: String, code: String) {
    val clipboard = LocalClipboardManager.current
    Surface(
        color = Color(0xFF17191E),
        shape = RoundedCornerShape(13.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF30333A))
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().background(Color(0xFF202329)).padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(language.uppercase(), color = Color(0xFFB7BAC2), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                Spacer(Modifier.weight(1f))
                TextButton(
                    onClick = { clipboard.setText(AnnotatedString(code)) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text("Копировать", color = Color(0xFFE2A98F), fontSize = 11.sp)
                }
            }
            SelectionContainer {
                Text(
                    highlightCode(code),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 11.dp),
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    fontFamily = FontFamily.Monospace,
                    softWrap = false
                )
            }
        }
    }
}

private fun highlightCode(code: String): AnnotatedString {
    val pattern = Regex(
        "\"\"\"[\\s\\S]*?\"\"\"|\\\"(?:\\\\.|[^\\\"\\\\])*\\\"|'(?:\\\\.|[^'\\\\])*'|//[^\\n]*|#[^\\n]*|\\b(?:fun|val|var|class|object|interface|return|if|else|when|for|while|suspend|private|public|const|import|package|from|as|def|async|await|try|catch|throw|new|let|function|true|false|null|None|self|this)\\b|\\b\\d+(?:\\.\\d+)?\\b"
    )
    return buildAnnotatedString {
        append(code)
        pattern.findAll(code).forEach { match ->
            val token = match.value
            val color = when {
                token.startsWith("//") || token.startsWith("#") -> Color(0xFF7F9B83)
                token.startsWith("\"") || token.startsWith("'") -> Color(0xFFCEAA79)
                token.firstOrNull()?.isDigit() == true -> Color(0xFFB69AD8)
                token in setOf("true", "false", "null", "None") -> Color(0xFFE49A9A)
                else -> Color(0xFF83B8D5)
            }
            addStyle(SpanStyle(color = color), match.range.first, match.range.last + 1)
        }
    }
}

private fun formatAssistantInline(source: String): AnnotatedString = buildAnnotatedString {
    var index = 0
    val codeMarker = 96.toChar().toString()
    while (index < source.length) {
        val marker = when {
            source.startsWith("**", index) -> "**"
            source.startsWith(codeMarker, index) -> codeMarker
            source.startsWith("*", index) -> "*"
            else -> null
        }
        if (marker == null) {
            append(source[index])
            index++
        } else {
            val end = source.indexOf(marker, index + marker.length)
            if (end < 0) {
                append(source[index])
                index++
            } else {
                val style = when (marker) {
                    "**" -> SpanStyle(fontWeight = FontWeight.Bold)
                    codeMarker -> SpanStyle(fontFamily = FontFamily.Monospace, color = Color(0xFFFFC08F), background = Raised)
                    else -> SpanStyle(fontStyle = FontStyle.Italic)
                }
                pushStyle(style)
                append(source.substring(index + marker.length, end))
                pop()
                index = end + marker.length
            }
        }
    }
}



@Composable
private fun FlameBuddy(
    thinking: Boolean,
    modifier: Modifier = Modifier,
    mood: String = if (thinking) "thinking" else "calm",
    mouthTalking: Boolean = false
) {
    val transition = rememberInfiniteTransition(label = "flamer_alive")
    val phase by transition.animateFloat(
        0f, (2f * Math.PI).toFloat(),
        infiniteRepeatable(tween(
            durationMillis = when (mood) {
                "excited", "happy" -> 1900
                "talking", "explaining", "teach", "presenting" -> 1250
                "thinking", "thinking_hard", "curious", "idea" -> 3400
                "listening" -> 3900
                "binky" -> 760
                "groom", "sniff", "stretch", "yawn", "shy" -> 1800
                "explore", "alert", "peek", "wiggle", "tilt", "look" -> 1350
                "bounce", "surprised", "laugh" -> 850
                "dance", "playful", "happy" -> 1150
                "wink" -> 2200
                "rest" -> 6200
                else -> 4600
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
    val speaking = mouthTalking || mood in setOf("talking", "listening", "explaining", "teach", "presenting")
    val mouthOpen = if (speaking) 0.045f + mouthPulse * 0.105f else if (mood in setOf("excited", "surprised", "celebrate", "success")) 0.10f else 0.035f
    val pose = GESTURE_POSES[mood] ?: GESTURE_POSES["idle"]!!
    val leftX by animateFloatAsState(pose.lx, animationSpec = spring(dampingRatio = 0.82f, stiffness = 145f), label = "left_hand_x")
    val leftY by animateFloatAsState(pose.ly, animationSpec = spring(dampingRatio = 0.82f, stiffness = 145f), label = "left_hand_y")
    val rightX by animateFloatAsState(pose.rx, animationSpec = spring(dampingRatio = 0.82f, stiffness = 145f), label = "right_hand_x")
    val rightY by animateFloatAsState(pose.ry, animationSpec = spring(dampingRatio = 0.82f, stiffness = 145f), label = "right_hand_y")
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val bobAmount = when (mood) {
            "binky", "celebrate", "celebration" -> 0.040f
            "rest", "sleepy", "tired" -> 0.002f
            "sniff", "groom", "alert", "peek", "look", "tilt" -> 0.004f
            "wiggle", "dance", "playful" -> 0.026f
            "bounce", "surprised" -> 0.045f
            "stretch" -> 0.012f
            "yawn", "shy" -> 0.003f
            "excited", "happy", "laugh" -> 0.020f
            else -> 0.008f
        }
        val bob = wave * h * bobAmount
        val cx = w * 0.5f + wave2 * w * 0.006f
        val bodyTop = h * 0.035f + bob
        val eyeColor = Color(0xFF54271F)
        val glowAlpha = when (mood) {
            "thinking", "thinking_hard", "analyze", "searching" -> 0.25f
            "talking", "listening", "explaining", "teach", "presenting" -> 0.30f
            "excited", "happy", "laugh", "playful", "dance", "bounce", "celebrate", "success", "welcome" -> 0.38f
            else -> 0.20f
        }
        drawCircle(Color(0xFFFF7139).copy(alpha = glowAlpha), w * (0.48f + wave * 0.010f), androidx.compose.ui.geometry.Offset(cx, h * 0.55f + bob))
        drawCircle(Color(0xFFFFB36B).copy(alpha = 0.10f), w * 0.34f, androidx.compose.ui.geometry.Offset(cx, h * 0.55f + bob))

        // Arms are separate animated limbs, not static decorations.
        val shoulderY = h * 0.62f + bob
        val leftShoulder = androidx.compose.ui.geometry.Offset(w * 0.22f, shoulderY)
        val rightShoulder = androidx.compose.ui.geometry.Offset(w * 0.78f, shoulderY)
        val leftHand = androidx.compose.ui.geometry.Offset(w * (leftX + wave * if (mood in setOf("wave", "greeting", "celebrate", "goodbye")) 0.018f else 0.0008f), h * (leftY + bob / h))
        val rightHand = androidx.compose.ui.geometry.Offset(w * (rightX + wave2 * if (mood in setOf("wave", "greeting", "goodbye")) 0.018f else 0.0008f), h * (rightY + bob / h))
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

        val eyeY = h * (if (mood in setOf("thinking", "thinking_hard", "analyze", "curious", "look", "tilt")) 0.525f else 0.55f) + bob
        val eyeW = w * when (mood) {
            "surprised", "alert", "bounce" -> 0.115f
            "curious", "peek", "look", "shy" -> 0.112f
            "happy", "excited", "laugh", "binky", "playful" -> 0.108f
            "sleepy", "rest", "tired" -> 0.095f
            else -> 0.105f
        }
        val eyeMoodScale = when (mood) {
            "surprised", "alert", "curious", "peek", "look", "bounce" -> 1.22f
            "happy", "excited", "laugh", "binky", "playful", "dance" -> 0.72f
            "shy", "wink" -> 0.62f
            "sleepy", "rest", "tired" -> 0.42f
            else -> 1f
        }
        val eyeH = (h * 0.11f * blink * eyeMoodScale).coerceAtLeast(h * 0.012f)
        val eyeOffset = when (mood) {
            "happy", "excited", "celebrate", "success", "laugh", "binky" -> h * 0.015f
            "curious", "peek", "look", "tilt" -> -h * 0.006f
            "shy" -> h * 0.012f
            else -> 0f
        }
        val leftEye = androidx.compose.ui.geometry.Offset(w * 0.385f, eyeY + eyeOffset)
        val rightEye = androidx.compose.ui.geometry.Offset(w * 0.615f, eyeY + eyeOffset)
        val leftEyeW = eyeW * if (mood in setOf("curious", "peek", "confused", "shy")) 0.92f else 1f
        val rightEyeW = eyeW * if (mood in setOf("curious", "peek", "confused", "wink", "look")) 1.12f else 1f
        drawOval(eyeColor, androidx.compose.ui.geometry.Offset(leftEye.x - leftEyeW / 2f, leftEye.y - eyeH / 2f), androidx.compose.ui.geometry.Size(leftEyeW, eyeH))
        drawOval(eyeColor, androidx.compose.ui.geometry.Offset(rightEye.x - rightEyeW / 2f, rightEye.y - eyeH / 2f), androidx.compose.ui.geometry.Size(rightEyeW, eyeH))

        // Tiny eyebrows make the same flame face read as curious, surprised, worried or focused.
        val browColor = Color(0xFF71352A)
        val browY = eyeY - h * 0.095f
        val leftBrow = Path().apply {
            when (mood) {
                "surprised", "alert", "peek", "bounce" -> {
                    moveTo(w * 0.30f, browY + h * 0.012f)
                    quadraticTo(w * 0.385f, browY - h * 0.055f, w * 0.47f, browY + h * 0.005f)
                }
                "confused", "curious", "thinking", "thinking_hard", "idea", "look", "tilt" -> {
                    moveTo(w * 0.30f, browY + h * 0.025f)
                    quadraticTo(w * 0.39f, browY - h * 0.035f, w * 0.47f, browY + h * 0.012f)
                }
                "sad", "apologize", "tired" -> {
                    moveTo(w * 0.30f, browY - h * 0.015f)
                    quadraticTo(w * 0.39f, browY + h * 0.045f, w * 0.47f, browY + h * 0.025f)
                }
                else -> {
                    moveTo(w * 0.31f, browY + h * 0.018f)
                    quadraticTo(w * 0.39f, browY - h * 0.012f, w * 0.47f, browY + h * 0.018f)
                }
            }
        }
        val rightBrow = Path().apply {
            when (mood) {
                "curious", "peek", "confused", "thinking", "thinking_hard", "idea", "look", "tilt" -> {
                    moveTo(w * 0.53f, browY - h * 0.025f)
                    quadraticTo(w * 0.62f, browY - h * 0.075f, w * 0.70f, browY - h * 0.005f)
                }
                "surprised", "alert", "bounce" -> {
                    moveTo(w * 0.53f, browY + h * 0.005f)
                    quadraticTo(w * 0.615f, browY - h * 0.055f, w * 0.70f, browY + h * 0.012f)
                }
                "sad", "apologize", "tired" -> {
                    moveTo(w * 0.53f, browY + h * 0.025f)
                    quadraticTo(w * 0.62f, browY + h * 0.045f, w * 0.70f, browY - h * 0.015f)
                }
                else -> {
                    moveTo(w * 0.53f, browY + h * 0.018f)
                    quadraticTo(w * 0.61f, browY - h * 0.012f, w * 0.69f, browY + h * 0.018f)
                }
            }
        }
        val browStroke = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.022f, cap = StrokeCap.Round)
        drawPath(leftBrow, browColor, style = browStroke)
        drawPath(rightBrow, browColor, style = browStroke)

        if (mood in setOf("happy", "excited", "curious", "peek", "binky", "laugh", "playful", "shy", "dance")) {
            drawCircle(Color(0xFFFF806B).copy(alpha = 0.24f), w * 0.045f, androidx.compose.ui.geometry.Offset(w * 0.29f, h * 0.66f + bob))
            drawCircle(Color(0xFFFF806B).copy(alpha = 0.24f), w * 0.045f, androidx.compose.ui.geometry.Offset(w * 0.71f, h * 0.66f + bob))
        }

        val mouthY = h * 0.70f + bob
        if (speaking || mood in setOf("excited", "surprised", "celebrate", "success", "laugh", "bounce", "happy", "playful")) {
            drawOval(eyeColor, androidx.compose.ui.geometry.Offset(w * 0.455f, mouthY - h * mouthOpen * 0.35f), androidx.compose.ui.geometry.Size(w * 0.09f, h * mouthOpen))
            drawOval(Color(0xFFFFA18A), androidx.compose.ui.geometry.Offset(w * 0.475f, mouthY + h * mouthOpen * 0.16f), androidx.compose.ui.geometry.Size(w * 0.05f, h * mouthOpen * 0.24f))
        } else {
            val smile = Path().apply {
                moveTo(w * 0.43f, mouthY)
                if (mood in setOf("sad", "apologize", "tired", "sleepy", "rest", "yawn")) {
                    cubicTo(w * 0.47f, mouthY - h * 0.045f, w * 0.54f, mouthY - h * 0.045f, w * 0.58f, mouthY)
                } else if (mood in setOf("confused", "unsure", "shy", "tilt")) {
                    cubicTo(w * 0.47f, mouthY + h * 0.035f, w * 0.54f, mouthY + h * 0.005f, w * 0.58f, mouthY + h * 0.025f)
                } else {
                    cubicTo(w * 0.47f, mouthY + h * 0.065f, w * 0.54f, mouthY + h * 0.065f, w * 0.58f, mouthY)
                }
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
    var playbackGeneration by remember { mutableIntStateOf(0) }
    var activePlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var ttsReady by remember { mutableStateOf(false) }
    val latestActive by rememberUpdatedState(active)
    val latestSending by rememberUpdatedState(sending)
    val recognizer = remember(context) {
        if (SpeechRecognizer.isRecognitionAvailable(context)) SpeechRecognizer.createSpeechRecognizer(context) else null
    }
    val tts = remember(context) {
        TextToSpeech(context) { status -> ttsReady = status == TextToSpeech.SUCCESS }
    }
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
                try {
                    recognizer.cancel()
                    recognizer.startListening(intent)
                    latestListening(true)
                } catch (_: Exception) {
                    latestError("Не удалось включить микрофон. Коснись Огонька ещё раз.")
                }
            } else if (recognizer == null) {
                latestError("На устройстве недоступно распознавание речи.")
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            active = true
            lastSpokenReply = reply
            latestError("")
        } else {
            latestError("Нужно разрешение на микрофон для голосового режима.")
        }
    }

    fun beginConversation() {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            active = true
            lastSpokenReply = reply
            latestError("")
        } else {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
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
                        latestError("Микрофон прервал запись. Перезапускаю прослушивание…")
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
        onDispose {
            recognizer?.cancel()
            recognizer?.destroy()
        }
    }

    LaunchedEffect(active, sending, reply, playbackGeneration) {
        if (!active) {
            recognizer?.cancel()
            latestListening(false)
            speaking = false
            return@LaunchedEffect
        }
        if (sending) {
            lastSpokenReply = ""
            recognizer?.cancel()
            tts.stop()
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
            kotlinx.coroutines.delay(180)
            startListening()
            return@LaunchedEffect
        }

        val thisPlayback = playbackGeneration
        lastSpokenReply = reply
        recognizer?.cancel()
        latestListening(false)
        speaking = true
        latestError("")
        try {
            // Piper neural voice is primary; Android TTS is only the emergency fallback.
            val speechChunks = splitSpeechText(reply, 900)
            for ((index, chunk) in speechChunks.withIndex()) {
                if (playbackGeneration != thisPlayback) throw CancellationException("Playback interrupted")
                var playedWithPiper = false
                var audioFile: File? = null
                try {
                    audioFile = requestEdgeVoice(context, chunk)
                    kotlinx.coroutines.withTimeout(120000L) {
                        kotlinx.coroutines.suspendCancellableCoroutine<Unit> { continuation ->
                            val player = MediaPlayer()
                            activePlayer = player
                            player.setAudioAttributes(
                                AudioAttributes.Builder()
                                    .setUsage(AudioAttributes.USAGE_MEDIA)
                                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                    .build()
                            )
                            player.setOnPreparedListener { prepared ->
                                if (playbackGeneration == thisPlayback && continuation.isActive) prepared.start()
                                else {
                                    try { prepared.release() } catch (_: Exception) {}
                                    if (continuation.isActive) continuation.resumeWith(Result.failure(CancellationException("Playback interrupted")))
                                }
                            }
                            player.setOnCompletionListener { completed ->
                                try { completed.release() } catch (_: Exception) {}
                                activePlayer = null
                                if (continuation.isActive) continuation.resume(Unit)
                            }
                            player.setOnErrorListener { failed, what, extra ->
                                try { failed.release() } catch (_: Exception) {}
                                activePlayer = null
                                if (continuation.isActive) continuation.resumeWith(Result.failure(
                                    IllegalStateException("Piper audio playback failed ($what/$extra)")
                                ))
                                true
                            }
                            try {
                                player.setDataSource(audioFile!!.absolutePath)
                                player.prepareAsync()
                            } catch (error: Exception) {
                                try { player.release() } catch (_: Exception) {}
                                activePlayer = null
                                if (continuation.isActive) continuation.resumeWith(Result.failure(error))
                            }
                            continuation.invokeOnCancellation {
                                try { player.stop() } catch (_: Exception) {}
                                try { player.release() } catch (_: Exception) {}
                                activePlayer = null
                            }
                        }
                    }
                    playedWithPiper = true
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    latestError("Piper временно недоступен — использую резервный голос Android.")
                    if (!ttsReady) {
                        var waitCount = 0
                        while (!ttsReady && waitCount < 50) {
                            kotlinx.coroutines.delay(100)
                            waitCount++
                        }
                    }
                    if (!ttsReady) throw IllegalStateException("Не запустился ни Piper, ни резервный синтезатор Android.")
                    val languageResult = tts.setLanguage(Locale("ru", "RU"))
                    if (languageResult == TextToSpeech.LANG_MISSING_DATA || languageResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                        throw IllegalStateException("На устройстве не установлены русские голосовые данные.")
                    }
                    tts.setSpeechRate(0.94f)
                    tts.setPitch(1.05f)
                    kotlinx.coroutines.withTimeout(35000L) {
                        kotlinx.coroutines.suspendCancellableCoroutine<Unit> { continuation ->
                            val utteranceId = "flamer_android_fallback_${thisPlayback}_${index}"
                            tts.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
                                override fun onStart(utteranceId: String?) {}
                                override fun onDone(utteranceId: String?) {
                                    if (continuation.isActive) continuation.resume(Unit)
                                }
                                override fun onError(utteranceId: String?) {
                                    if (continuation.isActive) continuation.resumeWith(Result.failure(
                                        IllegalStateException("Резервный голос Android не смог произнести фрагмент.")
                                    ))
                                }
                                override fun onStop(utteranceId: String?, interrupted: Boolean) {
                                    if (continuation.isActive) continuation.resumeWith(Result.failure(CancellationException("Озвучка остановлена.")))
                                }
                            })
                            val result = tts.speak(chunk, if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, utteranceId)
                            if (result == TextToSpeech.ERROR && continuation.isActive) {
                                continuation.resumeWith(Result.failure(IllegalStateException("Android отклонил запуск синтеза речи.")))
                            }
                            continuation.invokeOnCancellation { tts.stop() }
                        }
                    }
                } finally {
                    try { audioFile?.delete() } catch (_: Exception) {}
                    if (activePlayer?.isPlaying == false) activePlayer = null
                }
                if (playedWithPiper) latestError("")
            }
            latestError("")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (playbackGeneration != thisPlayback) throw CancellationException("Playback interrupted")
            latestError("Не удалось озвучить ответ: " + (e.message ?: e.javaClass.simpleName))
        } finally {
            speaking = false
            if (latestActive && playbackGeneration == thisPlayback) {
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
        Text(if (active) "Разговор с Огоньком" else "Голосовой разговор", color = White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(20.dp))
        FlameBuddy(
            sending || listening || speaking,
            Modifier.size(230.dp).clickable {
                if (!active) {
                    beginConversation()
                } else if (speaking) {
                    playbackGeneration++
                    try { activePlayer?.stop() } catch (_: Exception) {}
                    tts.stop()
                    recognizer?.cancel()
                    latestListening(false)
                } else if (!sending && !listening) {
                    startListening()
                }
            },
            when {
                sending -> "thinking_hard"
                speaking -> "talking"
                listening -> "listening"
                active -> "greeting"
                else -> "idle"
            },
            speaking
        )
        Spacer(Modifier.height(12.dp))
        Text(
            when {
                !active -> "Коснись Огонька, чтобы начать"
                listening -> "Слушаю тебя…"
                sending -> "Думаю над ответом…"
                speaking -> "Говорю. Коснись меня, чтобы перебить"
                else -> "Я рядом. Говори или коснись Огонька"
            },
            color = if (listening) Orange else White,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(14.dp))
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
            Text(error, color = Color(0xFFFF8A75), fontSize = 12.sp, lineHeight = 17.sp)
        }
        Spacer(Modifier.height(14.dp))
        Button(
            onClick = {
                if (active) {
                    active = false
                    playbackGeneration++
                    try { activePlayer?.stop() } catch (_: Exception) {}
                    tts.stop()
                    recognizer?.cancel()
                    latestListening(false)
                } else {
                    beginConversation()
                }
            },
            colors = ButtonDefaults.buttonColors(containerColor = if (active) Color(0xFF3A3C43) else Orange)
        ) {
            Icon(if (active) Icons.Default.MicOff else Icons.Default.Mic, null)
            Spacer(Modifier.width(8.dp))
            Text(if (active) "Завершить разговор" else "Начать разговор")
        }
        Text("Во время ответа коснись Огонька — он замолчит и снова начнёт слушать.", color = Muted, fontSize = 11.sp)
    }
}





private val EXPLAINABLE_TERMS = listOf(
    "API" to "API — способ, которым две программы обмениваются запросами и данными. Например, приложение обращается к AI Core через API.",
    "LLM" to "LLM — большая языковая модель, обученная понимать и создавать текст, отвечать на вопросы и работать с контекстом.",
    "нейросеть" to "Нейросеть — математическая модель, которая учится находить закономерности на примерах. Она вычисляет вероятные ответы, а не думает как человек.",
    "токен" to "Токен — небольшой фрагмент текста, которым модель измеряет входные данные и ответ. Это может быть слово, часть слова или знак.",
    "промпт" to "Промпт — инструкция или запрос, который задаёт модели задачу, контекст и желаемый формат ответа.",
    "backend" to "Backend — серверная часть приложения: обработка запросов, логика, базы данных и связь с внешними сервисами.",
    "бэкенд" to "Бэкенд — серверная часть приложения: обработка запросов, логика, базы данных и связь с внешними сервисами.",
    "frontend" to "Frontend — интерфейс, который видит человек: экраны, кнопки, анимации и другие элементы приложения.",
    "фронтенд" to "Фронтенд — пользовательская часть приложения, с которой человек непосредственно взаимодействует.",
    "база данных" to "База данных — организованное хранилище информации, откуда приложение сохраняет и получает записи.",
    "git" to "Git — система контроля версий. Она хранит историю изменений кода и помогает безопасно работать над проектом.",
    "github" to "GitHub — платформа для хранения Git-репозиториев, совместной разработки и автоматической сборки приложений.",
    "docker" to "Docker упаковывает приложение и его зависимости в контейнер, чтобы оно одинаково запускалось в разных окружениях.",
    "deploy" to "Deploy — публикация новой версии приложения или сервера в рабочем окружении.",
    "деплой" to "Деплой — публикация обновлённого кода на сервере, чтобы им можно было пользоваться.",
    "компиляция" to "Компиляция — преобразование исходного кода в формат, который может выполнить устройство или виртуальная машина.",
    "алгоритм" to "Алгоритм — последовательность шагов, которая приводит к определённому результату.",
    "машинное обучение" to "Машинное обучение — подход, при котором система находит закономерности в данных и использует их для прогнозов или решений.",
    "контекстное окно" to "Контекстное окно — объём текста и данных, который модель может учитывать в рамках одного запроса.",
    "эмбеддинг" to "Эмбеддинг — числовое представление текста или другого объекта, которое помогает сравнивать смысл и искать похожее.",
    "векторная база" to "Векторная база данных хранит числовые представления объектов и позволяет находить материалы по смысловой близости.",
    "асинхронность" to "Асинхронность позволяет выполнять длительные операции, например сетевые запросы, не блокируя интерфейс приложения.",
    "кэш" to "Кэш — временное хранилище часто используемых данных, чтобы получать их быстрее и не выполнять одну работу повторно.",
    "библиотека" to "Библиотека — готовый набор кода, который разработчик подключает к своему проекту."
)

private fun findExplainableTerm(text: String): Pair<String, String>? {
    val lower = text.lowercase()
    return EXPLAINABLE_TERMS
        .sortedByDescending { it.first.length }
        .firstOrNull { (term, _) ->
            val t = term.lowercase()
            val index = lower.indexOf(t)
            if (index < 0) false
            else {
                val before = if (index == 0) ' ' else lower[index - 1]
                val afterIndex = index + t.length
                val after = if (afterIndex >= lower.length) ' ' else lower[afterIndex]
                val leftOk = !before.isLetterOrDigit()
                val rightOk = !after.isLetterOrDigit()
                leftOk && rightOk
            }
        }
}

private fun splitSpeechText(source: String, maxLength: Int = 2800): List<String> {
    val normalized = source.replace(Regex("\\s+"), " ").trim()
    if (normalized.length <= maxLength) return listOf(normalized)
    val chunks = mutableListOf<String>()
    var remaining = normalized
    while (remaining.length > maxLength) {
        var cut = remaining.lastIndexOf(' ', maxLength)
        if (cut < maxLength / 2) cut = maxLength
        else {
            val sentenceCut = maxOf(
                remaining.lastIndexOf('.', cut),
                remaining.lastIndexOf('!', cut),
                remaining.lastIndexOf('?', cut),
                remaining.lastIndexOf(';', cut)
            )
            if (sentenceCut > maxLength / 2) cut = sentenceCut + 1
        }
        chunks += remaining.substring(0, cut).trim()
        remaining = remaining.substring(cut).trim()
    }
    if (remaining.isNotBlank()) chunks += remaining
    return chunks
}

private fun ttsLanguageReady(context: Context) {
    // The fallback engine is configured when a reply needs to be spoken.
}

private suspend fun requestEdgeVoice(context: Context, text: String): File = withContext(Dispatchers.IO) {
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
