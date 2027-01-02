package com.flamer.app

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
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
import java.io.File
import kotlin.math.roundToInt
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.zIndex
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.filled.KeyboardArrowDown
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

data class Msg(val text: String, val user: Boolean, val imagePath: String? = null, val imagePaths: List<String> = imagePath?.let { listOf(it) }.orEmpty())
data class Session(val id: String, val title: String, val updated: Long, val messages: List<Msg>)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                background = Bg, surface = Panel, primary = Orange,
                onBackground = White, onSurface = White
            )) {
                var splashVisible by remember { mutableStateOf(true) }
                if (splashVisible) FlamerSplashScreen(onFinished = { splashVisible = false }) else FlamerApp(applicationContext)
            }
        }
    }
}


private data class AiModelOption(
    val id: String,
    val name: String,
    val providerLabel: String,
    val description: String,
    val available: Boolean,
    val unavailableReason: String,
    val usedTokens: Int
)

private fun parseModelOptions(array: JSONArray?): List<AiModelOption> {
    if (array == null) return listOf(AiModelOption("flamer-groq", "FLAMER Core", "Groq", "Основная модель", true, "", 0))
    return (0 until array.length()).mapNotNull { index ->
        val item = array.optJSONObject(index) ?: return@mapNotNull null
        AiModelOption(
            id = item.optString("id"),
            name = item.optString("name"),
            providerLabel = item.optString("provider").replaceFirstChar { it.uppercase() },
            description = item.optString("description"),
            available = item.optBoolean("available"),
            unavailableReason = item.optString("unavailable_reason"),
            usedTokens = item.optInt("used_tokens_today")
        )
    }.filter { it.id.isNotBlank() }
}

private fun readChats(context: Context): List<Session> = try {
    val array = JSONArray(context.getSharedPreferences(PREFS, 0).getString(DATA, "[]"))
    (0 until array.length()).map { i ->
        val item = array.getJSONObject(i)
        val arr = item.optJSONArray("messages") ?: JSONArray()
        val msgs = (0 until arr.length()).map { j ->
            val m = arr.getJSONObject(j)
            val legacyPath = m.optString("imagePath").takeIf { it.isNotBlank() }
            val pathsArray = m.optJSONArray("imagePaths")
            val paths = if (pathsArray != null) (0 until pathsArray.length()).mapNotNull { pathsArray.optString(it).takeIf(String::isNotBlank) } else legacyPath?.let { listOf(it) }.orEmpty()
            Msg(m.optString("text"), m.optBoolean("user"), legacyPath, paths)
        }
        Session(item.optString("id"), item.optString("title"), item.optLong("updated"), msgs)
    }.sortedByDescending { it.updated }
} catch (_: Exception) { emptyList() }

private fun writeChats(context: Context, chats: List<Session>) {
    val array = JSONArray()
    chats.forEach { chat ->
        val msgs = JSONArray()
        chat.messages.forEach {
            val paths = JSONArray().apply { it.imagePaths.forEach { path -> put(path) } }
            msgs.put(JSONObject().put("text", it.text).put("user", it.user).put("imagePath", it.imagePath ?: "").put("imagePaths", paths))
        }
        array.put(JSONObject().put("id", chat.id).put("title", chat.title).put("updated", chat.updated).put("messages", msgs))
    }
    context.getSharedPreferences(PREFS, 0).edit().putString(DATA, array.toString()).apply()
}

@Composable
private fun FlamerSplashScreen(onFinished: () -> Unit) {
    // One animation clock drives the entire splash to avoid several competing animations.
    val progress = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = 2450,
                easing = CubicBezierEasing(0.22f, 0.72f, 0.24f, 1f)
            )
        )
        kotlinx.coroutines.delay(220L)
        onFinished()
    }

    Box(
        Modifier.fillMaxSize().background(Bg),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .wrapContentWidth()
                .graphicsLayer {
                    val move = ((progress.value - 0.48f) / 0.52f).coerceIn(0f, 1f)
                    translationX = -10f * move * density
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(13.dp)
        ) {
            Image(
                painter = androidx.compose.ui.res.painterResource(id = R.drawable.flamer_logo),
                contentDescription = "Огонёк FLAMER",
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(92.dp).graphicsLayer {
                    val rise = (progress.value / 0.62f).coerceIn(0f, 1f)
                    translationY = 88f * (1f - CubicBezierEasing(0.22f, 0.72f, 0.24f, 1f).transform(rise)) * density
                }
            )
            Box(
                Modifier
                    .width(2.dp)
                    .height(48.dp)
                    .graphicsLayer {
                        val reveal = ((progress.value - 0.58f) / 0.28f).coerceIn(0f, 1f)
                        scaleY = FastOutSlowInEasing.transform(reveal)
                        alpha = reveal
                    }
                    .background(Color.White, RoundedCornerShape(2.dp))
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.graphicsLayer {
                    val reveal = ((progress.value - 0.68f) / 0.32f).coerceIn(0f, 1f)
                    alpha = reveal
                    translationX = 12f * (1f - FastOutSlowInEasing.transform(reveal)) * density
                }
            ) {
                Text(
                    "FLAMER",
                    color = Color.White,
                    fontSize = 25.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 3.0.sp,
                    maxLines = 1
                )
                Text(
                    "AI COMPANION",
                    color = Color(0xFF9299A3),
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 2.25.sp,
                    maxLines = 1
                )
                Box(
                    Modifier
                        .padding(top = 5.dp)
                        .width(34.dp)
                        .height(2.dp)
                        .clip(CircleShape)
                        .background(Orange)
                )
            }
        }
    }
}

@Composable
private fun FlamerApp(context: Context) {
    val chats = remember { mutableStateListOf<Session>().apply { addAll(readChats(context)) } }
    var activeId by remember { mutableStateOf(chats.firstOrNull()?.id ?: "") }
    var tab by remember { mutableIntStateOf(0) }
    var draft by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var reasoningEffort by remember {
        mutableStateOf(context.getSharedPreferences(PREFS, 0).getString("reasoning_effort", "low") ?: "low")
    }
    var selectedModelId by remember {
        mutableStateOf(context.getSharedPreferences(PREFS, 0).getString("model_id", "flamer-groq") ?: "flamer-groq")
    }
    var limitsJson by remember { mutableStateOf<JSONObject?>(null) }
    var limitsLoading by remember { mutableStateOf(false) }
    var limitsError by remember { mutableStateOf<String?>(null) }
    var attachedImages by remember { mutableStateOf<List<Uri>>(emptyList()) }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { selected ->
        attachedImages = (attachedImages + selected).distinct().take(3)
    }
    var deleting by remember { mutableStateOf<String?>(null) }
    var clearingHistory by remember { mutableStateOf(false) }
    var historyQuery by remember { mutableStateOf("") }
    var historyImportStatus by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val active = chats.firstOrNull { it.id == activeId }
    val modelOptions = remember(limitsJson) { parseModelOptions(limitsJson?.optJSONArray("models")) }

    LaunchedEffect(modelOptions, limitsJson) {
        if (limitsJson != null && modelOptions.none { it.id == selectedModelId && it.available }) {
            modelOptions.firstOrNull { it.available }?.let { fallback ->
                selectedModelId = fallback.id
                context.getSharedPreferences(PREFS, 0).edit().putString("model_id", fallback.id).apply()
            }
        }
    }

    LaunchedEffect(Unit) {
        try { limitsJson = fetchFlamerLimits(context) }
        catch (e: Exception) { limitsError = e.message ?: "Не удалось получить список моделей" }
    }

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

    val historyImportPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            historyImportStatus = "Читаю резервную копию…"
            scope.launch {
                try {
                    val jsonText = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                            ?: throw IllegalStateException("Не удалось открыть выбранный файл.")
                    }
                    val array = JSONArray(jsonText)
                    val imported = (0 until array.length()).mapNotNull { index ->
                        val item = array.optJSONObject(index) ?: return@mapNotNull null
                        val messagesArray = item.optJSONArray("messages") ?: JSONArray()
                        val messages = (0 until messagesArray.length()).mapNotNull { messageIndex ->
                            val message = messagesArray.optJSONObject(messageIndex) ?: return@mapNotNull null
                            val text = message.optString("text")
                            if (text.isBlank()) null else Msg(text, message.optBoolean("user"))
                        }
                        if (messages.isEmpty()) return@mapNotNull null
                        Session(
                            item.optString("id").ifBlank { UUID.randomUUID().toString() },
                            item.optString("title").ifBlank { "Импортированный диалог" },
                            item.optLong("updated", System.currentTimeMillis()),
                            messages
                        )
                    }
                    val existingIds = chats.map { it.id }.toSet()
                    val newChats = imported.filterNot { it.id in existingIds }
                    if (newChats.isEmpty()) {
                        historyImportStatus = "В копии нет новых диалогов."
                    } else {
                        chats.addAll(newChats)
                        val sorted = chats.sortedByDescending { it.updated }
                        chats.clear(); chats.addAll(sorted)
                        activeId = newChats.maxByOrNull { it.updated }?.id ?: activeId
                        tab = 0
                        persist()
                        historyImportStatus = "Восстановлено диалогов: ${newChats.size}."
                    }
                } catch (e: Exception) {
                    historyImportStatus = "Не удалось восстановить историю: ${e.message ?: "неверный файл"}"
                }
            }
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
                attachedImages,
                { if (attachedImages.size < 3) imagePicker.launch(arrayOf("image/*")) },
                { attachedImages = emptyList() },
                { createChat() },
                {
                    val caption = draft.trim()
                    val imagesToSend = attachedImages
                    val promptText = caption.ifBlank { if (imagesToSend.isNotEmpty()) "Подробно проанализируй прикреплённые изображения." else "" }
                    if ((caption.isNotEmpty() || imagesToSend.isNotEmpty()) && !sending) {
                        val id = active?.id ?: ""
                        if (id.isNotBlank()) {
                            val old = active?.messages.orEmpty()
                            saveMessages(id, old + Msg(caption, true), if (old.isEmpty()) caption.take(42).ifBlank { if (imagesToSend.isNotEmpty()) "Фото" else "Новый чат" } else null)
                            draft = ""; attachedImages = emptyList(); sending = true
                            scope.launch {
                                try {
                                    val savedImagePaths = withContext(Dispatchers.IO) { imagesToSend.map { saveChatImage(context, it) } }
                                    if (savedImagePaths.isNotEmpty()) {
                                        val current = chats.firstOrNull { it.id == id }?.messages.orEmpty()
                                        val lastIndex = current.indexOfLast { it.user && it.text == caption && it.imagePaths.isEmpty() }
                                        if (lastIndex >= 0) {
                                            val updated = current.toMutableList()
                                            updated[lastIndex] = updated[lastIndex].copy(imagePath = savedImagePaths.first(), imagePaths = savedImagePaths)
                                            saveMessages(id, updated)
                                        }
                                    }
                                    val answer = sendToFlamerCore(promptText, context, imagesToSend, old, reasoningEffort, selectedModelId)
                                    val current = chats.firstOrNull { it.id == id }?.messages.orEmpty()
                                    saveMessages(id, current + Msg(answer, false))
                                } catch (e: Exception) {
                                    val current = chats.firstOrNull { it.id == id }?.messages.orEmpty()
                                    saveMessages(id, current + Msg("Не удалось получить ответ: " + (e.message ?: "проверь подключение"), false))
                                } finally {
                                    sending = false
                                    try { limitsJson = fetchFlamerLimits(context) } catch (_: Exception) { }
                                }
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
                                    val retryMessages = active?.messages.orEmpty()
                                    val promptIndex = retryMessages.indexOfLast { it.user }
                                    val previousContext = if (promptIndex > 0) retryMessages.take(promptIndex) else emptyList()
                                    val answer = sendToFlamerCore(retryText, context, emptyList(), previousContext, reasoningEffort, selectedModelId)
                                    val current = chats.firstOrNull { it.id == id }?.messages.orEmpty()
                                    saveMessages(id, current + Msg(answer, false))
                                } catch (e: Exception) {
                                    val current = chats.firstOrNull { it.id == id }?.messages.orEmpty()
                                    saveMessages(id, current + Msg("Не удалось получить ответ: " + (e.message ?: "проверь подключение"), false))
                                } finally {
                                    sending = false
                                    try { limitsJson = fetchFlamerLimits(context) } catch (_: Exception) { }
                                }
                            }
                        }
                    }
                },
                onRunCode = { code ->
                    if (!sending && code.isNotBlank()) {
                        val id = active?.id ?: ""
                        if (id.isNotBlank()) {
                            val old = active?.messages.orEmpty()
                            saveMessages(id, old + Msg("```python\n$code\n```", true),
                                if (old.isEmpty()) "Python: " + code.lineSequence().first().take(32) else null)
                            draft = ""
                            attachedImages = emptyList()
                            sending = true
                            scope.launch {
                                try {
                                    val result = executeFlamerCode(code, context)
                                    val current = chats.firstOrNull { it.id == id }?.messages.orEmpty()
                                    saveMessages(id, current + Msg(result, false))
                                } catch (e: Exception) {
                                    val current = chats.firstOrNull { it.id == id }?.messages.orEmpty()
                                    saveMessages(id, current + Msg("Не удалось выполнить код: " + (e.message ?: "проверь подключение"), false))
                                } finally {
                                    sending = false
                                }
                            }
                        }
                    }
                },
                reasoningEffort = reasoningEffort,
                onReasoningEffort = {
                    reasoningEffort = it
                    context.getSharedPreferences(PREFS, 0).edit().putString("reasoning_effort", it).apply()
                },
                selectedModelId = selectedModelId,
                modelOptions = modelOptions,
                onSelectModel = {
                    selectedModelId = it
                    context.getSharedPreferences(PREFS, 0).edit().putString("model_id", it).apply()
                }
            )
            1 -> HistoryScreen(Modifier.padding(padding), chats, historyQuery, { historyQuery = it }, { activeId = it; tab = 0 }, { deleting = it }, { createChat() })
            else -> SettingsScreen(
                Modifier.padding(padding), limitsJson, limitsLoading, limitsError, chats,
                onClearHistory = { clearingHistory = true },
                importStatus = historyImportStatus,
                onImportHistory = { historyImportPicker.launch(arrayOf("application/json", "text/json", "text/plain", "*/*")) },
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
    sending: Boolean, imageUris: List<Uri>, onPickImage: () -> Unit, onClearImage: () -> Unit,
    onNew: () -> Unit, onSend: () -> Unit, onRetry: (String) -> Unit,
    onRunCode: (String) -> Unit,
    reasoningEffort: String, onReasoningEffort: (String) -> Unit,
    selectedModelId: String, modelOptions: List<AiModelOption>, onSelectModel: (String) -> Unit
) {
    val imageAttached = imageUris.isNotEmpty()
    val lastAssistant = chat?.messages?.lastOrNull()?.takeIf { !it.user }?.text
    val clipboard = LocalClipboardManager.current
    val context = androidx.compose.ui.platform.LocalContext.current
    var expandedTerm by remember { mutableStateOf(false) }
    var reasoningMenuOpen by remember { mutableStateOf(false) }
    var codeMode by remember { mutableStateOf(false) }
    var buddyX by remember { mutableFloatStateOf(-1f) }
    var buddyY by remember { mutableFloatStateOf(-1f) }
    var buddyMood by remember { mutableStateOf("idle") }
    var roamSteps by remember { mutableIntStateOf(0) }
    var buddyIsPinned by remember { mutableStateOf(false) }
    var buddyIsDragging by remember { mutableStateOf(false) }
    var buddyMoodEvent by remember { mutableIntStateOf(0) }
    var buddyBubbleText by remember { mutableStateOf<String?>(null) }
    val density = LocalDensity.current
    val smartTerm = remember(lastAssistant) { findExplainableTerm(lastAssistant.orEmpty()) }
    val termHintVisible = smartTerm != null && !sending

    LaunchedEffect(termHintVisible) {
        if (!termHintVisible) expandedTerm = false
    }

    LaunchedEffect(buddyMoodEvent) {
        if (buddyMoodEvent > 0) {
            kotlinx.coroutines.delay(2400L)
            buddyBubbleText = null
            if (!sending) buddyMood = "idle"
        }
    }

    Column(modifier.fillMaxSize().imePadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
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
            val listState = androidx.compose.foundation.lazy.rememberLazyListState()
            val buddySize = 116.dp
            val maxX = (maxWidth - buddySize).value.coerceAtLeast(0f)
            val maxY = (maxHeight - buddySize).value.coerceAtLeast(0f)
            val homeX = (maxX - 8f).coerceAtLeast(0f)
            val homeY = (maxY - 8f).coerceAtLeast(0f)
            LaunchedEffect(maxX, maxY) {
                if (!buddyIsPinned) {
                    buddyX = homeX
                    buddyY = homeY
                }
                roamSteps = 0
            }
            LaunchedEffect(sending, buddyIsPinned, maxX, maxY) {
                if (sending) {
                    buddyIsPinned = false
                    buddyIsDragging = false
                    buddyBubbleText = null
                    buddyX = homeX
                    buddyY = homeY
                    buddyMood = "thinking"
                } else {
                    while (true) {
                        kotlinx.coroutines.delay(kotlin.random.Random.nextLong(2600L, 4300L))
                        if (buddyIsPinned) continue
                        if (roamSteps >= 2 || kotlin.random.Random.nextFloat() < 0.30f) {
                            buddyX = homeX
                            buddyY = homeY
                            roamSteps = 0
                            buddyMood = listOf("rest", "sleepy", "yawn", "calm").random()
                        } else {
                            buddyX = kotlin.random.Random.nextFloat() * (maxX - 4f).coerceAtLeast(0f)
                            buddyY = kotlin.random.Random.nextFloat() * (maxY - 4f).coerceAtLeast(0f)
                            roamSteps++
                            buddyMood = listOf("curious", "explore", "peek", "sniff", "stretch", "binky", "bounce", "dance", "playful", "happy", "surprised", "wink", "look", "wiggle", "yawn").random()
                        }
                        kotlinx.coroutines.delay(1500L)
                        if (!sending && !buddyIsPinned) buddyMood = "idle"
                    }
                }
            }
            val buddyTravelSpring: AnimationSpec<Float> = if (buddyIsDragging) {
                snap()
            } else {
                spring(dampingRatio = 0.88f, stiffness = 105f)
            }
            val animatedBuddyX by animateFloatAsState(buddyX.coerceIn(0f, maxX), animationSpec = buddyTravelSpring, label = "flamer_buddy_x")
            val animatedBuddyY by animateFloatAsState(buddyY.coerceIn(0f, maxY), animationSpec = buddyTravelSpring, label = "flamer_buddy_y")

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
                        Spacer(Modifier.height(4.dp))
                        Text("Задай вопрос или прикрепи изображение.", color = Muted, fontSize = 12.sp, lineHeight = 18.sp)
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
                                    Column(
                                        Modifier.widthIn(max = 300.dp).padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        val photoPaths = msg.imagePaths.ifEmpty { msg.imagePath?.let { listOf(it) }.orEmpty() }.take(3)
                                        when (photoPaths.size) {
                                            1 -> MessagePhotoTile(photoPaths[0], Modifier.fillMaxWidth().heightIn(max = 260.dp))
                                            2 -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                photoPaths.forEach { path ->
                                                    MessagePhotoTile(path, Modifier.weight(1f).aspectRatio(1f))
                                                }
                                            }
                                            3 -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    photoPaths.take(2).forEach { path ->
                                                        MessagePhotoTile(path, Modifier.weight(1f).aspectRatio(1.05f))
                                                    }
                                                }
                                                MessagePhotoTile(photoPaths[2], Modifier.fillMaxWidth().aspectRatio(2.15f))
                                            }
                                        }
                                        if (msg.text.isNotBlank()) {
                                            SelectionContainer {
                                                Text(msg.text, color = Color(0xFFF0EFED), fontSize = 14.sp, lineHeight = 22.sp,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                                            }
                                        }
                                    }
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
                                SelectionContainer { MarkdownAssistantText(msg.text) }
                                if (!msg.text.startsWith("Не удалось получить ответ:")) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                                        TextButton(onClick = { clipboard.setText(AnnotatedString(msg.text)) }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                                            Text("Копировать ответ", color = Muted, fontSize = 11.sp)
                                        }
                                        if (index == messages.lastIndex && !sending) {
                                            TextButton(onClick = {
                                                val retry = messages.take(index).lastOrNull { it.user }?.text.orEmpty()
                                                if (retry.isNotBlank()) onRetry(retry)
                                            }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                                                Text("Перегенерировать", color = Orange, fontSize = 11.sp)
                                            }
                                        }
                                    }
                                    Text(
                                        "ИИ может ошибаться. Проверяй важную информацию.",
                                        color = Muted.copy(alpha = 0.78f),
                                        fontSize = 9.sp,
                                        lineHeight = 13.sp,
                                        modifier = Modifier.padding(start = 8.dp, top = 2.dp)
                                    )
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

            Box(
                Modifier.offset(x = animatedBuddyX.dp, y = animatedBuddyY.dp)
                    .size(buddySize).zIndex(7f)
                    .pointerInput(maxX, maxY) {
                        detectDragGestures(
                            onDragStart = {
                                buddyIsPinned = true
                                buddyIsDragging = true
                                buddyMood = "curious"
                                buddyBubbleText = "Опа! Куда отправимся?"
                                buddyMoodEvent++
                            },
                            onDragEnd = {
                                buddyIsDragging = false
                                buddyMood = "happy"
                                buddyBubbleText = "Мне здесь нравится!"
                                buddyMoodEvent++
                            },
                            onDragCancel = {
                                buddyIsDragging = false
                                buddyMood = "idle"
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
                        buddyIsPinned = false
                        buddyIsDragging = false
                        buddyMood = listOf("wave", "happy", "wink", "dance", "surprised", "love").random()
                        buddyBubbleText = listOf(
                            "Привет! Я тут 🔥",
                            "Ну что, чем займёмся?",
                            "Погладить решил? Мне нравится 😄",
                            "Есть для меня задачка?",
                            "Я готов к приключениям!",
                            "Эй, не забывай обо мне 😉"
                        ).random()
                        buddyMoodEvent++
                    }
            ) {
                buddyBubbleText?.let { phrase ->
                    Surface(
                        color = Color(0xFF292B31),
                        shape = RoundedCornerShape(15.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Orange.copy(alpha = 0.3f)),
                        shadowElevation = 6.dp,
                        modifier = Modifier.align(Alignment.TopCenter).offset(y = (-52).dp).widthIn(max = 190.dp).zIndex(9f)
                    ) {
                        Text(
                            phrase,
                            color = Color(0xFFFFD6C2),
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                        )
                    }
                }
                FlameBuddy(
                    thinking = sending,
                    modifier = Modifier.fillMaxSize(),
                    mood = buddyMood,
                    mouthTalking = false
                )
            }
        }

        if (imageUris.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                imageUris.forEach { uri ->
                    val previewBitmap = remember(uri) {
                        try { context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it)?.asImageBitmap() } } catch (_: Exception) { null }
                    }
                    Box {
                        if (previewBitmap != null) Image(previewBitmap, null, contentScale = ContentScale.Crop, modifier = Modifier.size(58.dp).clip(RoundedCornerShape(10.dp)))
                        else Surface(color = Panel, shape = RoundedCornerShape(10.dp)) { Icon(Icons.Default.AddPhotoAlternate, null, tint = Orange, modifier = Modifier.size(58.dp).padding(14.dp)) }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Фото: ${imageUris.size}/3", color = SoftText, fontSize = 11.sp)
                    TextButton(onClick = onClearImage, contentPadding = PaddingValues(0.dp)) { Text("Убрать все", color = Orange, fontSize = 11.sp) }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 14.dp, vertical = 8.dp)
                .clip(RoundedCornerShape(22.dp)).background(Color(0xFF1B1F25))
                .padding(start = 9.dp, end = 7.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onPickImage, enabled = !sending && imageUris.size < 3 && !codeMode, modifier = Modifier.size(39.dp)) {
                Icon(Icons.Default.AddPhotoAlternate, "Прикрепить до 3 фото", tint = if (sending || imageUris.size >= 3 || codeMode) Muted else SoftText, modifier = Modifier.size(20.dp))
            }
            TextButton(
                onClick = { codeMode = !codeMode; if (!codeMode) onClearImage() },
                enabled = !sending,
                contentPadding = PaddingValues(horizontal = 5.dp, vertical = 0.dp)
            ) {
                Text(if (codeMode) "PY ✓" else "PY", color = if (codeMode) Orange else Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
            BasicTextField(
                value = draft, onValueChange = onDraft,
                modifier = Modifier.weight(1f).padding(vertical = 11.dp),
                textStyle = TextStyle(color = White, fontSize = 14.sp),
                cursorBrush = Brush.verticalGradient(listOf(Orange, Color(0xFFFFB17F))),
                maxLines = 5,
                decorationBox = { inner ->
                    Box { if (draft.isEmpty()) Text(if (codeMode) "Вставь Python-код…" else "Сообщение для FLAMER", color = Muted, fontSize = 15.sp); inner() }
                }
            )
            Box {
                val arrowRotation by animateFloatAsState(
                    targetValue = if (reasoningMenuOpen) 180f else 0f,
                    animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                    label = "reasoning_arrow_rotation"
                )
                val arrowPulse = rememberInfiniteTransition(label = "reasoning_arrow_pulse")
                val arrowScale by arrowPulse.animateFloat(
                    initialValue = 1f,
                    targetValue = 1.12f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(850, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "reasoning_arrow_scale"
                )
                IconButton(onClick = { reasoningMenuOpen = true }, enabled = !sending, modifier = Modifier.size(38.dp)) {
                    Icon(
                        Icons.Default.KeyboardArrowDown,
                        "Выбрать мышление",
                        tint = Orange,
                        modifier = Modifier.size(25.dp).graphicsLayer {
                            rotationZ = arrowRotation
                            scaleX = if (reasoningMenuOpen) 1f else arrowScale
                            scaleY = if (reasoningMenuOpen) 1f else arrowScale
                        }
                    )
                }
                DropdownMenu(
                    expanded = reasoningMenuOpen,
                    onDismissRequest = { reasoningMenuOpen = false },
                    modifier = Modifier
                        .widthIn(min = 282.dp, max = 318.dp)
                        .clip(RoundedCornerShape(23.dp))
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xFF1C2026), Color(0xFF15181D))
                            ),
                            RoundedCornerShape(23.dp)
                        )
                        .border(1.dp, Color(0xFF343A43), RoundedCornerShape(23.dp))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.width(3.dp).height(13.dp).clip(CircleShape).background(Orange))
                        Spacer(Modifier.width(9.dp))
                        Text("МЫШЛЕНИЕ", color = Muted, fontSize = 9.sp, letterSpacing = 1.35.sp, fontWeight = FontWeight.SemiBold)
                    }
                    listOf("low" to "Быстро", "medium" to "Баланс", "high" to "Глубоко").forEach { (value, label) ->
                        val isSelected = reasoningEffort == value
                        DropdownMenuItem(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 1.dp)
                                .clip(RoundedCornerShape(13.dp))
                                .background(if (isSelected) Color(0x1FE67E51) else Color.Transparent),
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        label,
                                        color = if (isSelected) Orange else White,
                                        fontSize = 13.sp,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                                    )
                                    Text(
                                        when (value) {
                                            "low" -> "Быстрый ответ"
                                            "medium" -> "Обычный баланс"
                                            else -> "Больше времени и reasoning-токенов"
                                        },
                                        color = Muted,
                                        fontSize = 10.sp
                                    )
                                }
                            },
                            onClick = { onReasoningEffort(value); reasoningMenuOpen = false },
                            trailingIcon = {
                                if (isSelected) Text("✓", color = Orange, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 9.dp, bottom = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.width(3.dp).height(13.dp).clip(CircleShape).background(Orange.copy(alpha = 0.65f)))
                        Spacer(Modifier.width(9.dp))
                        Text("МОДЕЛЬ", color = Muted, fontSize = 9.sp, letterSpacing = 1.35.sp, fontWeight = FontWeight.SemiBold)
                    }
                    modelOptions.forEachIndexed { index, model ->
                        val displayName = when (model.id) {
                            "flamer-groq" -> "Искра"
                            "groq-gpt-oss-20b" -> "GPT-OSS 20B"
                            "groq-qwen3.8-27b" -> "Qwen 3.8 27B"
                            else -> model.name
                        }
                        val isSelected = selectedModelId == model.id
                        DropdownMenuItem(
                            enabled = model.available,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (isSelected) Color(0x24E67E51) else Color.Transparent),
                            text = {
                                Row(
                                    modifier = Modifier.fillMaxWidth().height(43.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier.size(31.dp)
                                            .clip(RoundedCornerShape(11.dp))
                                            .background(
                                                if (isSelected) Brush.linearGradient(listOf(Color(0xFF594032), Color(0xFF30251F)))
                                                else Brush.linearGradient(listOf(Color(0xFF2A3038), Color(0xFF20252C)))
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            when (index) { 0 -> "✦"; 1 -> "⌁"; else -> "◈" },
                                            color = if (isSelected) Color(0xFFFFB184) else Color(0xFFB4BBC5),
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    Text(
                                        displayName,
                                        modifier = Modifier.weight(1f),
                                        color = if (isSelected) Color(0xFFFFB184) else if (model.available) White else Muted,
                                        fontSize = 13.sp,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            },
                            onClick = { onSelectModel(model.id); reasoningMenuOpen = false },
                            trailingIcon = {
                                if (isSelected) {
                                    Box(
                                        Modifier.size(21.dp).clip(CircleShape).background(Color(0x33E67E51)),
                                        contentAlignment = Alignment.Center
                                    ) { Text("✓", color = Orange, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                                }
                            }
                        )
                    }
                    Spacer(Modifier.height(7.dp))
                }
            }
            IconButton(
                onClick = { if (codeMode) onRunCode(draft) else onSend() }, enabled = ((codeMode && draft.isNotBlank()) || (!codeMode && (draft.isNotBlank() || imageAttached))) && !sending,
                modifier = Modifier.size(42.dp).clip(RoundedCornerShape(15.dp)).background(if (((codeMode && draft.isNotBlank()) || (!codeMode && (draft.isNotBlank() || imageAttached))) && !sending) Orange else Color(0xFF353A42))
            ) { Icon(Icons.AutoMirrored.Filled.Send, null, tint = White, modifier = Modifier.size(19.dp)) }
        }
    }
}

@Composable
private fun MessagePhotoTile(path: String, modifier: Modifier = Modifier) {
    val imageBitmap = remember(path) {
        try { BitmapFactory.decodeFile(path)?.asImageBitmap() } catch (_: Exception) { null }
    }
    if (imageBitmap != null) {
        Image(
            bitmap = imageBitmap,
            contentDescription = "Прикреплённое фото",
            contentScale = ContentScale.Crop,
            modifier = modifier.clip(RoundedCornerShape(11.dp))
        )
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
    val transition = rememberInfiniteTransition(label = "flamer_companion_motion")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when {
                    thinking || mood in setOf("thinking", "thinking_hard", "analyze", "searching") -> 3000
                    mood in setOf("excited", "happy", "love", "celebrate", "success", "binky", "dance", "wave") -> 1550
                    mood in setOf("rest", "sleepy", "tired") -> 5600
                    else -> 3400
                },
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "body_phase"
    )
    val wave = kotlin.math.sin(phase).toFloat()
    val wave2 = kotlin.math.sin(phase * 1.37f + 1.1f).toFloat()

    val leftRaiseTarget = when (mood) {
        "celebrate", "success", "excited", "happy", "welcome", "dance" -> 0.22f
        "thinking", "thinking_hard", "curious", "idea" -> 0.12f
        "sad", "apologize", "tired", "sleepy" -> -0.07f
        "wave", "greeting", "goodbye" -> 0.06f
        else -> 0.035f
    }
    val rightRaiseTarget = when (mood) {
        "wave", "greeting", "goodbye" -> 0.36f
        "celebrate", "success", "excited", "happy", "welcome", "dance" -> 0.22f
        "thinking", "thinking_hard", "curious", "idea" -> 0.015f
        "sad", "apologize", "tired", "sleepy" -> -0.07f
        else -> 0.035f
    }
    val leftRaise by animateFloatAsState(
        targetValue = leftRaiseTarget,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 145f),
        label = "left_arm_raise"
    )
    val rightRaise by animateFloatAsState(
        targetValue = rightRaiseTarget,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 145f),
        label = "right_arm_raise"
    )

    val bounce = when (mood) {
        "binky", "celebrate", "celebration", "success" -> 5f
        "bounce", "surprised", "excited", "happy", "laugh" -> 3.5f
        "rest", "sleepy", "tired" -> 0.5f
        else -> 1.5f
    }
    val bob = wave * bounce
    val accentVisible = mood in setOf(
        "happy", "excited", "love", "celebrate", "success", "binky",
        "dance", "playful", "welcome", "greeting", "wave", "laugh"
    )

    Box(modifier) {
        // Ambient details stay behind the mascot.
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (accentVisible) {
                val sparkleAlpha = (0.55f + wave * 0.25f).coerceIn(0.2f, 0.9f)
                val sparkleColor = Color(0xFFFFC078).copy(alpha = sparkleAlpha)
                val points = listOf(
                    androidx.compose.ui.geometry.Offset(w * 0.19f, h * 0.25f + wave * 3f),
                    androidx.compose.ui.geometry.Offset(w * 0.81f, h * 0.31f - wave2 * 3f),
                    androidx.compose.ui.geometry.Offset(w * 0.84f, h * 0.13f + wave2 * 2f)
                )
                points.forEachIndexed { index, point ->
                    val radius = if (index == 1) w * 0.018f else w * 0.013f
                    drawLine(sparkleColor, androidx.compose.ui.geometry.Offset(point.x - radius, point.y), androidx.compose.ui.geometry.Offset(point.x + radius, point.y), strokeWidth = w * 0.012f, cap = StrokeCap.Round)
                    drawLine(sparkleColor, androidx.compose.ui.geometry.Offset(point.x, point.y - radius), androidx.compose.ui.geometry.Offset(point.x, point.y + radius), strokeWidth = w * 0.012f, cap = StrokeCap.Round)
                }
            }
            if (thinking || mood in setOf("thinking", "thinking_hard", "analyze", "searching")) {
                val dotAlpha = (0.45f + wave * 0.35f).coerceIn(0.15f, 0.85f)
                listOf(0.0f, 0.07f, 0.14f).forEachIndexed { index, dx ->
                    drawCircle(Color(0xFFFFC078).copy(alpha = dotAlpha), w * (0.018f - index * 0.003f), androidx.compose.ui.geometry.Offset(w * (0.72f + dx), h * (0.12f - index * 0.045f)))
                }
            }
        }

        // Integrated flame extensions: short, tapered continuations of the mascot silhouette.
        // No separate palms, fingers, joints or mechanical-looking limbs.
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            fun drawFlameExtension(dir: Float, raise: Float, sway: Float) {
                val root = androidx.compose.ui.geometry.Offset(w * (0.5f + dir * 0.285f), h * 0.625f + bob)
                val tip = androidx.compose.ui.geometry.Offset(w * (0.5f + dir * (0.425f + sway * 0.012f)), h * (0.625f - raise * 0.52f + sway * 0.018f) + bob)
                val path = Path().apply {
                    moveTo(root.x, root.y - h * 0.025f)
                    cubicTo(root.x + dir * w * 0.055f, root.y - h * 0.055f, tip.x - dir * w * 0.055f, tip.y - h * 0.045f, tip.x, tip.y)
                    cubicTo(tip.x - dir * w * 0.025f, tip.y + h * 0.055f, root.x + dir * w * 0.045f, root.y + h * 0.045f, root.x, root.y + h * 0.025f)
                    close()
                }
                drawPath(path, Color(0xFF9E3024))
                drawPath(path, Brush.linearGradient(
                    colors = listOf(Color(0xFFFFC16F), Color(0xFFF4772E), Color(0xFFE6532D)),
                    start = root, end = tip
                ))
                val inner = Path().apply {
                    moveTo(root.x, root.y - h * 0.008f)
                    quadraticTo(root.x + dir * w * 0.07f, root.y - h * 0.035f, tip.x - dir * w * 0.012f, tip.y + h * 0.004f)
                }
                drawPath(inner, Color(0xFFFFD99A).copy(alpha = 0.48f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = w * 0.008f, cap = StrokeCap.Round))
            }
            drawFlameExtension(-1f, leftRaise, wave * 0.55f)
            drawFlameExtension(1f, rightRaise, wave2 * 0.55f)
        }

        val mascotPulse = 1f + wave * if (thinking) 0.006f else 0.012f
        Image(
            painter = androidx.compose.ui.res.painterResource(id = R.drawable.flamer_mascot_body),
            contentDescription = "Огонёк FLAMER",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxWidth(0.82f)
                .fillMaxHeight(0.86f)
                .align(Alignment.Center)
                .graphicsLayer {
                    translationY = bob
                    scaleX = mascotPulse
                    scaleY = mascotPulse
                }
        )

        // The original eyes are redrawn at their exact vector coordinates.
        // Expression changes only their proportions/gaze; there is deliberately no blink animation.
        val eyeScaleXTarget = when {
            mood in setOf("happy", "love", "welcome", "celebrate", "success", "playful") -> 1.10f
            mood in setOf("sleepy", "tired", "rest", "sad", "apologize") -> 0.96f
            mood in setOf("curious", "surprised", "idea", "peek", "excited") -> 0.94f
            else -> 1f
        }
        val eyeScaleYTarget = when {
            mood in setOf("happy", "love", "welcome", "celebrate", "success", "playful") -> 0.88f
            mood in setOf("sleepy", "tired", "rest") -> 0.90f
            mood in setOf("sad", "apologize") -> 1.06f
            mood in setOf("curious", "surprised", "idea", "peek", "excited") -> 1.12f
            thinking || mood in setOf("thinking", "thinking_hard", "analyze", "searching") -> 0.96f
            else -> 1f
        }
        val eyeGazeTarget = when {
            thinking || mood in setOf("thinking", "thinking_hard", "analyze", "searching") -> -3.5f
            mood in setOf("curious", "idea", "peek") -> 2.5f
            else -> 0f
        }
        val eyeScaleX by animateFloatAsState(
            targetValue = eyeScaleXTarget,
            animationSpec = spring(dampingRatio = 0.82f, stiffness = 190f),
            label = "eye_expression_width"
        )
        val eyeScaleY by animateFloatAsState(
            targetValue = eyeScaleYTarget,
            animationSpec = spring(dampingRatio = 0.82f, stiffness = 190f),
            label = "eye_expression_height"
        )
        val eyeGaze by animateFloatAsState(
            targetValue = eyeGazeTarget,
            animationSpec = spring(dampingRatio = 0.82f, stiffness = 190f),
            label = "eye_expression_gaze"
        )
        Canvas(
            Modifier
                .fillMaxWidth(0.82f)
                .fillMaxHeight(0.86f)
                .align(Alignment.Center)
                .graphicsLayer {
                    translationY = bob
                    scaleX = mascotPulse
                    scaleY = mascotPulse
                }
        ) {
            val side = minOf(size.width, size.height)
            val unit = side / 512f
            val offsetX = (size.width - side) / 2f
            val offsetY = (size.height - side) / 2f
            fun px(x: Float) = offsetX + x * unit
            fun py(y: Float) = offsetY + y * unit

            val face = Path().apply {
                moveTo(px(139f), py(306f))
                cubicTo(px(169f), py(270f), px(220f), py(255f), px(270f), py(267f))
                cubicTo(px(318f), py(279f), px(359f), py(309f), px(367f), py(340f))
                cubicTo(px(375f), py(372f), px(344f), py(399f), px(293f), py(412f))
                cubicTo(px(241f), py(426f), px(185f), py(410f), px(151f), py(382f))
                cubicTo(px(126f), py(362f), px(122f), py(329f), px(139f), py(306f))
                close()
            }
            drawPath(face, Color(0xFF0B0D10))

            fun drawOriginalEye(centerX: Float) {
                val center = androidx.compose.ui.geometry.Offset(px(centerX + eyeGaze), py(350f))
                val eyeWidth = 38f * unit * eyeScaleX
                val eyeHeight = 64f * unit * eyeScaleY
                drawRoundRect(
                    color = Color(0xFFFFB347),
                    topLeft = androidx.compose.ui.geometry.Offset(center.x - eyeWidth / 2f, center.y - eyeHeight / 2f),
                    size = androidx.compose.ui.geometry.Size(eyeWidth, eyeHeight),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(
                        eyeWidth / 2f, eyeHeight / 2f
                    )
                )
            }
            drawOriginalEye(205f)
            drawOriginalEye(292f)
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
    var selectedPeriod by remember { mutableStateOf("Все") }
    val searched = chats.filter { chat ->
        chat.messages.isNotEmpty() && (
            query.isBlank() ||
            chat.title.contains(query, true) ||
            chat.messages.any { it.text.contains(query, true) }
        )
    }
    val filtered = searched.filter { selectedPeriod == "Все" || historyGroup(it.updated) == selectedPeriod }
    val grouped = filtered.groupBy { historyGroup(it.updated) }
    val totalMessages = chats.sumOf { it.messages.size }

    Column(modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("История", color = White, fontSize = 27.sp, fontWeight = FontWeight.Bold)
                Text("ТВОИ ПРЕДЫДУЩИЕ ДИАЛОГИ", color = Muted, fontSize = 9.sp, letterSpacing = 1.35.sp, fontWeight = FontWeight.Medium)
                Text("${chats.size} диалогов · $totalMessages сообщений", color = SoftText, fontSize = 11.sp)
            }
            Spacer(Modifier.weight(1f))
            Surface(onClick = onNew, color = Panel, shape = RoundedCornerShape(14.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Border), modifier = Modifier.size(43.dp)) {
                Box(contentAlignment = Alignment.Center) { Icon(Icons.Default.Add, "Новый чат", tint = Orange) }
            }
        }
        OutlinedTextField(
            value = query, onValueChange = onQuery, modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Поиск по всем сообщениям", color = Muted) }, singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Orange, unfocusedBorderColor = Border, focusedTextColor = White, unfocusedTextColor = White, cursorColor = Orange)
        )
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 9.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            listOf("Все", "Сегодня", "Вчера", "Ранее").forEach { period ->
                FilterChip(
                    selected = selectedPeriod == period,
                    onClick = { selectedPeriod = period },
                    label = { Text(period) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Color(0xFF33271F),
                        selectedLabelColor = Color(0xFFFFC5A8),
                        containerColor = Panel,
                        labelColor = Muted
                    )
                )
            }
        }
        Text("Найдено: ${filtered.size} диалогов", color = Muted, fontSize = 10.sp, modifier = Modifier.padding(bottom = 2.dp))
        if (filtered.isEmpty() && query.isBlank() && selectedPeriod == "Все") {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    FlameBuddy(false, Modifier.size(62.dp), "calm", false)
                    Text("Пока нет диалогов", color = White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text("Начни разговор — он появится здесь.", color = Muted, fontSize = 13.sp)
                    TextButton(onClick = onNew) { Text("Начать первый диалог", color = Orange) }
                }
            }
        } else if (filtered.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("Ничего не найдено. Попробуй изменить поиск или период.", color = Muted, fontSize = 12.sp)
            }
        } else {
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(top = 9.dp, bottom = 18.dp)
            ) {
                listOf("Сегодня", "Вчера", "Ранее").forEach { group ->
                    val groupChats = grouped[group].orEmpty()
                    if (groupChats.isNotEmpty()) {
                        item(key = "header-$group") {
                            Text(group.uppercase(), color = Orange, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp, modifier = Modifier.padding(top = 8.dp, bottom = 3.dp))
                        }
                        items(groupChats, key = { it.id }) { chat ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Panel)
                                    .clickable { onOpen(chat.id) }
                                    .padding(start = 16.dp, end = 7.dp, top = 14.dp, bottom = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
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
    importStatus: String?,
    onImportHistory: () -> Unit,
    onRefresh: () -> Unit
) {
    LaunchedEffect(Unit) { onRefresh() }
    var nowEpochMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowEpochMs = System.currentTimeMillis()
            kotlinx.coroutines.delay(1000L)
        }
    }
    val provider = limits?.optJSONObject("provider_limits")?.optJSONObject("flamer-groq")
    val providerSampleAt = limits?.optLong("provider_limits_updated_at_epoch_ms", 0L) ?: 0L
    val requestReset = provider?.optString("requests_reset").orEmpty()
    val tokenReset = provider?.optString("tokens_reset").orEmpty()
    val storageChars = chats.sumOf { chat -> chat.title.length + chat.messages.sumOf { it.text.length } }
    val storageKb = (storageChars * 2L / 1024L).coerceAtLeast(1L)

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
                        Text(when { loading -> "Проверка AI Core"; error != null -> "Ошибка соединения"; limits != null -> "AI Core отвечает"; else -> "Не проверено" }, color = SoftText, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    }
                }
                Text("Сервер Flamer AI Core · адрес скрыт", color = Muted, fontSize = 11.sp)
                TextButton(onClick = onRefresh, contentPadding = PaddingValues(0.dp), enabled = !loading) { Text(if (loading) "Проверяем…" else "Проверить соединение", color = Orange) }
            }
        }
        Surface(color = Panel, shape = RoundedCornerShape(20.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("ОБЩИЕ И МОДЕЛЬНЫЕ ЛИМИТЫ", color = Orange, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp)
                        Text("Использование FLAMER и остатки провайдеров", color = White, fontSize = 14.sp)
                    }
                    TextButton(onClick = onRefresh, enabled = !loading) { Text(if (loading) "Загрузка…" else "Обновить", color = Orange) }
                }
                if (error != null) {
                    Text("Не удалось загрузить: $error", color = Color(0xFFFFB18F), fontSize = 12.sp)
                } else if (limits == null) {
                    Text("Получаем статистику AI Core…", color = Muted, fontSize = 12.sp)
                } else {
                    val requestRemaining = provider?.optString("requests_remaining").orEmpty()
                    val requestLimit = provider?.optString("requests_limit").orEmpty()
                    val tokenRemaining = provider?.optString("tokens_remaining").orEmpty()
                    val tokenLimit = provider?.optString("tokens_limit").orEmpty()
                    val requestFraction = quotaRemainingFraction(requestRemaining, requestLimit)
                    val tokenFraction = quotaRemainingFraction(tokenRemaining, tokenLimit)

                    Text("ЗАПРОСЫ В ДЕНЬ", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                    Text(if (requestRemaining.isNotBlank() && requestLimit.isNotBlank()) "$requestRemaining из $requestLimit осталось" else "Ждём первый ответ Groq", color = White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    requestFraction?.let { fraction ->
                        LinearProgressIndicator(
                            progress = fraction,
                            modifier = Modifier.fillMaxWidth().height(7.dp).clip(CircleShape),
                            color = Orange,
                            trackColor = Border
                        )
                        Text("${(fraction * 100).roundToInt()}% лимита запросов осталось", color = Muted, fontSize = 10.sp)
                    }
                    if (requestReset.isNotBlank()) {
                        Text("Окно запросов обновится: ${formatGroqResetCountdown(requestReset, providerSampleAt, nowEpochMs)}", color = Muted, fontSize = 11.sp)
                    }
                    Divider(color = Border)
                    Text("ТОКЕНЫ В МИНУТУ", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                    Text(if (tokenRemaining.isNotBlank() && tokenLimit.isNotBlank()) "$tokenRemaining из $tokenLimit осталось" else "Ждём первый ответ Groq", color = White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    tokenFraction?.let { fraction ->
                        LinearProgressIndicator(
                            progress = fraction,
                            modifier = Modifier.fillMaxWidth().height(7.dp).clip(CircleShape),
                            color = Orange,
                            trackColor = Border
                        )
                        Text("${(fraction * 100).roundToInt()}% лимита токенов осталось", color = Muted, fontSize = 10.sp)
                    }
                    if (tokenReset.isNotBlank()) {
                        Text("Окно токенов обновится: ${formatGroqResetCountdown(tokenReset, providerSampleAt, nowEpochMs)}", color = Muted, fontSize = 11.sp)
                    }
                    if (providerSampleAt > 0L) {
                        Text("Последние заголовки Groq: ${SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(providerSampleAt))}", color = SoftText, fontSize = 10.sp)
                    } else {
                        Text("Точные таймеры появятся после первого ответа модели.", color = SoftText, fontSize = 10.sp)
                    }
                    Divider(color = Border)
                    Text("ПО МОДЕЛЯМ СЕГОДНЯ (UTC)", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                    val modelArray = limits.optJSONArray("models") ?: JSONArray()
                    if (modelArray.length() == 0) Text("Статистика моделей появится после обновления.", color = Muted, fontSize = 11.sp)
                    for (i in 0 until modelArray.length()) {
                        val item = modelArray.optJSONObject(i) ?: continue
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(item.optString("name"), color = White, fontSize = 12.sp)
                                Text("${item.optInt("requests_today")} запросов · ${item.optInt("used_tokens_today")} токенов", color = Muted, fontSize = 10.sp)
                            }
                            Text(if (item.optBoolean("available")) "ДОСТУПНА" else "НЕДОСТУПНА", color = if (item.optBoolean("available")) Color(0xFF79B58C) else Color(0xFFE07B65), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Divider(color = Border)
                    Text("ОБЩЕЕ ИСПОЛЬЗОВАНИЕ FLAMER СЕГОДНЯ (UTC)", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                    Text("Запросы: ${limits.optInt("requests_used_by_flamer_today")}", color = White, fontSize = 13.sp)
                    Text("Токены: ${limits.optInt("total_tokens_used_by_flamer_today")}  ·  вход: ${limits.optInt("input_tokens_used_by_flamer_today")}  ·  ответ: ${limits.optInt("output_tokens_used_by_flamer_today")}", color = White, fontSize = 13.sp)
                    Text("Счётчик учитывает запросы через FLAMER. Запросы других приложений с тем же Groq-ключом сюда не входят. На бесплатном Render счётчик может сброситься при перезапуске сервера.", color = Muted, fontSize = 11.sp, lineHeight = 16.sp)
                    Text("Groq показывает лимит запросов в сутки и лимит токенов в минуту. Дневной остаток токенов через эти заголовки не получить.", color = SoftText, fontSize = 11.sp, lineHeight = 16.sp)
                }
            }
        }
        Surface(color = Panel, shape = RoundedCornerShape(20.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text("ДАННЫЕ И ИСТОРИЯ", color = Orange, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp)
                Text("Диалогов: ${chats.size} · сообщений: ${chats.sumOf { it.messages.size }}", color = White, fontSize = 13.sp)
                Text("История хранится локально на этом устройстве. Примерный объём текста: ${storageKb} КБ.", color = Muted, fontSize = 11.sp, lineHeight = 16.sp)
                Text("Можно перенести переписки из прежней версии FLAMER с помощью сохранённой резервной копии.", color = Muted, fontSize = 11.sp, lineHeight = 16.sp)
                OutlinedButton(onClick = onImportHistory, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), enabled = !loading) { Text("Восстановить переписки") }
                importStatus?.let {
                    Text(it, color = if (it.startsWith("Не удалось")) Color(0xFFFFB18F) else SoftText, fontSize = 11.sp, lineHeight = 16.sp)
                }
                OutlinedButton(onClick = onClearHistory, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFFF8B78))) { Text("Очистить историю") }
            }
        }
        Spacer(Modifier.height(18.dp))
        Text("FLAMER  /  VERSION 0.9.0", color = Muted, fontSize = 10.sp, letterSpacing = 1.15.sp, fontWeight = FontWeight.Medium)
        Text(
            "FLAMER — ИИ-помощник. Ответы могут быть неточными, неполными или устаревшими. Проверяйте важные факты, медицинские, юридические и финансовые решения по надёжным источникам. Не отправляйте пароли, коды доступа и конфиденциальные данные.",
            color = Muted, fontSize = 11.sp, lineHeight = 16.sp
        )
        Text("by FLAMER TEAM", color = Orange, fontSize = 10.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.SemiBold)
    }
}

private fun quotaRemainingFraction(remaining: String, limit: String): Float? {
    val left = remaining.trim().replace(",", ".").toDoubleOrNull() ?: return null
    val total = limit.trim().replace(",", ".").toDoubleOrNull() ?: return null
    if (total <= 0.0) return null
    return (left / total).toFloat().coerceIn(0f, 1f)
}

private fun parseGroqResetSeconds(raw: String): Double? {
    val value = raw.trim()
    val match = Regex("""^(?:(\d+(?:\.\d+)?)h)?(?:(\d+(?:\.\d+)?)m)?(?:(\d+(?:\.\d+)?)s)?$""", RegexOption.IGNORE_CASE).matchEntire(value)
        ?: return value.removeSuffix("s").toDoubleOrNull()
    val parts = match.groupValues.drop(1)
    if (parts.all { it.isBlank() }) return null
    val hours = parts[0].toDoubleOrNull() ?: 0.0
    val minutes = parts[1].toDoubleOrNull() ?: 0.0
    val seconds = parts[2].toDoubleOrNull() ?: 0.0
    return hours * 3600.0 + minutes * 60.0 + seconds
}

private fun formatGroqResetCountdown(raw: String, sampledAt: Long, now: Long): String {
    val resetSeconds = parseGroqResetSeconds(raw) ?: return "нет корректных данных"
    if (sampledAt <= 0L) return "ожидаем отметку времени Groq"
    val elapsed = (now - sampledAt).coerceAtLeast(0L) / 1000.0
    val remaining = resetSeconds - elapsed
    if (remaining <= 0.0) return "окно должно было обновиться · ждём свежий ответ Groq"
    var seconds = kotlin.math.ceil(remaining).toLong()
    val hours = seconds / 3600L
    seconds %= 3600L
    val minutes = seconds / 60L
    seconds %= 60L
    return when {
        hours > 0L -> "${hours}ч ${minutes}м ${seconds}с"
        minutes > 0L -> "${minutes}м ${seconds}с"
        else -> "${seconds}с"
    }
}


private fun saveChatImage(context: Context, uri: Uri): String {
    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        ?: throw IllegalStateException("Не удалось сохранить прикреплённое фото.")
    if (bytes.isEmpty() || bytes.size > 7 * 1024 * 1024) {
        throw IllegalArgumentException("Размер фото должен быть не больше 7 МБ.")
    }
    val mime = context.contentResolver.getType(uri)?.lowercase().orEmpty()
    val extension = when (mime) {
        "image/png" -> "png"
        "image/webp" -> "webp"
        "image/gif" -> "gif"
        else -> "jpg"
    }
    val directory = File(context.filesDir, "chat_images").apply { mkdirs() }
    val target = File(directory, "${UUID.randomUUID()}.$extension")
    target.writeBytes(bytes)
    return target.absolutePath
}

private class SessionRequestException(
    val status: Int,
    val detail: String
) : Exception(detail)

private suspend fun getFlamerAccessToken(context: Context): String = withContext(Dispatchers.IO) {
    val prefs = context.getSharedPreferences("flamer_auth", Context.MODE_PRIVATE)
    val now = System.currentTimeMillis()
    val currentToken = prefs.getString("access_token", "").orEmpty()
    val expiresAt = prefs.getLong("expires_at", 0L)
    if (currentToken.isNotBlank() && expiresAt > now + 90_000L) {
        return@withContext currentToken
    }

    fun requestSession(path: String, body: JSONObject): JSONObject {
        val base = BuildConfig.FLAMER_API_BASE_URL.trim().trimEnd('/')
        if (base.isBlank()) throw IllegalStateException("Адрес AI Core не задан.")
        val connection = (URL("$base$path").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
            readTimeout = 20000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        try {
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val responseText = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val json = if (responseText.isNotBlank()) JSONObject(responseText) else JSONObject()
            if (status !in 200..299) {
                val detail = json.optString("detail").ifBlank {
                    "Сервер вернул HTTP $status без описания ошибки."
                }
                throw SessionRequestException(status, detail)
            }
            return json
        } finally {
            connection.disconnect()
        }
    }

    val refreshToken = prefs.getString("refresh_token", "").orEmpty()
    val session = if (refreshToken.isNotBlank()) {
        try {
            requestSession("/v1/auth/refresh", JSONObject().put("refresh_token", refreshToken))
        } catch (e: SessionRequestException) {
            // Never silently replace an existing identity: doing so would split
            // long-term memory across anonymous Supabase users.
            throw IllegalStateException(
                "Не удалось обновить существующую сессию FLAMER (HTTP ${e.status}). " +
                    "Новая учётная запись не создавалась, сохранённая память не затронута. " +
                    "Причина: ${e.detail}"
            )
        } catch (e: Exception) {
            // Network and unexpected failures must not silently create a new identity.
            throw IllegalStateException(
                "Не удалось связаться с сервером для обновления сессии FLAMER. " +
                    "Новая учётная запись не создавалась. Причина: ${e.message ?: e.javaClass.simpleName}"
            )
        }
    } else {
        requestSession("/v1/auth/anonymous", JSONObject())
    }

    val accessToken = session.optString("access_token")
    val newRefreshToken = session.optString("refresh_token")
    if (accessToken.isBlank() || newRefreshToken.isBlank()) {
        throw IllegalStateException("Сервер не вернул данные сессии FLAMER.")
    }
    val expiresIn = session.optLong("expires_in", 3600L).coerceAtLeast(60L)
    prefs.edit()
        .putString("access_token", accessToken)
        .putString("refresh_token", newRefreshToken)
        .putLong("expires_at", System.currentTimeMillis() + expiresIn * 1000L)
        .apply()
    accessToken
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


private suspend fun executeFlamerCode(code: String, context: Context): String = withContext(Dispatchers.IO) {
    val accessToken = getFlamerAccessToken(context)
    val base = BuildConfig.FLAMER_API_BASE_URL.trim().trimEnd('/')
    if (base.isBlank()) throw IllegalStateException("Адрес AI Core не задан.")
    val connection = (URL("$base/v1/code/execute").openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        connectTimeout = 15000
        readTimeout = 120000
        doOutput = true
        setRequestProperty("Content-Type", "application/json; charset=utf-8")
        setRequestProperty("Authorization", "Bearer $accessToken")
    }
    try {
        val body = JSONObject()
            .put("language", "python")
            .put("code", code)
            .put("timeout_seconds", 8)
        connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        val status = connection.responseCode
        val stream = if (status in 200..299) connection.inputStream else connection.errorStream
        val responseText = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        val json = if (responseText.isNotBlank()) JSONObject(responseText) else JSONObject()
        if (status !in 200..299) {
            throw IllegalStateException(json.optString("detail").ifBlank { "Ошибка сервера ($status)." })
        }
        val exitCode = json.optInt("exit_code", -1)
        val stdout = json.optString("stdout")
        val stderr = json.optString("stderr")
        buildString {
            append(if (exitCode == 0) "Выполнение завершено успешно." else "Код завершился с ошибкой (exit code $exitCode).")
            append("\nВремя: ").append(json.optLong("elapsed_ms")).append(" мс")
            if (stdout.isNotBlank()) append("\n\nstdout:\n").append(stdout)
            if (stderr.isNotBlank()) append("\n\nstderr:\n").append(stderr)
            if (json.optBoolean("output_truncated")) append("\n\n[Вывод ограничен сервером.]")
        }
    } finally {
        connection.disconnect()
    }
}

private suspend fun sendToFlamerCore(
    message: String,
    context: Context,
    imageUris: List<Uri> = emptyList(),
    previousMessages: List<Msg> = emptyList(),
    reasoningEffort: String = "low",
    modelId: String = "flamer-groq",
): String = withContext(Dispatchers.IO) {
    val accessToken = getFlamerAccessToken(context)
    val base = BuildConfig.FLAMER_API_BASE_URL.trim().trimEnd('/')
    if (base.isBlank()) throw IllegalStateException("Адрес AI Core не задан.")
    val connection = (URL("$base/v1/chat").openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        connectTimeout = 20000
        readTimeout = 120000
        doOutput = true
        setRequestProperty("Content-Type", "application/json; charset=utf-8")
        setRequestProperty("Authorization", "Bearer $accessToken")
    }
    try {
        val history = JSONArray().apply {
            previousMessages.takeLast(12).forEach { item ->
                val content = item.text.takeLast(4000).ifBlank {
                    if (item.user && item.imagePaths.isNotEmpty()) "[Пользователь ранее прикреплял " + item.imagePaths.size + " изображений.]" else ""
                }
                if (content.isNotBlank()) put(JSONObject()
                    .put("role", if (item.user) "user" else "assistant")
                    .put("content", content))
            }
        }
        val body = JSONObject().put("message", message)
            .put("history", history)
            .put("reasoning_effort", reasoningEffort)
            .put("model_id", modelId)
        if (imageUris.size > 3) throw IllegalArgumentException("Можно прикрепить не больше 3 фото.")
        if (imageUris.isNotEmpty()) {
            val encodedImages = JSONArray()
            imageUris.forEach { uri ->
                val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
                if (mime !in setOf("image/jpeg", "image/jpg", "image/png", "image/webp", "image/gif")) throw IllegalArgumentException("Поддерживаются фото JPEG, PNG, WebP и GIF.")
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw IllegalStateException("Не удалось открыть одно из выбранных фото.")
                if (bytes.isEmpty() || bytes.size > 7 * 1024 * 1024) throw IllegalArgumentException("Размер каждого фото должен быть не больше 7 МБ.")
                val supportedMime = if (mime == "image/jpg") "image/jpeg" else mime
                val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
                encodedImages.put("data:$supportedMime;base64,$encoded")
            }
            body.put("image_data_list", encodedImages)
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