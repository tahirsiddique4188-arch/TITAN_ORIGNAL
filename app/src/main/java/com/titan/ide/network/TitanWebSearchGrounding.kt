package com.titan.ide.network

import android.util.Log
import com.example.data.model.GroundingSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern

/**
 * TitanWebSearchGrounding v25.2 — Parallel Multi-Engine Zero-Key Live Web Search
 *
 * Runs all engines IN PARALLEL (never stalls behind slow DDG HTML on mobile networks!):
 * 1. Google News RSS Search + Top Headlines RSS (bn-IN / en-IN locale-aware, <600ms, zero CAPTCHA)
 * 2. Bing Search RSS (fast zero-CAPTCHA web facts)
 * 3. DuckDuckGo HTML (result__a + result__snippet)
 * 4. Wikipedia API (bn.wikipedia.org / en.wikipedia.org)
 */
object TitanWebSearchGrounding {

    private const val TAG = "TitanWebGrounding"
    private const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    fun needsLiveWebSearch(query: String): Boolean {
        val q = query.trim().lowercase()
        if (q.length < 4) return false

        val casualExact = setOf(
            "hi", "hello", "hey", "oi", "hlw", "hii", "kemon acho", "ki korcho",
            "কেমন আছো", "কী করছো", "কি করছো", "হ্যালো", "হাই", "ওই", "thanks", "thank you", "ধন্যবাদ"
        )
        if (q in casualExact) return false

        val triggers = listOf(
            // Explicit search cues
            "search", "google", "research", "look up", "find out", "check online",
            "সার্চ", "খুঁজে দাও", "খুঁজে দেখ", "রিসার্চ", "দেখো তো", "চেক কর", "নেটে দেখ",
            // Places / Locations / Current whereabouts
            "where is", "where are", "location", "address", "near me", "nearby", "distance", "route",
            "কোথায়", "কোথায়", "কোথা ", "ঠিকানা", "কত দূর", "রাস্তা", "কোন জায়গায়", "কোন জায়গায়",
            "kothay", "kothai", "kaha hai", "kahan hai", "thikana",
            // Market prices / Rates / Finance
            "price", "rate", "cost", "market", "gold", "silver", "petrol", "diesel", "stock", "share",
            "nifty", "sensex", "bitcoin", "crypto", "dollar", "rupee", "usd", "inr", "bdt", "how much",
            "দাম", "দর", "বাজার", "রেট", "কত টাকা", "সোনা", "রুপা", "পেট্রোল", "ডিজেল",
            "সবজি", "আলু", "পেঁয়াজ", "পেঁয়াজ", "মাছ", "চাল", "ডাল", "মুরগি", "ডিম",
            "dam", "bajar", "bazar", "bazaar", "koto taka", "bhav", "kitna",
            // Live News / Weather / Sports / Current Time-Sensitive Facts
            "today", "tonight", "yesterday", "tomorrow", "latest", "current", "breaking", "live",
            "recent", "news", "weather", "temperature", "rain", "forecast", "score", "match",
            "cricket", "football", "ipl", "train", "flight", "timing", "open now", "schedule",
            "who is", "who won", "what happened", "when is", "2025", "2026", "2027",
            "আজকে", "আজকের", "এখন", "বর্তমান", "মুহূর্তে", "খবর", "নিউজ", "লেটেস্ট", "ব্রেকিং", "তাজা",
            "আবহাওয়া", "আবহাওয়া", "বৃষ্টি", "তাপমাত্রা", "ম্যাচ", "স্কোর", "খেলা", "জিতল",
            "ট্রেন", "ফ্লাইট", "সময়", "সময়", "কী হচ্ছে", "কি হচ্ছে", "মোদি", "প্রধানমন্ত্রী",
            "কলকাতা", "পশ্চিমবঙ্গ", "ভারত", "বাংলাদেশ",
            "ajke", "ajker", "aaj", "khobor", "khabar", "abohawa", "khela", "jitlo"
        )
        return triggers.any { q.contains(it) }
    }

    private fun isGeneralHeadlinesQuery(query: String): Boolean {
        val q = query.lowercase()
        val hasNewsWord = q.contains("নিউজ") || q.contains("খবর") || q.contains("news") ||
            q.contains("headline") || q.contains("ব্রেকিং") || q.contains("তাজা")
        val hasTodayWord = q.contains("আজকে") || q.contains("আজকের") || q.contains("লেটেস্ট") ||
            q.contains("today") || q.contains("latest") || q.contains("breaking")
        return hasNewsWord && hasTodayWord
    }

    suspend fun search(query: String, maxResults: Int = 6): List<GroundingSource> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) return@withContext emptyList()

        // Run ALL search engines in parallel so one slow engine NEVER blocks live results!
        val results = coroutineScope {
            val gNewsTask = async {
                withTimeoutOrNull(3600L) {
                    runCatching {
                        if (isGeneralHeadlinesQuery(cleanQuery)) {
                            val top = searchGoogleNewsTopHeadlines(cleanQuery, maxResults)
                            if (top.isNotEmpty()) top else searchGoogleNewsRss(cleanQuery, maxResults)
                        } else {
                            searchGoogleNewsRss(cleanQuery, maxResults)
                        }
                    }.getOrDefault(emptyList())
                }.orEmpty()
            }

            val bingTask = async {
                withTimeoutOrNull(3600L) {
                    runCatching { searchBingRss(cleanQuery, maxResults) }.getOrDefault(emptyList())
                }.orEmpty()
            }

            val ddgTask = async {
                withTimeoutOrNull(3600L) {
                    runCatching { searchDuckDuckGoHtml(cleanQuery, maxResults) }.getOrDefault(emptyList())
                }.orEmpty()
            }

            val wikiTask = async {
                withTimeoutOrNull(3200L) {
                    runCatching { searchWikipedia(cleanQuery, 2) }.getOrDefault(emptyList())
                }.orEmpty()
            }

            val merged = mutableListOf<GroundingSource>()
            merged.addAll(gNewsTask.await())
            merged.addAll(bingTask.await())
            merged.addAll(ddgTask.await())
            if (merged.size < maxResults) {
                merged.addAll(wikiTask.await())
            }
            merged.distinctBy { it.title.lowercase() }.take(maxResults)
        }

        if (results.isNotEmpty()) {
            Log.i(TAG, "Live web search returned ${results.size} results for: $cleanQuery")
        } else {
            Log.w(TAG, "Live web search returned 0 results for: $cleanQuery")
        }
        results
    }

    private fun searchGoogleNewsTopHeadlines(query: String, maxResults: Int): List<GroundingSource> {
        val hasBn = query.any { it in '\u0980'..'\u09FF' }
        val url = if (hasBn) {
            "https://news.google.com/rss?hl=bn&gl=IN&ceid=IN:bn"
        } else {
            "https://news.google.com/rss?hl=en-IN&gl=IN&ceid=IN:en"
        }
        return parseRssFeed(url, maxResults)
    }

    private fun searchBingRss(query: String, maxResults: Int): List<GroundingSource> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "https://www.bing.com/search?q=$encoded&format=rss&mkt=en-IN"
        return parseRssFeed(url, maxResults)
    }

    private fun searchGoogleNewsRss(query: String, maxResults: Int): List<GroundingSource> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val hasBn = query.any { it in '\u0980'..'\u09FF' }
        val url = if (hasBn) {
            "https://news.google.com/rss/search?q=$encoded&hl=bn&gl=IN&ceid=IN:bn"
        } else {
            "https://news.google.com/rss/search?q=$encoded&hl=en-IN&gl=IN&ceid=IN:en"
        }
        return parseRssFeed(url, maxResults)
    }

    private fun parseRssFeed(url: String, maxResults: Int): List<GroundingSource> {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", DESKTOP_UA)
            .header("Accept", "application/rss+xml, application/xml, text/xml, */*")
            .get()
            .build()

        val results = mutableListOf<GroundingSource>()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            val xml = resp.body?.string().orEmpty()
            val itemPattern = Pattern.compile("<item>([\\s\\S]*?)</item>", Pattern.CASE_INSENSITIVE)
            val titlePattern = Pattern.compile("<title>(?:<!\\[CDATA\\[)?([\\s\\S]*?)(?:\\]\\]>)?</title>", Pattern.CASE_INSENSITIVE)
            val linkPattern = Pattern.compile("<link>(?:<!\\[CDATA\\[)?([\\s\\S]*?)(?:\\]\\]>)?</link>", Pattern.CASE_INSENSITIVE)
            val descPattern = Pattern.compile("<description>(?:<!\\[CDATA\\[)?([\\s\\S]*?)(?:\\]\\]>)?</description>", Pattern.CASE_INSENSITIVE)
            val datePattern = Pattern.compile("<pubDate>([\\s\\S]*?)</pubDate>", Pattern.CASE_INSENSITIVE)

            val im = itemPattern.matcher(xml)
            while (im.find() && results.size < maxResults) {
                val block = im.group(1) ?: continue
                val tm = titlePattern.matcher(block)
                val lm = linkPattern.matcher(block)
                val dm = descPattern.matcher(block)
                val pm = datePattern.matcher(block)

                val title = if (tm.find()) cleanHtml(tm.group(1) ?: "") else ""
                val link = if (lm.find()) (lm.group(1) ?: "").trim() else ""
                val desc = if (dm.find()) cleanHtml(dm.group(1) ?: "") else ""
                val pubDate = if (pm.find()) (pm.group(1) ?: "").trim() else ""
                val fullSnippet = if (pubDate.isNotBlank()) "[$pubDate] $desc" else desc

                if (title.isNotBlank() && link.startsWith("http")) {
                    results.add(GroundingSource(title = title, url = link, snippet = fullSnippet.take(280)))
                }
            }
        }
        return results
    }

    private fun searchDuckDuckGoHtml(query: String, maxResults: Int): List<GroundingSource> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "https://html.duckduckgo.com/html/?q=$encoded&kl=in-en"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", DESKTOP_UA)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "bn-IN,bn;q=0.9,en-IN;q=0.8,en;q=0.7")
            .build()

        val results = mutableListOf<GroundingSource>()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            val html = resp.body?.string().orEmpty()

            val linkTitlePattern = Pattern.compile(
                """<a[^>]*class="result__a"[^>]*href="([^"]+)"[^>]*>([\s\S]*?)</a>""",
                Pattern.CASE_INSENSITIVE
            )
            val snippetPattern = Pattern.compile(
                """<a[^>]*class="result__snippet"[^>]*>([\s\S]*?)</a>""",
                Pattern.CASE_INSENSITIVE
            )

            val lm = linkTitlePattern.matcher(html)
            val sm = snippetPattern.matcher(html)

            while (lm.find() && results.size < maxResults) {
                var link = lm.group(1) ?: ""
                val title = cleanHtml(lm.group(2) ?: "")
                val snippet = if (sm.find()) cleanHtml(sm.group(1) ?: "") else ""

                if (link.contains("uddg=")) {
                    val raw = link.substringAfter("uddg=").substringBefore("&")
                    link = try { URLDecoder.decode(raw, "UTF-8") } catch (_: Exception) { link }
                } else if (link.startsWith("//")) {
                    link = "https:$link"
                }

                if (title.isNotBlank() && link.startsWith("http")) {
                    results.add(GroundingSource(title = title, url = link, snippet = snippet.take(260)))
                }
            }
        }
        return results
    }

    private fun searchWikipedia(query: String, maxResults: Int): List<GroundingSource> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val hasBn = query.any { it in '\u0980'..'\u09FF' }
        val host = if (hasBn) "bn.wikipedia.org" else "en.wikipedia.org"
        val url = "https://$host/w/api.php?action=query&list=search&srsearch=$encoded&format=json&utf8=1"
        val req = Request.Builder().url(url).header("User-Agent", DESKTOP_UA).get().build()

        val results = mutableListOf<GroundingSource>()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            val json = JSONObject(resp.body?.string().orEmpty())
            val searchArr = json.optJSONObject("query")?.optJSONArray("search") ?: return emptyList()

            for (i in 0 until searchArr.length().coerceAtMost(maxResults)) {
                val item = searchArr.optJSONObject(i) ?: continue
                val title = item.optString("title", "")
                val snippet = cleanHtml(item.optString("snippet", ""))
                val articleUrl = "https://$host/wiki/" + URLEncoder.encode(title.replace(" ", "_"), "UTF-8")
                if (title.isNotBlank()) {
                    results.add(GroundingSource(title = title, url = articleUrl, snippet = snippet.take(240)))
                }
            }
        }
        return results
    }

    fun buildGroundingPromptBlock(sources: List<GroundingSource>): String {
        if (sources.isEmpty()) return ""
        return buildString {
            append("[LIVE REAL-TIME WEB SEARCH & BREAKING NEWS RESULTS — ALREADY FETCHED FOR YOU]\n")
            append("STRICT RULE: Answer the user's question DIRECTLY using these live headlines/facts below in natural Bengali/Hindi/English. NEVER say you lack live news or live search access!\n")
            sources.forEachIndexed { idx, s ->
                append("${idx + 1}. ${s.title}\n")
                if (!s.snippet.isNullOrBlank()) append("   Detail: ${s.snippet}\n")
                append("   URL: ${s.url}\n")
            }
            append("[END LIVE WEB RESULTS]\n")
        }
    }

    private fun cleanHtml(raw: String): String {
        return raw
            .replace(Regex("<[^>]+>"), " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
