package com.flamer.app

import android.os.Bundle
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Background = Color(0xFF0B0C0F)
private val Surface = Color(0xFF15171C)
private val SurfaceRaised = Color(0xFF1C1F25)
private val Orange = Color(0xFFFF7139)
private val OrangeLight = Color(0xFFFFA06F)
private val White = Color(0xFFF5F5F6)
private val Muted = Color(0xFF9296A1)
private val Green = Color(0xFF65D6A0)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                background = Background,
                surface = Surface,
                primary = Orange,
                secondary = OrangeLight,
                onBackground = White,
                onSurface = White
            )) {
                FlamerApp()
            }
        }
    }
}

@Composable
private fun FlamerApp() {
    var selectedTab by remember { mutableIntStateOf(0) }
    Scaffold(
        containerColor = Background,
        bottomBar = {
            NavigationBar(
                containerColor = Color(0xFF111318),
                contentColor = Muted,
                modifier = Modifier.navigationBarsPadding()
            ) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = "Чат") },
                    label = { Text("Чат", fontSize = 11.sp) }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.FolderOpen, contentDescription = "Проекты") },
                    label = { Text("Проекты", fontSize = 11.sp) }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.Tune, contentDescription = "Настройки") },
                    label = { Text("Настройки", fontSize = 11.sp) }
                )
            }
        }
    ) { padding ->
        when (selectedTab) {
            0 -> ChatScreen(Modifier.padding(padding))
            1 -> ProjectsScreen(Modifier.padding(padding))
            else -> SettingsScreen(Modifier.padding(padding))
        }
    }
}

@Composable
private fun BrandHeader() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .shadow(14.dp, RoundedCornerShape(16.dp), ambientColor = Orange.copy(alpha = 0.22f), spotColor = Orange.copy(alpha = 0.25f))
                    .clip(RoundedCornerShape(16.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFFFFA06F), Color(0xFFFF6238), Color(0xFFB93626)))),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Bolt, contentDescription = null, tint = Color.White, modifier = Modifier.size(27.dp))
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("FLAMER", color = White, fontSize = 20.sp, fontWeight = FontWeight.Black, letterSpacing = 2.5.sp)
                Text("INTELLIGENCE, WITH CHARACTER", color = Muted, fontSize = 8.sp, letterSpacing = 1.15.sp)
            }
        }
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(Color(0xFF18221F))
                .border(1.dp, Green.copy(alpha = 0.18f), CircleShape)
                .padding(horizontal = 11.dp, vertical = 8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Box(Modifier.size(6.dp).background(Green, CircleShape))
                Text("MVP  ·  0.1", color = Color(0xFFB8D9C9), fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun ChatScreen(modifier: Modifier = Modifier) {
    var message by remember { mutableStateOf("") }
    val messages = remember { mutableStateListOf("Привет! Я FLAMER. Мой AI Core подключается — скоро мы сможем полноценно общаться.") }
    val scope = rememberCoroutineScope()
    var isSending by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 15.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        BrandHeader()

        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("ТВОЁ ПРОСТРАНСТВО", color = OrangeLight, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
            Text("Привет. Рад тебя видеть.", color = White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
            Text("О чём сегодня подумаем вместе?", color = Muted, fontSize = 14.sp)
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(25.dp),
            colors = CardDefaults.cardColors(containerColor = Surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.linearGradient(listOf(Color(0xFF30201D), Color(0xFF1B191B), Surface)))
                    .padding(19.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.SmartToy, contentDescription = null, tint = OrangeLight, modifier = Modifier.size(18.dp))
                        Text("FLAMER CORE", color = OrangeLight, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp)
                    }
                    Text("Больше, чем\nпросто чат.", color = White, fontSize = 26.sp, lineHeight = 31.sp, fontWeight = FontWeight.Bold)
                    Text("Твой будущий компаньон для идей, проектов и повседневных задач.", color = Color(0xFFC2B9B5), fontSize = 13.sp, lineHeight = 19.sp)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        Box(Modifier.size(7.dp).background(Green, CircleShape))
                        Text("Интерфейс работает · AI Core в разработке", color = Color(0xFFB9C9C0), fontSize = 10.sp)
                    }
                }
            }
        }

        Text("БЫСТРЫЙ СТАРТ", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            QuickAction("Обсудить идею", "Мозговой штурм", Icons.AutoMirrored.Filled.Chat, Modifier.weight(1f)) {
                message = "Помоги мне развить новую идею"
            }
            QuickAction("Мой проект", "Продолжить работу", Icons.Default.FolderOpen, Modifier.weight(1f)) {
                message = "Давай продолжим мой проект"
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("ПОСЛЕДНИЙ ДИАЛОГ", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp)
            Icon(Icons.Default.MoreHoriz, contentDescription = "Ещё", tint = Muted)
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            items(messages) { item ->
                Row(horizontalArrangement = Arrangement.Start, verticalAlignment = Alignment.Top) {
                    Box(
                        Modifier.size(30.dp).clip(CircleShape).background(Color(0xFF38231E)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Bolt, contentDescription = null, tint = Orange, modifier = Modifier.size(17.dp))
                    }
                    Spacer(Modifier.width(9.dp))
                    Card(
                        shape = RoundedCornerShape(topEnd = 18.dp, bottomEnd = 18.dp, bottomStart = 18.dp),
                        colors = CardDefaults.cardColors(containerColor = SurfaceRaised)
                    ) {
                        Text(item, color = Color(0xFFE2E3E7), fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(14.dp))
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().shadow(10.dp, RoundedCornerShape(25.dp)).clip(RoundedCornerShape(25.dp)).background(SurfaceRaised).padding(5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            OutlinedTextField(
                value = message,
                onValueChange = { message = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text(if (isSending) "FLAMER думает…" else "Написать FLAMER…", color = Muted, fontSize = 13.sp) },
                maxLines = 3,
                shape = RoundedCornerShape(20.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color.Transparent,
                    unfocusedBorderColor = Color.Transparent,
                    focusedTextColor = White,
                    unfocusedTextColor = White,
                    cursorColor = Orange
                )
            )
            IconButton(
                enabled = !isSending,
                onClick = {
                    val userMessage = message.trim()
                    if (userMessage.isNotEmpty() && !isSending) {
                        messages.add("Ты: $userMessage")
                        message = ""
                        isSending = true
                        scope.launch {
                            try {
                                val reply = sendToFlamerCore(userMessage)
                                messages.add("FLAMER: $reply")
                            } catch (error: Exception) {
                                messages.add("FLAMER: Не удалось получить ответ. ${error.message ?: "Проверь подключение к серверу."}")
                            } finally {
                                isSending = false
                            }
                        }
                    }
                },
                modifier = Modifier.size(46.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Orange, Color(0xFFE34D2E))))
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Отправить", tint = Color.White)
            }
        }
    }
}

@Composable
private fun QuickAction(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Card(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(19.dp),
        colors = CardDefaults.cardColors(containerColor = Surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(Brush.linearGradient(listOf(Color(0xFF553025), Color(0xFF30201D)))), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = OrangeLight, modifier = Modifier.size(18.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, color = White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, color = Muted, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun ProjectsScreen(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        BrandHeader()
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("РАБОЧЕЕ ПРОСТРАНСТВО", color = OrangeLight, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp)
            Text("Твои проекты", color = White, fontSize = 27.sp, fontWeight = FontWeight.Bold)
            Text("Идеи, задачи и файлы — в одном месте.", color = Muted, fontSize = 13.sp)
        }
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = Surface)
        ) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Box(Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF38231E)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Memory, contentDescription = null, tint = OrangeLight)
                    }
                    Text("В РАЗРАБОТКЕ", color = OrangeLight, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                }
                Text("Мои пространства", color = White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Text("Здесь будут жить твои проекты, отдельные рабочие экраны и инструменты FLAMER.", color = Muted, fontSize = 13.sp, lineHeight = 19.sp)
                Button(
                    onClick = {},
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF30201D), contentColor = OrangeLight),
                    shape = RoundedCornerShape(13.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(7.dp))
                    Text("Создать пространство")
                }
            }
        }
        Text("ЧТО ПОЯВИТСЯ ДАЛЬШЕ", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp)
        FeatureRow(Icons.Default.FolderOpen, "Файлы и документы", "Хранение материалов проекта")
        FeatureRow(Icons.Default.SmartToy, "Рабочие AI-агенты", "Помощники для отдельных задач")
        FeatureRow(Icons.Default.Bolt, "Быстрые действия", "Запуск повторяющихся процессов")
    }
}

@Composable
private fun FeatureRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(17.dp)).background(Surface).padding(15.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(13.dp)
    ) {
        Box(Modifier.size(39.dp).clip(RoundedCornerShape(12.dp)).background(SurfaceRaised), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = OrangeLight, modifier = Modifier.size(19.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = Muted, fontSize = 11.sp)
        }
        Icon(Icons.Default.ArrowForward, contentDescription = null, tint = Muted, modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun SettingsScreen(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        BrandHeader()
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("ПЕРСОНАЛИЗАЦИЯ", color = OrangeLight, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp)
            Text("Настройки", color = White, fontSize = 27.sp, fontWeight = FontWeight.Bold)
            Text("Настрой FLAMER под себя.", color = Muted, fontSize = 13.sp)
        }
        Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Surface)) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("О ПРИЛОЖЕНИИ", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                Text("FLAMER", color = White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp)
                Text("Версия 0.1.0 · Android MVP", color = Muted, fontSize = 12.sp)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(7.dp).background(Green, CircleShape))
                    Text("Интерфейс активен", color = Green, fontSize = 12.sp)
                }
                Text("AI Core ещё не подключён. Память, голос, автономные агенты и интеграции будут добавляться отдельными этапами.", color = Muted, fontSize = 12.sp, lineHeight = 18.sp)
            }
        }
        FeatureRow(Icons.Default.Tune, "Внешний вид", "Тема и оформление — скоро")
        FeatureRow(Icons.Default.Memory, "AI Core", "Состояние подключения")
        FeatureRow(Icons.Default.Settings, "О приложении", "Версия и информация")
    }
}


private suspend fun sendToFlamerCore(message: String): String = withContext(Dispatchers.IO) {
    val baseUrl = BuildConfig.FLAMER_API_BASE_URL.trim().trimEnd('/')
    if (baseUrl.isBlank()) {
        throw IllegalStateException("Адрес AI Core ещё не задан. Сначала нужно развернуть сервер.")
    }

    val connection = (URL("$baseUrl/v1/chat").openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        connectTimeout = 15000
        readTimeout = 90000
        doOutput = true
        setRequestProperty("Content-Type", "application/json; charset=utf-8")
    }

    try {
        val payload = JSONObject().put("message", message).toString()
        connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
        val status = connection.responseCode
        val stream = if (status in 200..299) connection.inputStream else connection.errorStream
        val responseText = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        val response = if (responseText.isNotBlank()) JSONObject(responseText) else JSONObject()

        if (status !in 200..299) {
            val detail = response.optString("detail").ifBlank { "Ошибка сервера ($status)." }
            throw IllegalStateException(detail)
        }

        response.optString("reply").ifBlank {
            throw IllegalStateException("Сервер вернул пустой ответ.")
        }
    } finally {
        connection.disconnect()
    }
}
