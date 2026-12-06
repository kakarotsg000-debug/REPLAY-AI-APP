package com.example.brain

import com.example.data.WebSearchResult
import com.example.security.CredentialSlot
import com.example.security.SecureCredentialStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class WebIntelligenceEngine(
    private val credentialStore: SecureCredentialStore
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun searchWeb(query: String): List<WebSearchResult> = withContext(Dispatchers.IO) {
        val cleaned = query.trim()
        if (cleaned.isBlank()) return@withContext emptyList()

        // 1. Try user-configured External Search API if present
        val customKey = credentialStore.readSecret(CredentialSlot.EXTERNAL_SEARCH_KEY)
        val settings = credentialStore.getProviderSettings()
        if (!customKey.isNullOrBlank()) {
            val customResults = queryCustomSearchApi(cleaned, settings.searchEndpointUrl, customKey)
            if (customResults.isNotEmpty()) return@withContext customResults
        }

        // 2. Real-time open web knowledge via DuckDuckGo Instant Answer + Wikipedia API
        val results = mutableListOf<WebSearchResult>()
        results += queryDuckDuckGoInstant(cleaned)
        results += queryWikipedia(cleaned)
        results.distinctBy { it.url }.take(5)
    }

    private fun queryCustomSearchApi(
        query: String,
        endpointUrl: String,
        apiKey: String
    ): List<WebSearchResult> {
        return try {
            val payload = JSONObject().apply {
                put("api_key", apiKey)
                put("query", query)
                put("max_results", 4)
            }
            val request = Request.Builder()
                .url(endpointUrl)
                .header("Authorization", "Bearer $apiKey")
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val body = resp.body?.string().orEmpty()
                val json = JSONObject(body)
                val arr = json.optJSONArray("results") ?: JSONArray()
                (0 until arr.length()).mapNotNull { i ->
                    val item = arr.optJSONObject(i) ?: return@mapNotNull null
                    val url = item.optString("url")
                    val title = item.optString("title")
                    val content = item.optString("content", item.optString("snippet"))
                    if (url.isBlank() || title.isBlank()) null
                    else WebSearchResult(title = title, snippet = content, url = url, source = "Custom Search")
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun queryDuckDuckGoInstant(query: String): List<WebSearchResult> {
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val url = "https://api.duckduckgo.com/?q=$encoded&format=json&no_html=1&skip_disambig=1"
            val request = Request.Builder().url(url).header("User-Agent", "ReplayAI-Android/1.0").build()
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val json = JSONObject(resp.body?.string().orEmpty())
                val list = mutableListOf<WebSearchResult>()
                val abstractText = json.optString("AbstractText")
                val abstractUrl = json.optString("AbstractURL")
                val heading = json.optString("Heading").ifBlank { query }
                if (abstractText.isNotBlank() && abstractUrl.isNotBlank()) {
                    list += WebSearchResult(
                        title = heading,
                        snippet = abstractText,
                        url = abstractUrl,
                        source = json.optString("AbstractSource").ifBlank { "DuckDuckGo" }
                    )
                }
                val related = json.optJSONArray("RelatedTopics") ?: JSONArray()
                for (i in 0 until minOf(related.length(), 3)) {
                    val obj = related.optJSONObject(i) ?: continue
                    val text = obj.optString("Text")
                    val firstUrl = obj.optString("FirstURL")
                    if (text.isNotBlank() && firstUrl.isNotBlank()) {
                        list += WebSearchResult(
                            title = text.substringBefore(" - ").take(80),
                            snippet = text,
                            url = firstUrl,
                            source = "DuckDuckGo"
                        )
                    }
                }
                list
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun queryWikipedia(query: String): List<WebSearchResult> {
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val searchUrl = "https://en.wikipedia.org/w/api.php?action=query&list=search&srsearch=$encoded&format=json&srlimit=3"
            val request = Request.Builder()
                .url(searchUrl)
                .header("User-Agent", "ReplayAI-Android/1.0")
                .build()
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val json = JSONObject(resp.body?.string().orEmpty())
                val arr = json.optJSONObject("query")?.optJSONArray("search") ?: JSONArray()
                (0 until arr.length()).mapNotNull { i ->
                    val item = arr.optJSONObject(i) ?: return@mapNotNull null
                    val title = item.optString("title")
                    val snippetHtml = item.optString("snippet")
                    val snippet = snippetHtml.replace(Regex("<[^>]*>"), "").trim()
                    if (title.isBlank()) null
                    else {
                        val slug = URLEncoder.encode(title.replace(" ", "_"), "UTF-8")
                        WebSearchResult(
                            title = title,
                            snippet = snippet,
                            url = "https://en.wikipedia.org/wiki/$slug",
                            source = "Wikipedia"
                        )
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun fetchWeather(cityQuery: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val targetCity = cityQuery.trim().ifBlank { "New Delhi" }
            val encoded = URLEncoder.encode(targetCity, "UTF-8")
            val geoReq = Request.Builder()
                .url("https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=1&language=en&format=json")
                .build()
            val geoJson = client.newCall(geoReq).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Geocoding failed (${resp.code})"))
                JSONObject(resp.body?.string().orEmpty())
            }
            val first = geoJson.optJSONArray("results")?.optJSONObject(0)
                ?: return@withContext Result.failure(IllegalStateException("Location '$targetCity' not found."))
            val lat = first.getDouble("latitude")
            val lon = first.getDouble("longitude")
            val resolvedName = listOfNotNull(
                first.optString("name").takeIf { it.isNotBlank() },
                first.optString("country").takeIf { it.isNotBlank() }
            ).joinToString(", ")

            val wxReq = Request.Builder()
                .url("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,apparent_temperature,relative_humidity_2m,wind_speed_10m,weather_code&timezone=auto")
                .build()
            val wxJson = client.newCall(wxReq).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Weather fetch failed (${resp.code})"))
                JSONObject(resp.body?.string().orEmpty())
            }
            val current = wxJson.getJSONObject("current")
            val temp = current.optDouble("temperature_2m")
            val feels = current.optDouble("apparent_temperature")
            val humidity = current.optInt("relative_humidity_2m")
            val wind = current.optDouble("wind_speed_10m")
            val code = current.optInt("weather_code")
            val condition = describeWeatherCode(code)

            Result.success(
                "Weather in $resolvedName: $condition, ${temp}°C (feels like ${feels}°C), Humidity $humidity%, Wind ${wind} km/h. Source: Open-Meteo (https://open-meteo.com)"
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun testConnectivity(): Result<String> = withContext(Dispatchers.IO) {
        try {
            val customKey = credentialStore.readSecret(CredentialSlot.EXTERNAL_SEARCH_KEY)
            if (!customKey.isNullOrBlank()) {
                val results = queryCustomSearchApi("artificial intelligence", credentialStore.getProviderSettings().searchEndpointUrl, customKey)
                if (results.isNotEmpty()) return@withContext Result.success("Custom Search API connected (${results.size} results).")
                return@withContext Result.failure(IllegalStateException("Custom Search API returned no results or rejected key."))
            }
            val wiki = queryWikipedia("Artificial intelligence")
            if (wiki.isNotEmpty()) {
                Result.success("Built-in Web Intelligence online (Wikipedia + DuckDuckGo + Open-Meteo).")
            } else {
                Result.failure(IllegalStateException("Web search endpoints unreachable."))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun describeWeatherCode(code: Int): String = when (code) {
        0 -> "Clear sky"
        1, 2, 3 -> "Partly cloudy"
        45, 48 -> "Foggy"
        51, 53, 55 -> "Drizzle"
        61, 63, 65 -> "Rain"
        71, 73, 75 -> "Snow"
        80, 81, 82 -> "Rain showers"
        95, 96, 99 -> "Thunderstorm"
        else -> "Variable conditions"
    }
}
