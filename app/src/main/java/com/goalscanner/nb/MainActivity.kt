package com.goalscanner.nb

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

private val Bg = Color(0xFF0B1118)
private val Panel = Color(0xFF151F2B)
private val Accent = Color(0xFF55E69A)
private val Muted = Color(0xFF91A0AF)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { GoalScannerApp() }
    }
}

@Composable
private fun GoalScannerApp() {
    var sport by remember { mutableStateOf("Футбол") }
    var status by remember { mutableStateOf("Проверка источника ещё не запускалась") }
    var details by remember { mutableStateOf("NB-Bet: не проверено") }
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    MaterialTheme(colorScheme = darkColorScheme(background = Bg, surface = Panel, primary = Accent, onBackground = Color.White, onSurface = Color.White)) {
        Column(Modifier.fillMaxSize().background(Bg).padding(16.dp)) {
            Text("GOAL SCANNER", color = Accent, fontSize = 25.sp, fontWeight = FontWeight.Black)
            Text("NB 1.0 · независимая сборка", color = Muted, fontSize = 12.sp)
            Spacer(Modifier.height(20.dp))
            Text("ВИД СПОРТА", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                listOf("Футбол", "Хоккей", "Баскетбол", "Гандбол").forEach { item ->
                    FilterChip(selected = sport == item, onClick = { sport = item }, label = { Text(item, fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Accent, selectedLabelColor = Bg))
                }
            }
            Spacer(Modifier.height(18.dp))
            Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(16.dp)) {
                    Text("ИСТОЧНИК ДАННЫХ", color = Accent, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Text("NB-Bet · бесплатный доступ", fontWeight = FontWeight.SemiBold)
                    Text(details, color = Muted, fontSize = 12.sp)
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = {
                        loading = true
                        status = "Проверяем доступность NB-Bet…"
                        scope.launch {
                            details = NbBetProbe.check()
                            status = if (details.startsWith("Сайт отвечает")) "Проверка завершена" else "Нужна дополнительная проверка"
                            loading = false
                        }
                    }, enabled = !loading, colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Bg)) {
                        Icon(Icons.Default.Refresh, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (loading) "Проверяем…" else "Проверить NB-Bet")
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(16.dp)) {
                    Text("СТАТУС СКАНЕРА", color = Accent, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text(status)
                    Spacer(Modifier.height(5.dp))
                    Text("Матчи и прогнозы появятся после подключения и проверки источников. Демонстрационные данные не используются.", color = Muted, fontSize = 12.sp)
                }
            }
            Spacer(Modifier.height(14.dp))
            Text("РАЗДЕЛЫ", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item { FeatureRow("Матчи", "Расписание и результаты") }
                item { FeatureRow("Тоталы", "ТБ / ТМ и индивидуальные тоталы") }
                item { FeatureRow("Hot Trend", "Форма команды на последних 6 матчах") }
                item { FeatureRow("История", "H2H и последние результаты") }
                item { FeatureRow("Надёжность данных", "Дата обновления и предупреждения") }
            }
            Spacer(Modifier.weight(1f))
            Text("Версия 1.0 · источник пока в режиме проверки", color = Muted, fontSize = 10.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
        }
    }
}

@Composable
private fun FeatureRow(title: String, subtitle: String) {
    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(12.dp)) {
        Row(Modifier.fillMaxWidth().padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold)
                Text(subtitle, color = Muted, fontSize = 11.sp)
            }
            Text("—", color = Accent, fontSize = 20.sp)
        }
    }
}
