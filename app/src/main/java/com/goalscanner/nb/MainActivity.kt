package com.goalscanner.nb

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

private val Bg = Color(0xFF0B1118)
private val Panel = Color(0xFF151F2B)
private val Accent = Color(0xFF55E69A)
private val Muted = Color(0xFF91A0AF)
private val Warning = Color(0xFFFFC66D)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { GoalScannerApp() }
    }
}

@Composable
private fun GoalScannerApp() {
    val context = LocalContext.current
    var sport by remember { mutableStateOf("Футбол") }
    var rows by remember { mutableStateOf<List<MatchRow>>(emptyList()) }
    var updated by remember { mutableStateOf("ещё не обновлялось") }
    var source by remember { mutableStateOf("Источник не выбран") }
    var warnings by remember { mutableStateOf(listOf("Нажми «Сканировать», чтобы загрузить матчи.")) }
    var loading by remember { mutableStateOf(false) }
    var tab by remember { mutableStateOf("Предстоящие") }
    var highOnly by remember { mutableStateOf(false) }
    var lastError by remember { mutableStateOf("") }
    var handballKey by remember { mutableStateOf(context.getSharedPreferences("goal_scanner_data", 0).getString("handball_api_key", "").orEmpty()) }
    var hockeyKey by remember { mutableStateOf(context.getSharedPreferences("goal_scanner_data", 0).getString("hockey_api_key", "").orEmpty()) }
    var sportApiKey by remember { mutableStateOf(context.getSharedPreferences("goal_scanner_data", 0).getString("sportapi_key", context.getSharedPreferences("goal_scanner_data", 0).getString("basketball_api_key", "")).orEmpty()) }
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()

    fun refresh() {
        if (loading) return
        loading = true
        lastError = ""
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) { SportsRepository.scan(context, sport) }
                rows = result.matches
                updated = result.updatedAt
                source = result.sourceLabel
                warnings = result.warnings
            } catch (e: Exception) {
                lastError = e.message ?: "Неизвестная ошибка"
            } finally { loading = false }
        }
    }

    LaunchedEffect(sport) { refresh() }

    val today = LocalDate.now()
    val upcoming = rows.filter { !it.finished && safeDate(it.date)?.let { d -> !d.isBefore(today) && !d.isAfter(today.plusDays(3)) } == true }
    val recent = rows.filter { it.finished && safeDate(it.date)?.let { d -> !d.isBefore(today.minusDays(2)) && !d.isAfter(today) } == true }
    val display = (if (tab == "Предстоящие") upcoming else recent).filter { match ->
        !highOnly || (tab == "Предстоящие" && SportsRepository.analyze(context, match).high)
    }

    MaterialTheme(colorScheme = darkColorScheme(background = Bg, surface = Panel, primary = Accent, onBackground = Color.White, onSurface = Color.White)) {
        Column(Modifier.fillMaxSize().background(Bg).padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("GOAL SCANNER", color = Accent, fontSize = 24.sp, fontWeight = FontWeight.Black)
                    Text("NB 1.1 · спортивная аналитика", color = Muted, fontSize = 11.sp)
                }
                Button(onClick = { refresh() }, enabled = !loading, colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Bg), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) {
                    Icon(Icons.Default.Refresh, null, Modifier.size(17.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(if (loading) "Загрузка" else "Сканировать")
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                listOf("Футбол", "Хоккей", "Баскетбол", "Гандбол").forEach { item ->
                    FilterChip(selected = sport == item, onClick = { sport = item; rows = emptyList(); warnings = listOf("Нажми «Сканировать» для загрузки $item.") }, label = { Text(item, fontSize = 10.sp) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Accent, selectedLabelColor = Bg))
                }
            }
            if (sport == "Гандбол" || sport == "Хоккей" || sport == "Баскетбол" || sport == "Футбол") {
                val keyName = when (sport) { "Хоккей" -> "hockey_api_key"; "Гандбол" -> "handball_api_key"; else -> "sportapi_key" }
                val keyValue = when (sport) { "Хоккей" -> hockeyKey; "Гандбол" -> handballKey; else -> sportApiKey }
                val keyTitle = when (sport) { "Хоккей" -> "ICE HOCKEY API"; "Гандбол" -> "HANDBALL API"; else -> "SPORTAPI · ФУТБОЛ + БАСКЕТБОЛ" }
                val keyUrl = when (sport) { "Хоккей" -> "https://icehockeyapi.com/"; "Гандбол" -> "https://handballapi.com/"; else -> "https://sportapi.ai/" }
                Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(13.dp)) {
                    Column(Modifier.fillMaxWidth().padding(10.dp)) {
                        Text("БЕСПЛАТНЫЙ КЛЮЧ $keyTitle", color = Accent, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        OutlinedTextField(value = keyValue,
                            onValueChange = { value -> when (sport) { "Хоккей" -> hockeyKey = value; "Гандбол" -> handballKey = value; else -> sportApiKey = value } },
                            modifier = Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Вставь API-ключ") },
                            label = { Text("API key") })
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { uriHandler.openUri(keyUrl) }) { Text("Получить бесплатный ключ") }
                            Spacer(Modifier.weight(1f))
                            Button(onClick = {
                                context.getSharedPreferences("goal_scanner_data", 0).edit().putString(keyName, keyValue.trim()).apply()
                                refresh()
                            }, colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Bg)) { Text("Сохранить") }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            Spacer(Modifier.height(10.dp))
            Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(13.dp)) {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    Text("ИСТОЧНИК: $source", color = Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text("Последнее обновление: $updated", color = Muted, fontSize = 11.sp)
                    if (warnings.isNotEmpty()) {
                        Spacer(Modifier.height(5.dp))
                        warnings.forEach { Text("• $it", color = Warning, fontSize = 10.sp) }
                    }
                    if (lastError.isNotBlank()) Text("Ошибка: $lastError", color = Warning, fontSize = 11.sp)
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    listOf("Предстоящие", "Результаты").forEach { value ->
                        FilterChip(selected = tab == value, onClick = { tab = value }, label = { Text(value, fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Accent, selectedLabelColor = Bg))
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("HIGH", color = Muted, fontSize = 11.sp)
                    Switch(checked = highOnly, onCheckedChange = { highOnly = it }, modifier = Modifier.height(30.dp),
                        colors = SwitchDefaults.colors(checkedThumbColor = Bg, checkedTrackColor = Accent))
                }
            }
            Text(if (tab == "Предстоящие") "Сегодня + 3 дня · ${display.size} матчей" else "Последние 2 дня · ${display.size} результатов", color = Muted, fontSize = 11.sp)
            Spacer(Modifier.height(6.dp))
            if (display.isEmpty() && !loading) {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Text(if (rows.isEmpty()) "Данных пока нет. Запусти сканирование." else "Матчей в этом разделе нет.", color = Muted)
                }
            } else {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(display, key = { it.id }) { match -> MatchCard(match, if (match.finished) null else SportsRepository.analyze(context, match)) }
                }
            }
            Text("Коэффициенты NB-Bet не подключены: приложение анализирует результаты и расписание из спортивных источников.", color = Warning, fontSize = 9.sp)
            Text("Охват зависит от провайдера. Прогноз — статистическая оценка, не гарантия результата.", color = Muted, fontSize = 9.sp)
        }
    }
}

private fun safeDate(value: String): LocalDate? = try { LocalDate.parse(value.take(10)) } catch (_: Exception) { null }

@Composable
private fun MatchCard(match: MatchRow, analysis: Analysis?) {
    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(match.league.ifBlank { match.sport }, color = Muted, fontSize = 10.sp, modifier = Modifier.weight(1f))
                Text(match.date.replace("T", " ").take(16), color = Muted, fontSize = 10.sp)
            }
            Spacer(Modifier.height(7.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(match.home, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), fontSize = 14.sp)
                Text(if (match.hasScore) "${match.homeScore} : ${match.awayScore}" else "— : —", color = Accent, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(match.away, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), fontSize = 14.sp, textAlign = androidx.compose.ui.text.style.TextAlign.End)
            }
            if (analysis != null) {
                Spacer(Modifier.height(8.dp))
                Divider(color = Bg)
                Spacer(Modifier.height(7.dp))
                Text("П1 ${analysis.homeProbability}%  ·  X ${analysis.drawProbability}%  ·  П2 ${analysis.awayProbability}%", color = Color.White, fontSize = 11.sp)
                Text("Ожидаемый тотал: ${"%.1f".format(java.util.Locale.US, analysis.expectedTotal)}", color = Accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text(analysis.totalLines.joinToString("  ·  ") { "ТБ ${it.first}: ${it.second}% / ТМ: ${100 - it.second}%" }, color = Color.White, fontSize = 10.sp)
                Text("Выборка: ${analysis.sample} последних матчей на команду · H2H за доступные 30 дней: ${analysis.h2hCount}", color = Muted, fontSize = 9.sp)
                Text("Hot Trend — точность сохранённых прогнозов: ${match.home}: ${analysis.hotHome}; ${match.away}: ${analysis.hotAway}", color = Muted, fontSize = 9.sp)
                if (analysis.sample < 5) Text("Недостаточно истории: нужно минимум 5 матчей на команду", color = Warning, fontSize = 10.sp)
                if (!analysis.reliable) Text("Расхождение модели и истории больше 20 п.п. — сигнал ненадёжен", color = Warning, fontSize = 10.sp)
                if (analysis.high) Text("HIGH: пройден порог модели и проверка надёжности", color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
