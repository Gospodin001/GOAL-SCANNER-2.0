package com.goalscanner.nb

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup

object NbBetProbe {
    suspend fun check(): String = withContext(Dispatchers.IO) {
        try {
            val response = Jsoup.connect("https://nb-bet.com/en")
                .userAgent("Mozilla/5.0 (Android; GOAL-SCANNER-NB/1.0)")
                .timeout(15000).followRedirects(true).execute()
            val doc = response.parse()
            val title = doc.title().ifBlank { "страница без заголовка" }
            if (response.statusCode() in 200..299)
                "Сайт отвечает: HTTP ${response.statusCode()}. Заголовок: $title. Это проверка доступности, не подтверждение API или выгрузки матчей."
            else "NB-Bet вернул HTTP ${response.statusCode()}. Автоматический сбор пока не подтверждён."
        } catch (e: Exception) {
            "Не удалось получить NB-Bet: ${e.javaClass.simpleName}. ${e.message ?: "Нет подробностей"}"
        }
    }
}
