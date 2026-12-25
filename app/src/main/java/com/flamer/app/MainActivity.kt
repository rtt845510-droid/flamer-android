package com.flamer.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Ink = Color(0xFF0B0D12)
private val Panel = Color(0xFF151923)
private val Accent = Color(0xFFFF7139)
private val Muted = Color(0xFF9299A8)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                background = Ink,
                surface = Panel,
                primary = Accent,
                secondary = Color(0xFFFFA078)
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
        containerColor = Ink,
        bottomBar = {
            NavigationBar(containerColor = Panel, modifier = Modifier.navigationBarsPadding()) {
                NavigationBarItem(selected = selectedTab == 0, onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.ChatBubbleOutline, contentDescription = "Чат") },
                    label = { Text("Чат") })
                NavigationBarItem(selected = selectedTab == 1, onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.FolderOpen, contentDescription = "Проекты") },
                    label = { Text("Проекты") })
                NavigationBarItem(selected = selectedTab == 2, onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.Settings, contentDescription = "Настройки") },
                    label = { Text("Настройки") })
            }
        }
    ) { padding ->
        when (selectedTab) {
            0 -> ChatScreen(Modifier.padding(padding))
            1 -> SimpleScreen("Проекты", "Здесь будут рабочие пространства и файлы FLAMER.", Modifier.padding(padding))
            else -> SimpleScreen("Настройки", "Версия 0.1.0\nAI Core: ещё не подключён\nРежим: MVP", Modifier.padding(padding))
        }
    }
}

@Composable
private fun ChatScreen(modifier: Modifier = Modifier) {
    var message by remember { mutableStateOf("") }
    var messages by remember { mutableStateOf(listOf("Привет! Я FLAMER. Это рабочий интерфейс MVP. Скоро подключим интеллект.")) }
    Column(modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("FLAMER", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                Text("YOUR AI COMPANION", color = Muted, fontSize = 10.sp, letterSpacing = 2.sp)
            }
            Box(Modifier.size(42.dp).background(Accent.copy(alpha = 0.14f), CircleShape),
                contentAlignment = Alignment.Center) {
                Text("F", color = Accent, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(8.dp).background(Color(0xFF55D68B), CircleShape))
            Text("Интерфейс готов · ИИ ещё не подключён", color = Muted, fontSize = 12.sp)
        }
        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { Text("Сегодня", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(vertical = 8.dp)) }
            items(messages.size) { index ->
                Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
                    Text(messages[index], color = Color(0xFFE9ECF2), modifier = Modifier.padding(16.dp))
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = message, onValueChange = { message = it },
                modifier = Modifier.weight(1f), placeholder = { Text("Написать FLAMER…") },
                shape = RoundedCornerShape(22.dp), maxLines = 3)
            androidx.compose.material3.Button(onClick = {
                if (message.isNotBlank()) {
                    messages = messages + "Ты: $message"
                    message = ""
                }
            }, shape = CircleShape) { Text("↑", fontSize = 20.sp) }
        }
    }
}

@Composable
private fun SimpleScreen(title: String, description: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(title, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
            Text(description, color = Muted, modifier = Modifier.padding(18.dp))
        }
    }
}
