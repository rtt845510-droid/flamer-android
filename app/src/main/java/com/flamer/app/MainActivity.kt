package com.flamer.app

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Calendar
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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

private val Bg = Color(0xFF0D0F12)
private val Panel = Color(0xFF171A1F)
private val Raised = Color(0xFF20242A)
private val Orange = Color(0xFFE58A5B)
private val White = Color(0xFFF3F0ED)
private val Muted = Color(0xFF9299A3)
private val Border = Color(0xFF2A2F36)
private val SoftText = Color(0xFFBCC1C8)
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
    var limitsJson by remember { mutableStateOf<JSONObject?>(null) }
    var limitsLoading by remember { mutableStateOf(false) }
    var limitsError by remember { mutableStateOf<String?>(null) }
    var attachedImage by remember { mutableStateOf<Uri?>(null) }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { attachedImage = it }
    var deleting by remember { mutableStateOf<String?>(null) }
    var clearingHistory by remember { mutableStateOf(false) }
    var historyQuery by remember { mutableStateOf("") }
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
            NavigationBar(modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars), containerColor = Color(0xFF111419), contentColor = White, tonalElevation = 0.dp, windowInsets = WindowInsets(0, 0, 0, 0)) {
                val navColors = NavigationBarItemDefaults.colors(
                    selectedIconColor = Orange, selectedTextColor = White,
                    indicatorColor = Color(0xFF33271F),
                    unselectedIconColor = Muted, unselectedTextColor = Muted
                )
                NavigationBarItem(selected = tab == 0, onClick = { tab = 0 },
                    icon = { Icon(Icons.Default.ChatBubbleOutline, null) },
                    label = { Text("Чат", fontWeight = if (tab == 0) FontWeight.SemiBold else FontWeight.Normal) }, colors = navColors)
                NavigationBarItem(selected = tab == 1, onClick = { tab = 1 },
                    icon = { Icon(Icons.Default.History, null) },
                    label = { Text("История", fontWeight = if (tab == 1) FontWeight.SemiBold else FontWeight.Normal) }, colors = navColors)
                NavigationBarItem(selected = tab == 3, onClick = { tab = 3 },
                    icon = { Icon(Icons.Default.Settings, null) },
                    label = { Text("Настройки", fontWeight = if (tab == 3) FontWeight.SemiBold else FontWeight.Normal) }, colors = navColors)
            }
        }
    ) { padding ->
        when (tab) {
            0 -> ChatScreen(
                Modifier.padding(padding), active, draft, { draft = it }, sending,
                attachedImage,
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
                },
                { retryText ->
                    if (!sending) {
                        val id = active?.id ?: ""
                        if (id.isNotBlank()) {
                            sending = true
                            scope.launch {
                                try {
                                    val answer = sendToFlamerCore(retryText, context, null)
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
            1 -> HistoryScreen(Modifier.padding(padding), chats, historyQuery, { historyQuery = it }, { activeId = it; tab = 0 }, { deleting = it }, { createChat() })
            else -> SettingsScreen(
                Modifier.padding(padding), limitsJson, limitsLoading, limitsError, chats,
                onClearHistory = { clearingHistory = true },
                onExportHistory = {
                    val json = JSONArray().apply {
                        chats.forEach { chat ->
                            put(JSONObject().put("id", chat.id).put("title", chat.title).put("updated", chat.updated)
                                .put("messages", JSONArray().apply { chat.messages.forEach { put(JSONObject().put("text", it.text).put("user", it.user)) } }))
                        }
                    }.toString(2)
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "application/json"
                        putExtra(Intent.EXTRA_SUBJECT, "FLAMER — экспорт истории")
                        putExtra(Intent.EXTRA_TEXT, json)
                    }
                    context.startActivity(Intent.createChooser(intent, "Экспорт истории JSON").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                },
                onRefresh = {
                    scope.launch {
                        limitsLoading = true
                        limitsError = null
                        try { limitsJson = fetchFlamerLimits(context) }
                        catch (e: Exception) { limitsError = e.message ?: "Не удалось получить статистику" }
                        finally { limitsLoading = false }
                    }
                }
            )
        }
    }

    if (clearingHistory) {
        AlertDialog(
            onDismissRequest = { clearingHistory = false },
            title = { Text("Очистить всю историю?") },
            text = { Text("Все локальные диалоги будут удалены без возможности восстановления.") },
            confirmButton = { TextButton(onClick = { chats.clear(); persist(); activeId = ""; createChat(); clearingHistory = false }) { Text("Очистить", color = Color(0xFFFF8B78)) } },
            dismissButton = { TextButton(onClick = { clearingHistory = false }) { Text("Отмена") } }
        )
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
    sending: Boolean, imageUri: Uri?, onPickImage: () -> Unit, onClearImage: () -> Unit,
    onNew: () -> Unit, onSend: () -> Unit, onRetry: (String) -> Unit
) {
    val imageAttached = imageUri != null
    val lastAssistant = chat?.messages?.lastOrNull()?.takeIf { !it.user }?.text
    val clipboard = LocalClipboardManager.current
    val context = androidx.compose.ui.platform.LocalContext.current
    var typingTarget by remember { mutableStateOf<String?>(null) }
    var typingText by remember { mutableStateOf("") }
    var buddyGesture by remember { mutableStateOf("idle") }
    var buddyHint by remember { mutableStateOf<String?>(null) }
    var buddyX by remember { mutableFloatStateOf(-1f) }
    var buddyY by remember { mutableFloatStateOf(-1f) }
    var draggingBuddy by remember { mutableStateOf(false) }
    var expandedTerm by remember { mutableStateOf(false) }
    var movingToCorner by remember { mutableStateOf(false) }
    var roamSteps by remember { mutableIntStateOf(0) }
    var lastBuddyTapAt by remember { mutableLongStateOf(0L) }
    val buddyReactionScope = rememberCoroutineScope()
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
    // Flamer stays at his lower-right home while thinking and replying.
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
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FlameBuddy(false, Modifier.size(34.dp), "idle", false)
            Spacer(Modifier.width(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("FLAMER", color = White, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.8.sp)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(Color(0xFF79B58C)))
                    Text("ЛИЧНЫЙ AI-КОМПАНЬОН", color = Muted, fontSize = 9.sp, letterSpacing = 1.35.sp, fontWeight = FontWeight.Medium)
                }
            }
            Spacer(Modifier.weight(1f))
            Surface(onClick = onNew, color = Panel, shape = RoundedCornerShape(14.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)), modifier = Modifier.size(43.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Add, "Новый чат", tint = Orange, modifier = Modifier.size(21.dp))
                }
            }
        }

        val messages = chat?.messages.orEmpty()
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val maxX = (maxWidth - 86.dp).value.coerceAtLeast(0f)
            val maxY = (maxHeight - 86.dp).value.coerceAtLeast(0f)
            val density = androidx.compose.ui.platform.LocalDensity.current
            val listState = androidx.compose.foundation.lazy.rememberLazyListState()
            val hasMessages by rememberUpdatedState(messages.isNotEmpty())
            val hasBuddyHint by rememberUpdatedState(buddyHint != null)

            // The lower-right corner is Flamer's home base. He can roam freely,
            // but periodically returns here instead of choosing a new random position forever.
            val homeX = (maxX - 8f).coerceAtLeast(8f)
            val homeY = (maxY - 8f).coerceAtLeast(8f)

            LaunchedEffect(maxX, maxY) {
                buddyX = homeX
                buddyY = homeY
                roamSteps = 0
            }

            LaunchedEffect(isDocked, termHintVisible, draggingBuddy, maxX, maxY) {
                if (isDocked) {
                    buddyX = homeX
                    buddyY = homeY
                } else if (!draggingBuddy && !termHintVisible) {
                    while (true) {
                        kotlinx.coroutines.delay(kotlin.random.Random.nextLong(2800L, 4200L))
                        if (!isDocked && !termHintVisible && !draggingBuddy) {
                            // Most of the time Flamer chooses calm, small gestures.
                            // Energetic moves remain, but happen less often so he feels settled.
                            // Every now and then he pauses his own wandering to check in,
                            // as if noticing the person on the other side of the screen.
                            val glanceAtUser = kotlin.random.Random.nextFloat() < 0.16f
                            val action = if (glanceAtUser) {
                                "look"
                            } else if (kotlin.random.Random.nextFloat() < 0.82f) {
                                listOf(
                                    "sniff", "explore", "groom", "rest", "curious",
                                    "peek", "stretch", "yawn", "tilt", "shy", "calm"
                                ).random()
                            } else {
                                listOf(
                                    "alert", "binky", "wiggle", "bounce", "dance",
                                    "playful", "happy", "surprised", "laugh", "wink"
                                ).random()
                            }
                            buddyGesture = action

                            // Keep a recognizable home in the lower-right corner.
                            // Usually he explores somewhere new; after a few adventures,
                            // or occasionally at random, he heads back home to rest.
                            val returnHome = roamSteps >= 2 ||
                                kotlin.random.Random.nextFloat() < 0.30f

                            if (returnHome) {
                                buddyX = homeX
                                buddyY = homeY
                                roamSteps = 0
                                // At home he visibly settles instead of instantly choosing
                                // another destination: a small rest, sleepy blink or yawn.
                                buddyGesture = listOf("rest", "rest", "sleepy", "yawn").random()
                            } else {
                                val safeX = (maxX - 88f).coerceAtLeast(8f)
                                val safeY = (maxY - 88f).coerceAtLeast(8f)
                                buddyX = 8f + kotlin.random.Random.nextFloat() * (safeX - 8f).coerceAtLeast(0f)
                                buddyY = 8f + kotlin.random.Random.nextFloat() * (safeY - 8f).coerceAtLeast(0f)
                                roamSteps++
                            }

                            val actionDuration = when (action) {
                                "binky", "bounce" -> 1450L
                                "explore" -> 2200L
                                "sniff" -> 1900L
                                "groom" -> 2200L
                                "rest" -> 3000L
                                "alert" -> 1550L
                                "peek" -> 1450L
                                "wiggle" -> 1250L
                                "stretch" -> 2300L
                                "dance" -> 2400L
                                "yawn" -> 2100L
                                "tilt", "look" -> 1600L
                                "playful" -> 1900L
                                "shy" -> 1900L
                                "happy" -> 1700L
                                "surprised" -> 1250L
                                "laugh" -> 1700L
                                "wink" -> 1250L
                                "look" -> 2300L
                                else -> 1800L
                            }

                            if (hasMessages && !hasBuddyHint && glanceAtUser &&
                                kotlin.random.Random.nextFloat() < 0.34f) {
                                buddyHint = listOf(
                                    "Эй, я тут. Как ты? 👀",
                                    "На секунду отвлёкся, проверяю, всё ли хорошо.",
                                    "Просто хотел на тебя взглянуть 🔥"
                                ).random()
                            } else if (hasMessages && !hasBuddyHint &&
                                kotlin.random.Random.nextFloat() < if (action in listOf("curious", "alert", "playful", "happy", "surprised")) 0.22f else 0.06f) {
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

            // A damped spring makes movement feel like a smooth glide rather than a quick hop.
            val travelSpring = spring<Float>(
                dampingRatio = 1.0f,
                stiffness = 48f
            )
            val animatedX by animateFloatAsState(
                targetValue = buddyX.coerceIn(0f, maxX),
                animationSpec = if (draggingBuddy) snap() else travelSpring,
                label = "flamer_roam_x"
            )
            val animatedY by animateFloatAsState(
                targetValue = buddyY.coerceIn(0f, maxY),
                animationSpec = if (draggingBuddy) snap() else travelSpring,
                label = "flamer_roam_y"
            )

            if (messages.isEmpty()) {
                Box(
                    Modifier.fillMaxSize().padding(horizontal = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Text(
                            "Привет, это Flamer",
                            color = White,
                            fontSize = 25.sp,
                            lineHeight = 32.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "Чем займёмся?",
                            color = SoftText,
                            fontSize = 17.sp,
                            lineHeight = 24.sp,
                            fontWeight = FontWeight.Normal
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().padding(horizontal = 17.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(17.dp),
                    contentPadding = PaddingValues(top = 12.dp, bottom = 22.dp)
                ) {
                    itemsIndexed(messages) { index, msg ->
                        if (!msg.user && msg.text.startsWith("Не удалось получить ответ:")) {
                            val retryText = messages.take(index).lastOrNull { it.user }?.text.orEmpty()
                            Surface(
                                color = Color(0xFF2A211E),
                                shape = RoundedCornerShape(15.dp),
                                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF8C503B)),
                                modifier = Modifier.fillMaxWidth().padding(end = 20.dp)
                            ) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Не удалось подключиться", color = Color(0xFFFFB18F), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    Text(msg.text.removePrefix("Не удалось получить ответ: ").take(260), color = Color(0xFFE7D8D1), fontSize = 12.sp, lineHeight = 18.sp)
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        TextButton(onClick = { if (retryText.isNotBlank()) onRetry(retryText) }, enabled = retryText.isNotBlank() && !sending) {
                                            Text("Повторить", color = Orange)
                                        }
                                    }
                                }
                            }
                        } else if (msg.user) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                Surface(
                                    color = Color(0xFF38271F),
                                    shape = RoundedCornerShape(topStart = 21.dp, topEnd = 21.dp, bottomStart = 21.dp, bottomEnd = 7.dp),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, Orange.copy(alpha = 0.28f))
                                ) {
                                    Text(msg.text, color = Color(0xFFF0EFED), fontSize = 14.sp, lineHeight = 22.sp,
                                        modifier = Modifier.widthIn(max = 300.dp).padding(horizontal = 16.dp, vertical = 12.dp))
                                }
                            }
                        } else {
                            Column(Modifier.fillMaxWidth().padding(end = 24.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(6.dp).clip(CircleShape).background(Orange))
                                    Spacer(Modifier.width(8.dp))
                                    Text("FLAMER", color = Orange, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.25.sp)
                                    Spacer(Modifier.width(7.dp))
                                    Text("·", color = Muted, fontSize = 12.sp)
                                    Spacer(Modifier.width(6.dp))
                                    Text("AI", color = Muted, fontSize = 9.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.8.sp)
                                }
                                Spacer(Modifier.height(7.dp))
                                val shownText = if (index == messages.lastIndex && typingTarget == msg.text) typingText else msg.text
                                MarkdownAssistantText(shownText)
                                if (index == messages.lastIndex && !sending && !msg.text.startsWith("Не удалось получить ответ:")) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                                        TextButton(onClick = { clipboard.setText(AnnotatedString(msg.text)) }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                                            Text("Копировать", color = Muted, fontSize = 11.sp)
                                        }
                                        TextButton(onClick = {
                                            val retry = messages.take(index).lastOrNull { it.user }?.text.orEmpty()
                                            if (retry.isNotBlank()) onRetry(retry)
                                        }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                                            Text("Перегенерировать", color = Orange, fontSize = 11.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (sending) {
                        item {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                                Text("Печатает…", color = Muted, fontSize = 13.sp)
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
        }

        if (imageUri != null) {
            val previewBitmap = remember(imageUri) {
                try { context.contentResolver.openInputStream(imageUri)?.use { BitmapFactory.decodeStream(it)?.asImageBitmap() } } catch (_: Exception) { null }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(color = Panel, shape = RoundedCornerShape(12.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
                    Row(Modifier.padding(7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        if (previewBitmap != null) Image(previewBitmap, null, modifier = Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)))
                        else Icon(Icons.Default.AddPhotoAlternate, null, tint = Orange, modifier = Modifier.size(28.dp))
                        Text("Фото готово к отправке", color = SoftText, fontSize = 12.sp)
                        TextButton(onClick = onClearImage) { Text("Убрать", color = Orange) }
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 14.dp, vertical = 8.dp)
                .clip(RoundedCornerShape(22.dp)).background(Color(0xFF1B1F25))
                .padding(start = 9.dp, end = 7.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onPickImage, enabled = !sending, modifier = Modifier.size(39.dp)) {
                Icon(Icons.Default.AddPhotoAlternate, "Прикрепить фото", tint = if (sending) Muted else SoftText, modifier = Modifier.size(20.dp))
            }
            BasicTextField(
                value = draft, onValueChange = onDraft,
                modifier = Modifier.weight(1f).padding(vertical = 11.dp),
                textStyle = TextStyle(color = White, fontSize = 14.sp),
                cursorBrush = Brush.verticalGradient(listOf(Orange, Color(0xFFFFB17F))),
                maxLines = 5,
                decorationBox = { inner ->
                    Box { if (draft.isEmpty()) Text("Сообщение для FLAMER", color = Muted, fontSize = 15.sp); inner() }
                }
            )
            IconButton(
                onClick = onSend, enabled = (draft.isNotBlank() || imageAttached) && !sending,
                modifier = Modifier.size(42.dp).clip(RoundedCornerShape(15.dp)).background(if ((draft.isNotBlank() || imageAttached) && !sending) Orange else Color(0xFF353A42))
            ) { Icon(Icons.AutoMirrored.Filled.Send, null, tint = White, modifier = Modifier.size(19.dp)) }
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
                        Text(formatAssistantInline(line.drop(2)), color = Color(0xFFE6E6E8), fontSize = 15.sp, lineHeight = 23.sp, modifier = Modifier.weight(1f))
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
                "excited", "happy", "love" -> 2400
                "talking", "explaining", "teach", "presenting" -> 1700
                "thinking", "thinking_hard", "curious", "idea" -> 4200
                "listening" -> 3900
                "binky" -> 1100
                "groom", "sniff", "stretch", "yawn", "shy" -> 1800
                "explore", "alert", "peek", "wiggle", "tilt", "look" -> 1850
                "bounce", "surprised", "laugh" -> 1250
                "dance", "playful", "happy" -> 1650
                "wink" -> 2200
                "rest" -> 6200
                else -> 4600
            }, easing = LinearEasing
        )), label = "body_motion"
    )
    // Natural blink rhythm: relaxed pauses with an occasional soft double-blink.
    val blink by transition.animateFloat(
        1f, 0.08f,
        infiniteRepeatable(
            animation = keyframes {
                durationMillis = 5600
                1f at 0
                1f at 4680
                0.08f at 4760
                1f at 4850
                1f at 5010
                0.08f at 5090
                1f at 5200
            },
            repeatMode = RepeatMode.Restart
        ), label = "blink"
    )
    // Tiny eye movements make Flamer feel attentive without making the face jitter.
    val gazeX by transition.animateFloat(
        0f, 0f,
        infiniteRepeatable(
            animation = keyframes {
                durationMillis = 7200
                0f at 0
                0.018f at 1500
                0.018f at 2500
                -0.014f at 3900
                -0.014f at 4850
                0.006f at 6100
                0f at 7200
            },
            repeatMode = RepeatMode.Restart
        ), label = "eye_gaze_x"
    )
    val gazeY by transition.animateFloat(
        0f, 0f,
        infiniteRepeatable(
            animation = keyframes {
                durationMillis = 7200
                0f at 0
                -0.008f at 1500
                0.004f at 2500
                0.010f at 3900
                0f at 4850
                -0.004f at 6100
                0f at 7200
            },
            repeatMode = RepeatMode.Restart
        ), label = "eye_gaze_y"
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
    val leftX by animateFloatAsState(pose.lx, animationSpec = spring(dampingRatio = 0.92f, stiffness = 95f), label = "left_hand_x")
    val leftY by animateFloatAsState(pose.ly, animationSpec = spring(dampingRatio = 0.82f, stiffness = 145f), label = "left_hand_y")
    val rightX by animateFloatAsState(pose.rx, animationSpec = spring(dampingRatio = 0.82f, stiffness = 145f), label = "right_hand_x")
    val rightY by animateFloatAsState(pose.ry, animationSpec = spring(dampingRatio = 0.82f, stiffness = 145f), label = "right_hand_y")
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val bobAmount = when (mood) {
            "binky", "celebrate", "celebration" -> 0.030f
            "rest", "sleepy", "tired" -> 0.002f
            "sniff", "groom", "alert", "peek", "look", "tilt" -> 0.004f
            "wiggle", "dance", "playful" -> 0.019f
            "bounce", "surprised" -> 0.032f
            "stretch" -> 0.012f
            "yawn", "shy" -> 0.003f
            "excited", "happy", "laugh" -> 0.016f
            else -> 0.008f
        }
        val bob = wave * h * bobAmount
        val cx = w * 0.5f + wave2 * w * 0.006f
        val bodyTop = h * 0.035f + bob
        val eyeColor = Color(0xFF54271F)
        val glowAlpha = when (mood) {
            "thinking", "thinking_hard", "analyze", "searching" -> 0.25f
            "talking", "listening", "explaining", "teach", "presenting" -> 0.30f
            "excited", "happy", "laugh", "playful", "dance", "bounce", "celebrate", "success", "welcome", "love" -> 0.42f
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
        if (mood == "love") {
            val heart = Path().apply {
                moveTo(w * 0.50f, h * 0.22f)
                cubicTo(w * 0.43f, h * 0.14f, w * 0.34f, h * 0.20f, w * 0.39f, h * 0.28f)
                cubicTo(w * 0.42f, h * 0.33f, w * 0.50f, h * 0.37f, w * 0.50f, h * 0.37f)
                cubicTo(w * 0.50f, h * 0.37f, w * 0.59f, h * 0.33f, w * 0.62f, h * 0.28f)
                cubicTo(w * 0.67f, h * 0.20f, w * 0.57f, h * 0.14f, w * 0.50f, h * 0.22f)
                close()
            }
            drawPath(heart, Color(0xFFFF6F91).copy(alpha = 0.96f))
        }

        val eyeY = h * (if (mood in setOf("thinking", "thinking_hard", "analyze", "curious", "look", "tilt")) 0.525f else 0.55f) + bob
        val eyeW = w * when (mood) {
            "surprised", "alert", "bounce" -> 0.115f
            "curious", "peek", "look", "shy" -> 0.112f
            "happy", "excited", "laugh", "binky", "playful", "love" -> 0.108f
            "sleepy", "rest", "tired" -> 0.095f
            else -> 0.105f
        }
        val eyeMoodScale = when (mood) {
            "surprised", "alert", "curious", "peek", "look", "bounce" -> 1.22f
            "happy", "excited", "laugh", "binky", "playful", "dance", "love" -> 0.72f
            "shy", "wink" -> 0.62f
            "sleepy", "rest", "tired" -> 0.42f
            else -> 1f
        }
        val eyeH = (h * 0.11f * blink * eyeMoodScale).coerceAtLeast(h * 0.012f)
        val eyeOffset = when (mood) {
            "happy", "excited", "celebrate", "success", "laugh", "binky", "love" -> h * 0.015f
            "curious", "peek", "look", "tilt" -> -h * 0.006f
            "shy" -> h * 0.012f
            else -> 0f
        }
        val leftEye = androidx.compose.ui.geometry.Offset(w * (0.385f + gazeX), eyeY + eyeOffset + h * gazeY)
        val rightEye = androidx.compose.ui.geometry.Offset(w * (0.615f + gazeX), eyeY + eyeOffset + h * gazeY)
        val leftEyeW = eyeW * if (mood in setOf("curious", "peek", "confused", "shy")) 0.92f else 1f
        val rightEyeW = eyeW * if (mood in setOf("curious", "peek", "confused", "wink", "look")) 1.12f else 1f
        drawOval(eyeColor, androidx.compose.ui.geometry.Offset(leftEye.x - leftEyeW / 2f, leftEye.y - eyeH / 2f), androidx.compose.ui.geometry.Size(leftEyeW, eyeH))
        drawOval(eyeColor, androidx.compose.ui.geometry.Offset(rightEye.x - rightEyeW / 2f, rightEye.y - eyeH / 2f), androidx.compose.ui.geometry.Size(rightEyeW, eyeH))
        // Warm inner reflections give the eyes depth while preserving the original face design.
        val irisGlow = Color(0xFFFFB36B).copy(alpha = 0.34f * blink)
        drawOval(irisGlow, androidx.compose.ui.geometry.Offset(leftEye.x - leftEyeW * 0.19f, leftEye.y + eyeH * 0.10f), androidx.compose.ui.geometry.Size(leftEyeW * 0.38f, eyeH * 0.30f))
        drawOval(irisGlow, androidx.compose.ui.geometry.Offset(rightEye.x - rightEyeW * 0.19f, rightEye.y + eyeH * 0.10f), androidx.compose.ui.geometry.Size(rightEyeW * 0.38f, eyeH * 0.30f))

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

        if (mood in setOf("happy", "excited", "curious", "peek", "binky", "laugh", "playful", "shy", "dance", "love")) {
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
            drawCircle(Color.White.copy(alpha = 0.92f), w * 0.020f, androidx.compose.ui.geometry.Offset(leftEye.x - w * 0.018f, leftEye.y - h * 0.020f))
            drawCircle(Color.White.copy(alpha = 0.92f), w * 0.020f, androidx.compose.ui.geometry.Offset(rightEye.x - w * 0.018f, rightEye.y - h * 0.020f))
            drawCircle(Color.White.copy(alpha = 0.62f), w * 0.008f, androidx.compose.ui.geometry.Offset(leftEye.x + w * 0.018f, leftEye.y + h * 0.018f))
            drawCircle(Color.White.copy(alpha = 0.62f), w * 0.008f, androidx.compose.ui.geometry.Offset(rightEye.x + w * 0.018f, rightEye.y + h * 0.018f))
        }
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

private fun russianMessageCount(count: Int): String {
    val n = kotlin.math.abs(count) % 100
    val last = n % 10
    val word = when { n in 11..14 -> "сообщений"; last == 1 -> "сообщение"; last in 2..4 -> "сообщения"; else -> "сообщений" }
    return "$count $word"
}
private fun historyGroup(timestamp: Long): String {
    val item = Calendar.getInstance().apply { timeInMillis = timestamp }
    val now = Calendar.getInstance()
    val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
    fun sameDay(a: Calendar, b: Calendar) = a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
    return when { sameDay(now, item) -> "Сегодня"; sameDay(yesterday, item) -> "Вчера"; else -> "Ранее" }
}
private fun historyDate(timestamp: Long) = SimpleDateFormat("dd.MM.yyyy · HH:mm", Locale("ru")).format(Date(timestamp))

@Composable
private fun HistoryScreen(
    modifier: Modifier, chats: List<Session>, query: String, onQuery: (String) -> Unit,
    onOpen: (String) -> Unit, onDelete: (String) -> Unit, onNew: () -> Unit
) {
    val filtered = chats.filter { it.messages.isNotEmpty() && (query.isBlank() || it.title.contains(query, true) || it.messages.lastOrNull()?.text?.contains(query, true) == true) }
    val grouped = filtered.groupBy { historyGroup(it.updated) }
    Column(modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("История", color = White, fontSize = 27.sp, fontWeight = FontWeight.Bold)
                Text("ТВОИ ПРЕДЫДУЩИЕ ДИАЛОГИ", color = Muted, fontSize = 9.sp, letterSpacing = 1.35.sp, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.weight(1f))
            Surface(onClick = onNew, color = Panel, shape = RoundedCornerShape(14.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Border), modifier = Modifier.size(43.dp)) {
                Box(contentAlignment = Alignment.Center) { Icon(Icons.Default.Add, "Новый чат", tint = Orange) }
            }
        }
        OutlinedTextField(value = query, onValueChange = onQuery, modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Поиск по истории", color = Muted) }, singleLine = true, shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Orange, unfocusedBorderColor = Border, focusedTextColor = White, unfocusedTextColor = White, cursorColor = Orange))
        if (chats.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    FlameBuddy(false, Modifier.size(62.dp), "calm", false)
                    Text("Пока нет диалогов", color = White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text("Начни разговор — он появится здесь.", color = Muted, fontSize = 13.sp)
                    TextButton(onClick = onNew) { Text("Начать первый диалог", color = Orange) }
                }
            }
        } else if (filtered.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Ничего не найдено", color = Muted) }
        } else {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(top = 14.dp, bottom = 18.dp)) {
                listOf("Сегодня", "Вчера", "Ранее").forEach { group ->
                    val groupChats = grouped[group].orEmpty()
                    if (groupChats.isNotEmpty()) {
                        item(key = "header-$group") { Text(group.uppercase(), color = Orange, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp, modifier = Modifier.padding(top = 8.dp, bottom = 3.dp)) }
                        items(groupChats, key = { it.id }) { chat ->
                            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Panel).clickable { onOpen(chat.id) }.padding(start = 16.dp, end = 7.dp, top = 14.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF2B2927)), contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.ChatBubbleOutline, null, tint = Orange, modifier = Modifier.size(18.dp))
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(chat.title, color = White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(russianMessageCount(chat.messages.size), color = Muted, fontSize = 11.sp)
                                    Text(chat.messages.lastOrNull()?.text.orEmpty().take(78).ifBlank { "Пустой диалог" }, color = SoftText, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(historyDate(chat.updated), color = Muted, fontSize = 10.sp)
                                }
                                IconButton(onClick = { onDelete(chat.id) }) { Icon(Icons.Default.DeleteOutline, "Удалить", tint = Muted) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsScreen(
    modifier: Modifier = Modifier,
    limits: JSONObject?,
    loading: Boolean,
    error: String?,
    chats: List<Session>,
    onClearHistory: () -> Unit,
    onExportHistory: () -> Unit,
    onRefresh: () -> Unit
) {
    LaunchedEffect(Unit) { onRefresh() }
    val provider = limits?.optJSONObject("provider_limits")
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 22.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(15.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Настройки", color = White, fontSize = 27.sp, fontWeight = FontWeight.Bold)
            Text("УПРАВЛЕНИЕ ПРИЛОЖЕНИЕМ", color = Muted, fontSize = 9.sp, letterSpacing = 1.35.sp, fontWeight = FontWeight.Medium)
        }
        Surface(color = Panel, shape = RoundedCornerShape(20.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text("FLAMER AI CORE", color = Orange, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp)
                Text("Groq · AI Core", color = White, fontSize = 15.sp)
                Surface(color = Color(0xFF22262C), shape = RoundedCornerShape(50.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
                    Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(if (error == null && limits != null) Color(0xFF79B58C) else if (loading) Orange else Color(0xFFE07B65)))
                        Text(when { loading -> "Холодный старт / проверка"; error != null -> "Ошибка соединения"; limits != null -> "Онлайн"; else -> "Не проверено" }, color = SoftText, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    }
                }
                Text("Сервер Flamer AI Core · адрес скрыт", color = Muted, fontSize = 11.sp)
                TextButton(onClick = onRefresh, contentPadding = PaddingValues(0.dp)) { Text("Проверить соединение", color = Orange) }
            }
        }
        Surface(color = Panel, shape = RoundedCornerShape(20.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("ЛИМИТЫ GROQ", color = Orange, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp)
                        Text("Данные непосредственно от провайдера", color = White, fontSize = 14.sp)
                    }
                    TextButton(onClick = onRefresh, enabled = !loading) { Text(if (loading) "Загрузка…" else "Обновить", color = Orange) }
                }
                if (error != null) {
                    Text("Не удалось загрузить: $error", color = Color(0xFFFFB18F), fontSize = 12.sp)
                } else if (limits == null) {
                    Text("Получаем статистику Groq…", color = Muted, fontSize = 12.sp)
                } else {
                    val requestRemaining = provider?.optString("requests_remaining").orEmpty()
                    val requestLimit = provider?.optString("requests_limit").orEmpty()
                    val requestReset = provider?.optString("requests_reset").orEmpty()
                    val tokenRemaining = provider?.optString("tokens_remaining").orEmpty()
                    val tokenLimit = provider?.optString("tokens_limit").orEmpty()
                    val tokenReset = provider?.optString("tokens_reset").orEmpty()
                    Text("ЗАПРОСЫ В ДЕНЬ", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                    Text(if (requestRemaining.isNotBlank() && requestLimit.isNotBlank()) "$requestRemaining из $requestLimit осталось" else "Groq пока не прислал данные", color = White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    if (requestReset.isNotBlank()) Text("Сброс: $requestReset", color = Muted, fontSize = 11.sp)
                    Divider(color = Border)
                    Text("ТОКЕНЫ В МИНУТУ", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                    Text(if (tokenRemaining.isNotBlank() && tokenLimit.isNotBlank()) "$tokenRemaining из $tokenLimit осталось" else "Groq пока не прислал данные", color = White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    if (tokenReset.isNotBlank()) Text("Сброс: $tokenReset", color = Muted, fontSize = 11.sp)
                    Divider(color = Border)
                    Text("ИСПОЛЬЗОВАНИЕ FLAMER СЕГОДНЯ (UTC)", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                    Text("Запросы: ${limits.optInt("requests_used_by_flamer_today")}", color = White, fontSize = 13.sp)
                    Text("Токены: ${limits.optInt("total_tokens_used_by_flamer_today")}  ·  вход: ${limits.optInt("input_tokens_used_by_flamer_today")}  ·  ответ: ${limits.optInt("output_tokens_used_by_flamer_today")}", color = White, fontSize = 13.sp)
                    Text("Счётчик учитывает запросы через FLAMER. Если этот Groq-ключ используется ещё где-то, внешние запросы в счётчик FLAMER не входят.", color = Muted, fontSize = 11.sp, lineHeight = 16.sp)
                    Text("Groq не предоставляет здесь точный остаток дневных токенов. Поэтому мы его не выдумываем.", color = SoftText, fontSize = 11.sp, lineHeight = 16.sp)
                }
            }
        }
        Surface(color = Panel, shape = RoundedCornerShape(20.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text("ДАННЫЕ И ИСТОРИЯ", color = Orange, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp)
                Text("Диалогов: ${chats.size}. История хранится локально на этом устройстве.", color = White, fontSize = 13.sp)
                OutlinedButton(onClick = onExportHistory, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) { Text("Экспорт истории (JSON)", color = White) }
                OutlinedButton(onClick = onClearHistory, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFFF8B78))) { Text("Очистить историю") }
            }
        }
        Spacer(Modifier.height(18.dp))
        Text("FLAMER  /  VERSION 0.6.0", color = Muted, fontSize = 10.sp, letterSpacing = 1.15.sp, fontWeight = FontWeight.Medium)
    }
}

private suspend fun fetchFlamerLimits(context: Context): JSONObject = withContext(Dispatchers.IO) {
    val base = BuildConfig.FLAMER_API_BASE_URL.trim().trimEnd('/')
    if (base.isBlank()) throw IllegalStateException("Адрес AI Core не задан.")
    val connection = (URL("$base/v1/limits").openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 15000
        readTimeout = 20000
    }
    try {
        val status = connection.responseCode
        val stream = if (status in 200..299) connection.inputStream else connection.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        if (status !in 200..299) throw IllegalStateException("Сервер вернул ошибку ($status).")
        JSONObject(text)
    } finally { connection.disconnect() }
}

private suspend fun sendToFlamerCore(
    message: String,
    context: Context,
    imageUri: Uri? = null,
): String = withContext(Dispatchers.IO) {
    val base = BuildConfig.FLAMER_API_BASE_URL.trim().trimEnd('/')
    if (base.isBlank()) throw IllegalStateException("Адрес AI Core не задан.")
    val connection = (URL("$base/v1/chat").openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        connectTimeout = 20000
        readTimeout = 120000
        doOutput = true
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