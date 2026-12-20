package com.goalscanner.nb

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.exp
import kotlin.math.sqrt

data class MatchRow(
    val id: String, val sport: String, val league: String, val date: String,
    val home: String, val away: String, val homeScore: Int?, val awayScore: Int?,
    val state: String, val source: String
) {
    val finished: Boolean get() = homeScore != null && awayScore != null && state.lowercase(Locale.ROOT) in listOf("post", "final", "ft", "aet", "aot", "pens", "awarded")
    val hasScore: Boolean get() = homeScore != null && awayScore != null
    val total: Int? get() = if (finished) homeScore!! + awayScore!! else null
}
data class Analysis(
    val expectedTotal: Double, val overLine: Double, val overProbability: Int,
    val homeProbability: Int, val drawProbability: Int, val awayProbability: Int,
    val sample: Int, val h2hCount: Int, val totalLines: List<Pair<Double, Int>>,
    val hotHome: String, val hotAway: String, val reliable: Boolean, val high: Boolean
)
data class ScanResult(val matches: List<MatchRow>, val updatedAt: String, val warnings: List<String>, val sourceLabel: String)

object SportsRepository {
    private const val PREFS = "goal_scanner_data"
    private val excluded = listOf("women", "woman", "women's", "female", "ladies", "girls", "frauen", "kvind", "kvinn", "kvinna", "damen", "mujer", "femmes", "femen", "wnba", "youth", "junior", "academy", "reserve", " u17", " u18", " u19", " u20", " u21", " u23", "u-17", "u-18", "u-19", "u-20", "u-21", "u-23", "under-17", "under-18", "under-19", "under-20", "under-21", "reserve team", "second team", "third team", "b team", "team b")

    fun scan(context: Context, sport: String): ScanResult {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        val start = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -30) }
        val end = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 3) }
        val fmt = SimpleDateFormat("yyyyMMdd", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val dates = "${fmt.format(start.time)}-${fmt.format(end.time)}"
        val urls = when (sport) {
            "Футбол" -> listOf("https://site.api.espn.com/apis/site/v2/sports/soccer/all/scoreboard?dates=$dates&limit=500")
            "Хоккей" -> listOf("https://site.api.espn.com/apis/site/v2/sports/hockey/nhl/scoreboard?dates=$dates&limit=500")
            "Баскетбол" -> listOf("https://site.api.espn.com/apis/site/v2/sports/basketball/nba/scoreboard?dates=$dates&limit=500")
            else -> emptyList()
        }
        val warnings = mutableListOf<String>()
        val fresh = mutableListOf<MatchRow>()
        if (sport == "Гандбол") {
            val apiKey = prefs.getString("handball_api_key", "").orEmpty()
            if (apiKey.isBlank()) {
                warnings += "Для гандбола нужен бесплатный ключ Handball API. Добавь его в поле ниже; Premium не требуется."
            } else {
                try {
                    val from = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(start.time)
                    val to = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(now.time)
                    for (page in 1..5) {
                        val results = getJson("https://api.handballapi.com/v1/results/range?from=$from&to=$to&per_page=200&page=$page", apiKey)
                        val data = results.optJSONArray("data") ?: break
                        parseHandball(results, fresh, true)
                        if (data.length() < 200) break
                    }
                    val fixtures = getJson("https://api.handballapi.com/v1/fixtures?days=3&per_page=200", apiKey)
                    parseHandball(fixtures, fresh, false)
                } catch (e: Exception) {
                    warnings += "Handball API: ${e.message ?: e.javaClass.simpleName}"
                }
            }
        } else if (sport == "Хоккей") {
            val apiKey = prefs.getString("hockey_api_key", "").orEmpty()
            if (apiKey.isBlank()) {
                warnings += "Для охвата взрослых хоккейных лиг (КХЛ, ВХЛ, МХЛ, NHL и др.) нужен бесплатный ключ Ice Hockey API. Без ключа доступна только базовая лента ESPN NHL."
                urls.forEach { endpoint ->
                    try {
                        val json = getJson(endpoint)
                        val events = json.optJSONArray("events") ?: return@forEach
                        for (i in 0 until events.length()) {
                            val event = events.optJSONObject(i) ?: continue
                            val comp = event.optJSONArray("competitions")?.optJSONObject(0) ?: continue
                            val competitors = comp.optJSONArray("competitors") ?: continue
                            var home = ""; var away = ""; var hs: Int? = null; var ascore: Int? = null
                            for (j in 0 until competitors.length()) {
                                val item = competitors.optJSONObject(j) ?: continue
                                val name = item.optJSONObject("team")?.optString("displayName").orEmpty()
                                val score = item.optString("score").toIntOrNull()
                                if (item.optString("homeAway") == "home") { home = name; hs = score } else { away = name; ascore = score }
                            }
                            val state = comp.optJSONObject("status")?.optJSONObject("type")?.optString("state").orEmpty()
                            if (home.isNotBlank() && away.isNotBlank()) fresh += MatchRow(event.optString("id"), sport, "NHL", event.optString("date"), home, away, hs, ascore, state, "ESPN")
                        }
                    } catch (e: Exception) { warnings += "ESPN NHL: ${e.message ?: e.javaClass.simpleName}" }
                }
            } else {
                try {
                    var leagueIds = prefs.getString("hockey_men_senior_leagues", null)
                    if (leagueIds.isNullOrBlank()) {
                        val ids = org.json.JSONArray()
                        for (page in 1..7) {
                            val leagues = getJson("https://api.icehockeyapi.com/v1/leagues?gender=men&age=senior&per_page=200&page=$page", apiKey).optJSONArray("data") ?: break
                            for (i in 0 until leagues.length()) ids.put(leagues.optJSONObject(i)?.optString("id"))
                            if (leagues.length() < 200) break
                        }
                        leagueIds = ids.toString()
                        prefs.edit().putString("hockey_men_senior_leagues", leagueIds).apply()
                    }
                    val allowed = org.json.JSONArray(leagueIds)
                    val allowedIds = (0 until allowed.length()).map { allowed.optString(it) }.toSet()
                    val from = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(start.time)
                    val to = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(end.time)
                    for (page in 1..5) {
                        val games = getJson("https://api.icehockeyapi.com/v1/games?from=$from&to=$to&per_page=200&page=$page", apiKey, "X-API-Key")
                        val data = games.optJSONArray("data") ?: break
                        parseIceHockey(data, fresh, allowedIds)
                        if (data.length() < 200) break
                    }
                } catch (e: Exception) {
                    warnings += "Ice Hockey API: ${e.message ?: e.javaClass.simpleName}"
                }
            }
        } else if (sport == "Футбол" && prefs.getString("sportapi_key", "").orEmpty().isNotBlank()) {
            val apiKey = prefs.getString("sportapi_key", "").orEmpty()
            try {
                val day = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { add(Calendar.DAY_OF_YEAR, -30) }
                val endDay = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { add(Calendar.DAY_OF_YEAR, 3) }
                val dayFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
                while (!day.after(endDay)) {
                    val date = dayFormat.format(day.time)
                    parseFootball(getJson("https://sportapi.ai/api/fixtures/date/$date", apiKey, "X-Api-Key"), fresh)
                    day.add(Calendar.DAY_OF_YEAR, 1)
                }
            } catch (e: Exception) {
                warnings += "SportAPI Football: ${e.message ?: e.javaClass.simpleName}"
            }
        } else if (sport == "Баскетбол" && prefs.getString("sportapi_key", "").orEmpty().isNotBlank()) {
            val apiKey = prefs.getString("sportapi_key", "").orEmpty()
            try {
                val day = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { add(Calendar.DAY_OF_YEAR, -30) }
                val endDay = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { add(Calendar.DAY_OF_YEAR, 3) }
                val dayFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
                while (!day.after(endDay)) {
                    val date = dayFormat.format(day.time)
                    val json = getJson("https://sportapi.ai/api/basketball/games/date/$date", apiKey, "X-Api-Key")
                    parseBasketball(json, fresh)
                    day.add(Calendar.DAY_OF_YEAR, 1)
                }
            } catch (e: Exception) {
                warnings += "SportAPI Basketball: ${e.message ?: e.javaClass.simpleName}"
            }
        } else {
            urls.forEach { endpoint ->
                try {
                    val json = getJson(endpoint)
                    val events = json.optJSONArray("events") ?: return@forEach
                    for (i in 0 until events.length()) {
                        val event = events.optJSONObject(i) ?: continue
                        val comp = event.optJSONArray("competitions")?.optJSONObject(0) ?: continue
                        val competitors = comp.optJSONArray("competitors") ?: continue
                        var home = ""; var away = ""; var hs: Int? = null; var ascore: Int? = null
                        for (j in 0 until competitors.length()) {
                            val c = competitors.optJSONObject(j) ?: continue
                            val team = c.optJSONObject("team")
                            val name = team?.optString("displayName").orEmpty()
                            val score = c.optString("score").toIntOrNull()
                            if (c.optString("homeAway") == "home") { home = name; hs = score }
                            else { away = name; ascore = score }
                        }
                        val league = event.optJSONObject("league")?.optString("name")
                            ?: json.optJSONArray("leagues")?.optJSONObject(0)?.optString("name")
                            ?: event.optJSONObject("season")?.optString("name").orEmpty()
                        val state = comp.optJSONObject("status")?.optJSONObject("type")?.optString("state").orEmpty()
                        if (home.isBlank() || away.isBlank()) continue
                        val combined = "$home $away $league".lowercase(Locale.ROOT)
                        if (excluded.any { combined.contains(it) }) continue
                        fresh += MatchRow(event.optString("id"), sport, league, event.optString("date"), home, away, hs, ascore, state, "ESPN")
                    }
                } catch (e: Exception) {
                    warnings += "ESPN: ${e.message ?: e.javaClass.simpleName}"
                }
            }
        }
        val deduped = fresh.distinctBy { it.id }.sortedBy { it.date }
        val key = "cache_$sport"
        if (deduped.isNotEmpty()) {
            prefs.edit().putString(key, encode(deduped)).putLong("updated_$sport", System.currentTimeMillis()).apply()
            settleForecasts(context, deduped)
        } else {
            warnings += "Свежие данные не получены. Показан кэш, если он есть; старые матчи не считаются актуальными."
        }
        val rows = if (deduped.isNotEmpty()) deduped else decode(prefs.getString(key, null))
        val time = prefs.getLong("updated_$sport", 0L)
        val updated = if (time > 0) SimpleDateFormat("dd.MM.yyyy HH:mm", Locale("ru")).format(time) else "нет сохранённых данных"
        if (deduped.isEmpty() && rows.isNotEmpty()) warnings += "КЭШ: данные обновлялись $updated. Расписание может быть устаревшим."
        if (rows.isEmpty()) warnings += "Источник не вернул матчи за выбранный период."
        val label = when (sport) {
            "Футбол" -> if (prefs.getString("sportapi_key", "").orEmpty().isNotBlank()) "SportAPI · 147 лиг и кубков, фильтр взрослых команд" else "ESPN Soccer · глобальная лента (ключ SportAPI расширяет охват)"
            "Хоккей" -> if (prefs.getString("hockey_api_key", "").orEmpty().isNotBlank()) "Ice Hockey API · взрослые мужские лиги" else "ESPN NHL · только НХЛ (ключ расширяет охват)"
            "Баскетбол" -> if (prefs.getString("sportapi_key", "").orEmpty().isNotBlank()) "SportAPI · доступные лиги по бесплатному ключу" else "ESPN NBA · только НБА (ключ SportAPI расширяет охват)"
            else -> "Handball API · нужен бесплатный ключ"
        }
        return ScanResult(rows, updated, warnings, label)
    }

    fun analyze(context: Context, match: MatchRow): Analysis {
        val all = decode(context.getSharedPreferences(PREFS, 0).getString("cache_${match.sport}", null))
        val past = all.filter { it.finished && it.date < match.date }
        fun teamRecent(team: String) = past.filter { it.home == team || it.away == team }.sortedByDescending { it.date }.take(6)
        val h = teamRecent(match.home); val a = teamRecent(match.away)
        fun avgTotal(rows: List<MatchRow>) = if (rows.isEmpty()) 0.0 else rows.mapNotNull { it.total }.average()
        fun scored(rows: List<MatchRow>, team: String) = rows.mapNotNull { row ->
            if (row.home == team) row.homeScore?.toDouble() else row.awayScore?.toDouble()
        }.averageOrZero()
        fun conceded(rows: List<MatchRow>, team: String) = rows.mapNotNull { row ->
            if (row.home == team) row.awayScore?.toDouble() else row.homeScore?.toDouble()
        }.averageOrZero()
        val leagueRows = past.filter { it.league == match.league }
        val leagueAvg = if (leagueRows.isNotEmpty()) avgTotal(leagueRows) else (avgTotal(h) + avgTotal(a)) / 2.0
        val muForm = 0.40 * avgTotal(h) + 0.40 * avgTotal(a) + 0.20 * leagueAvg
        val muMatchup = 0.25 * (scored(h, match.home) + conceded(a, match.away)) +
            0.25 * (scored(a, match.away) + conceded(h, match.home)) + 0.50 * muForm
        val expected = if (h.isEmpty() || a.isEmpty()) 0.0 else muMatchup
        val line = when (match.sport) {
            "Футбол" -> 2.5
            "Хоккей" -> 5.5
            "Баскетбол" -> 220.5
            else -> 55.5
        }
        val sigma = when (match.sport) { "Футбол" -> 0.85; "Хоккей" -> 1.35; "Баскетбол" -> 11.0; else -> 4.2 }
        fun pTotal(totalLine: Double): Double = if (expected == 0.0) 0.0 else 100.0 / (1.0 + exp(-(expected - totalLine) / sigma))
        val history = (h + a).distinctBy { it.id }
        fun pHistory(totalLine: Double): Double = if (history.isEmpty()) pTotal(totalLine) else
            100.0 * history.count { (it.total ?: 0) > totalLine } / history.size
        fun combinedProbability(totalLine: Double): Int = (0.65 * pTotal(totalLine) + 0.35 * pHistory(totalLine)).toInt().coerceIn(0, 99)
        val over = combinedProbability(line)
        val reliability = expected == 0.0 || kotlin.math.abs(pTotal(line) - pHistory(line)) <= 20.0
        val threshold = if (match.sport == "Футбол" || match.sport == "Хоккей") 65 else 62
        val lines = when (match.sport) {
            "Футбол" -> listOf(1.5, 2.5, 3.5, 4.5, 5.5)
            "Хоккей" -> listOf(3.5, 4.5, 5.5, 6.5, 7.5)
            "Баскетбол" -> listOf(200.5, 210.5, 220.5, 230.5, 240.5)
            else -> listOf(45.5, 50.5, 55.5, 60.5, 65.5)
        }.map { totalLine -> totalLine to combinedProbability(totalLine) }
        val h2hCount = past.count { (it.home == match.home && it.away == match.away) || (it.home == match.away && it.away == match.home) }
        val homeDiff = h.mapNotNull { row -> row.total?.let { if (row.home == match.home) (row.homeScore!! - row.awayScore!!) else (row.awayScore!! - row.homeScore!!) } }.take(5).averageIntOrZero()
        val awayDiff = a.mapNotNull { row -> row.total?.let { if (row.home == match.away) (row.homeScore!! - row.awayScore!!) else (row.awayScore!! - row.homeScore!!) } }.take(5).averageIntOrZero()
        val edge = homeDiff - awayDiff
        val homeP = (50 + edge * 2.2).toInt().coerceIn(5, 90)
        val awayP = 100 - homeP
        val drawP = if (match.sport == "Футбол") 25 else 0
        val adjustedHome = if (drawP > 0) (homeP * 0.75).toInt() else homeP
        val adjustedAway = if (drawP > 0) (awayP * 0.75).toInt() else awayP
        if (match.state.lowercase(Locale.ROOT) in listOf("pre", "scheduled", "ns") && expected > 0) recordForecast(context, match, if (adjustedHome >= adjustedAway) match.home else match.away)
        val hTrend = trend(context, match.home)
        val aTrend = trend(context, match.away)
        return Analysis(expected, line, over, adjustedHome, drawP, adjustedAway, minOf(h.size, a.size), h2hCount, lines, hTrend, aTrend, reliability, over >= threshold && minOf(h.size, a.size) >= 5 && reliability)
    }

    private fun List<Int>.averageIntOrZero(): Double = if (isEmpty()) 0.0 else average()
    private fun List<Double>.averageOrZero(): Double = if (isEmpty()) 0.0 else average()

    private fun trend(context: Context, team: String): String {
        val arr = forecasts(context).let { all ->
            (0 until all.length()).mapNotNull { all.optJSONObject(it) }
                .filter { it.optString("team") == team && it.optBoolean("settled") }
                .sortedBy { it.optString("date") }
        }
        if (arr.size < 6) return "накоплено ${arr.size}/6"
        val last = arr.takeLast(6)
        return "${last.count { it.optBoolean("correct") }}/6 верно"
    }

    private fun forecasts(context: Context): org.json.JSONArray {
        val raw = context.getSharedPreferences(PREFS, 0).getString("forecasts", "[]")
        return try { org.json.JSONArray(raw ?: "[]") } catch (_: Exception) { org.json.JSONArray() }
    }

    private fun recordForecast(context: Context, match: MatchRow, predictedWinner: String) {
        val prefs = context.getSharedPreferences(PREFS, 0)
        val arr = forecasts(context)
        for (i in 0 until arr.length()) if (arr.optJSONObject(i)?.optString("id") == match.id) return
        listOf(match.home, match.away).forEach { team ->
            arr.put(JSONObject().put("id", match.id).put("date", match.date).put("team", team)
                .put("predictedWinner", predictedWinner).put("settled", false))
        }
        prefs.edit().putString("forecasts", arr.toString()).apply()
    }

    private fun settleForecasts(context: Context, rows: List<MatchRow>) {
        val prefs = context.getSharedPreferences(PREFS, 0)
        val arr = forecasts(context)
        var changed = false
        rows.filter { it.finished }.forEach { match ->
            val actualWinner = when {
                match.homeScore!! > match.awayScore!! -> match.home
                match.awayScore!! > match.homeScore!! -> match.away
                else -> "Ничья"
            }
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                if (item.optString("id") == match.id && !item.optBoolean("settled")) {
                    item.put("settled", true).put("correct", item.optString("predictedWinner") == actualWinner)
                    changed = true
                }
            }
        }
        if (changed) prefs.edit().putString("forecasts", arr.toString()).apply()
    }

    private fun encode(rows: List<MatchRow>): String = org.json.JSONArray().also { arr ->
        rows.forEach { m -> arr.put(JSONObject().put("id",m.id).put("sport",m.sport).put("league",m.league).put("date",m.date).put("home",m.home).put("away",m.away).put("hs",m.homeScore ?: JSONObject.NULL).put("as",m.awayScore ?: JSONObject.NULL).put("state",m.state).put("source",m.source)) }
    }.toString()

    private fun decode(raw: String?): List<MatchRow> = try {
        val arr = org.json.JSONArray(raw ?: "[]")
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            MatchRow(o.optString("id"),o.optString("sport"),o.optString("league"),o.optString("date"),o.optString("home"),o.optString("away"),if(o.isNull("hs")) null else o.optInt("hs"),if(o.isNull("as")) null else o.optInt("as"),o.optString("state"),o.optString("source"))
        }
    } catch (_: Exception) { emptyList() }

    private fun parseFootball(json: JSONObject, target: MutableList<MatchRow>) {
        val data = json.optJSONArray("data") ?: return
        for (i in 0 until data.length()) {
            val game = data.optJSONObject(i) ?: continue
            val home = game.optString("home_team")
            val away = game.optString("away_team")
            val league = game.optString("league_name")
            val combined = "$home $away $league".lowercase(Locale.ROOT)
            if (home.isBlank() || away.isBlank() || excluded.any { combined.contains(it) }) continue
            val status = game.optString("status")
            val done = status in listOf("FT", "AET", "PENS", "FINAL")
            val hs = if (game.isNull("home_score")) null else game.optInt("home_score")
            val ascore = if (game.isNull("away_score")) null else game.optInt("away_score")
            target += MatchRow(game.optString("id"), "Футбол", league, game.optString("datetime"),
                home, away, hs, ascore, status, "SportAPI")
        }
    }

    private fun parseBasketball(json: JSONObject, target: MutableList<MatchRow>) {
        val data = json.optJSONArray("data") ?: return
        for (i in 0 until data.length()) {
            val game = data.optJSONObject(i) ?: continue
            val league = game.optJSONObject("league")
            val home = game.optJSONObject("home")
            val away = game.optJSONObject("away")
            val homeName = home?.optString("name").orEmpty()
            val awayName = away?.optString("name").orEmpty()
            val leagueName = league?.optString("name").orEmpty()
            val combined = "$homeName $awayName $leagueName".lowercase(Locale.ROOT)
            if (excluded.any { combined.contains(it) }) continue
            val status = game.optString("status")
            val done = status in listOf("FT", "AOT", "AP", "FINAL")
            val hs = if (home == null || home.isNull("score")) null else home.optInt("score")
            val ascore = if (away == null || away.isNull("score")) null else away.optInt("score")
            target += MatchRow(game.optString("id"), "Баскетбол", leagueName, game.optString("start"),
                homeName, awayName, hs, ascore, status, "SportAPI")
        }
    }

    private fun parseIceHockey(data: org.json.JSONArray, target: MutableList<MatchRow>, allowedIds: Set<String>) {
        for (i in 0 until data.length()) {
            val game = data.optJSONObject(i) ?: continue
            val league = game.optJSONObject("league") ?: continue
            if (league.optString("id") !in allowedIds) continue
            val home = game.optJSONObject("home_team")?.optString("name").orEmpty()
            val away = game.optJSONObject("away_team")?.optString("name").orEmpty()
            val status = game.optString("status")
            val done = status == "final" || status == "awarded"
            val hs = if (game.isNull("home_goals")) null else game.optInt("home_goals")
            val ascore = if (game.isNull("away_goals")) null else game.optInt("away_goals")
            if (home.isBlank() || away.isBlank()) continue
            target += MatchRow(game.optString("id"), "Хоккей", league.optString("name"),
                game.optString("start_time").ifBlank { game.optString("date") }, home, away,
                hs, ascore, status, "Ice Hockey API")
        }
    }

    private fun parseHandball(json: JSONObject, target: MutableList<MatchRow>, finished: Boolean) {
        val data = json.optJSONArray("data") ?: return
        for (i in 0 until data.length()) {
            val item = data.optJSONObject(i) ?: continue
            val home = item.optJSONObject("home") ?: continue
            val away = item.optJSONObject("away") ?: continue
            val comp = item.optJSONObject("competition")
            val homeName = home.optString("name")
            val awayName = away.optString("name")
            val league = comp?.optString("name").orEmpty()
            val combined = "$homeName $awayName $league".lowercase(Locale.ROOT)
            if (excluded.any { combined.contains(it) }) continue
            val homeGoals = if (home.isNull("goals")) null else home.optInt("goals")
            val awayGoals = if (away.isNull("goals")) null else away.optInt("goals")
            val isDone = finished && homeGoals != null && awayGoals != null
            target += MatchRow(item.optString("id"), "Гандбол", league, item.optString("date_utc"), homeName, awayName,
                if (isDone) homeGoals else null, if (isDone) awayGoals else null,
                if (isDone) "post" else "pre", "Handball API")
        }
    }

    private fun getJson(address: String, apiKey: String? = null, apiKeyHeader: String = "Authorization"): JSONObject {
        val conn = URL(address).openConnection() as HttpURLConnection
        conn.connectTimeout = 15000; conn.readTimeout = 20000
        conn.setRequestProperty("User-Agent", "Mozilla/5.0 GOAL-SCANNER-NB/1.1")
        if (!apiKey.isNullOrBlank()) conn.setRequestProperty(apiKeyHeader, if (apiKeyHeader == "Authorization") "Bearer $apiKey" else apiKey)
        try {
            val code = conn.responseCode
            if (code !in 200..299) error("HTTP $code")
            return JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
        } finally { conn.disconnect() }
    }
}
