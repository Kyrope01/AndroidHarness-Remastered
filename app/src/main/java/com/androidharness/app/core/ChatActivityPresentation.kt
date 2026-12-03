package com.androidharness.app.core

import com.androidharness.app.tools.PageImageText
import com.androidharness.app.tools.WebSearchText
import com.androidharness.app.tools.ReadableWebPage
import com.androidharness.app.tools.canonicalResultUrl
import java.net.URI
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Derived only from this turn's parent assistant calls and their matching results. */
internal object ChatActivityPresentation {
    data class Source(val title: String, val url: String, val host: String, val read: Boolean)
    data class Step(val name: String, val finished: Boolean, val failed: Boolean)
    data class ResearchProgress(
        val sourcesUsed: Int,
        val sourcesMax: Int,
        val pagesRead: Int,
        val readsRequired: Int,
    )

    fun calls(messages: List<ChatMessage>): List<ToolCallData> = messages
        .filter { it.role == Role.ASSISTANT && it.toolCallId == null }
        .flatMap { it.toolCalls }.distinctBy { it.id }

    fun steps(messages: List<ChatMessage>): List<Step> {
        val results = messages.filter { it.role == Role.TOOL }.associateBy { it.toolCallId }
        return calls(messages).filter { it.name != "offer_code_handoff" }.map {
            Step(it.name, results[it.id] != null, results[it.id]?.isError == true)
        }
    }

    /** True only when a remember call in this turn received a successful result. */
    fun savedMemory(messages: List<ChatMessage>): Boolean {
        val rememberIds = calls(messages).filter { it.name == "remember" }.map { it.id }.toSet()
        if (rememberIds.isEmpty()) return false
        return messages.any { it.role == Role.TOOL && it.toolCallId in rememberIds && !it.isError }
    }

    fun memoryAction(messages: List<ChatMessage>): String {
        val ids = calls(messages).filter { it.name == "remember" }.map { it.id }.toSet()
        val actions = messages.filter { it.role == Role.TOOL && !it.isError && it.toolCallId in ids }
            .map { Regex("\\[memory_action:(saved|updated|unchanged)]").find(it.text)?.groupValues?.get(1) ?: "saved" }
        return when { "updated" in actions -> "updated"; "saved" in actions -> "saved"; else -> "unchanged" }
    }

    fun savedMemoryIds(messages: List<ChatMessage>): Set<String> {
        val ids = calls(messages).filter { it.name == "remember" }.map { it.id }.toSet()
        return messages.filter { it.role == Role.TOOL && !it.isError && it.toolCallId in ids }
            .mapNotNull { Regex("\\[memory_id:([a-zA-Z0-9-]+)]").find(it.text)?.groupValues?.get(1) }.toSet()
    }

    fun activeCall(messages: List<ChatMessage>, running: List<ToolCallData>): ToolCallData? {
        val finished = messages.filter { it.role == Role.TOOL }.mapNotNull { it.toolCallId }.toSet()
        return running.lastOrNull { it.id !in finished } ?: calls(messages).lastOrNull { it.id !in finished }
    }

    sealed interface Entry {
        val key: String
        data class Thought(override val key: String, val text: String, val milliseconds: Long) : Entry
        data class Commentary(override val key: String, val text: String) : Entry

        /** A tool call and its result, however the thinking body chooses to draw it. */
        sealed interface ToolLike : Entry {
            val call: ToolCallData
            val result: ChatMessage?
        }

        data class Tool(override val key: String, override val call: ToolCallData, override val result: ChatMessage?) : ToolLike

        /** One web_search: the pages it found, and the pages it went on to read itself. */
        data class WebSearch(
            override val key: String,
            override val call: ToolCallData,
            override val result: ChatMessage?,
            val found: List<Source>,
            val read: List<Source>,
        ) : ToolLike

        /** Consecutive page reads, shown as one row with one link per page. */
        data class PagesRead(
            override val key: String,
            val calls: List<ToolCallData>,
            val results: List<ChatMessage?>,
            val pages: List<Source>,
        ) : ToolLike {
            override val call: ToolCallData get() = calls.last()
            override val result: ChatMessage? get() = results.last()
        }
    }

    /** Preserve model request boundaries: thought, commentary, calls, then the next request. */
    fun timeline(messages: List<ChatMessage>, running: List<ToolCallData> = emptyList(), streamingThinking: String = "", streamId: String = "live", streamingCommentary: String = ""): List<Entry> {
        val results = messages.filter { it.role == Role.TOOL }.associateBy { it.toolCallId }
        val parents = messages.withIndex().filter { it.value.role == Role.ASSISTANT && it.value.toolCallId == null }
        val answerIndex = parents.lastOrNull()?.takeIf { it.value.toolCalls.isEmpty() }?.index
        val titles = searchTitles(messages, results)
        val seenCalls = hashSetOf<String>()
        return buildList {
            // Page reads with nothing between them are one row, like the search they answer.
            val reads = ArrayList<ToolCallData>()
            fun flushReads() {
                if (reads.isEmpty()) return
                add(Entry.PagesRead("read-${reads.first().id}", reads.toList(), reads.map { results[it.id] },
                    reads.mapNotNull { readPage(it, results[it.id], titles) }))
                reads.clear()
            }
            fun addCall(call: ToolCallData) {
                when (call.name) {
                    "web_search" -> {
                        flushReads()
                        val text = results[call.id]?.takeUnless { it.isError }?.text.orEmpty()
                        add(Entry.WebSearch("tool-${call.id}", call, results[call.id], searchResults(text),
                            com.androidharness.app.tools.SearchPassages.readSources(text).mapNotNull { source(it.title, it.url, true) }))
                    }
                    "web_fetch", "browser_read" -> reads += call
                    else -> {
                        flushReads()
                        add(Entry.Tool("tool-${call.id}", call, results[call.id]))
                    }
                }
            }
            for ((index, message) in parents) {
                val key = message.id ?: "message-$index"
                // Reads stay in one row across requests, so only something that is not a read
                // ends the row: a search, another tool, or the answer itself.
                if (message.toolCalls.none { it.name == "web_fetch" || it.name == "browser_read" }) flushReads()
                if (message.thinking.isNotBlank() || message.thinkingMs > 0 || (message.generation.reasoningTokens ?: 0) > 0)
                    add(Entry.Thought("$key-thinking", message.thinking, message.thinkingMs))
                if (message.text.isNotBlank() && index != answerIndex) add(Entry.Commentary("$key-commentary", message.text))
                for (call in message.toolCalls) {
                    if (call.name != "offer_code_handoff" && seenCalls.add(call.id)) addCall(call)
                }
            }
            if (streamingThinking.isNotBlank()) add(Entry.Thought("$streamId-thinking", streamingThinking, 0))
            if (streamingCommentary.isNotBlank()) add(Entry.Commentary("$streamId-commentary", streamingCommentary))
            for (call in running) {
                if (call.name != "offer_code_handoff" && seenCalls.add(call.id)) addCall(call)
            }
            flushReads()
        }
    }

    /** The pages one search returned, in its own order. */
    private fun searchResults(text: String): List<Source> =
        WebSearchText.parse(text.lineSequence().take(400).joinToString("\n")).mapNotNull { source(it.title, it.url, false) }

    /** Titles the turn's searches returned, so a page opened afterwards can be named. */
    private fun searchTitles(messages: List<ChatMessage>, results: Map<String?, ChatMessage>): Map<String, String> {
        val titles = HashMap<String, String>()
        for (call in calls(messages)) {
            if (call.name != "web_search") continue
            val text = results[call.id]?.takeUnless { it.isError }?.text ?: continue
            WebSearchText.parse(text.lineSequence().take(400).joinToString("\n"))
                .forEach { titles.putIfAbsent(canonicalResultUrl(it.url), it.title) }
            // Pages the search read itself are only listed among its passages, and a later
            // fetch of one of those should still be named.
            com.androidharness.app.tools.SearchPassages.readSources(text)
                .forEach { titles.putIfAbsent(canonicalResultUrl(it.url), it.title) }
        }
        return titles
    }

    /** The page a read call opened, named from the turn's own search results when it carries no title. */
    private fun readPage(call: ToolCallData, result: ChatMessage?, titles: Map<String, String>): Source? {
        if (result == null || result.isError) return null
        if (!(result.generation.research?.pageRead ?: ReadableWebPage.legacyRead(result.text))) return null
        val url = result.generation.research?.pageUrl
            ?: runCatching { Json.parseToJsonElement(call.argumentsJson).jsonObject["url"]?.jsonPrimitive?.content }.getOrNull()
            ?: return null
        return source(titles[canonicalResultUrl(url)] ?: browserTitle(result.text).orEmpty(), url, true)
    }

    /** browser_read leads its output with the page title; a direct fetch carries none. */
    private fun browserTitle(text: String): String? = text.lineSequence().take(4)
        .firstOrNull { it.startsWith("Title: ") }?.removePrefix("Title: ")?.trim()
        ?.takeIf { it.isNotEmpty() && it != "(no title)" }

    private fun source(title: String, rawUrl: String, read: Boolean): Source? {
        val uri = httpUri(rawUrl) ?: return null
        val host = uri.host.removePrefix("www.")
        return Source(title.trim().ifBlank { host }.take(240), uri.toASCIIString(), host, read)
    }

    /** A public http(s) address without credentials; anything else is not a source. */
    private fun httpUri(rawUrl: String): URI? {
        val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return null
        if (uri.scheme?.lowercase() !in setOf("https", "http") || uri.host.isNullOrBlank() || uri.rawUserInfo != null) return null
        return uri
    }

    fun sources(messages: List<ChatMessage>, limit: Int = 100): List<Source> {
        val results = messages.filter { it.role == Role.TOOL && !it.isError }.associateBy { it.toolCallId }
        val sources = linkedMapOf<String, Source>()
        fun add(title: String, rawUrl: String, read: Boolean) {
            val uri = httpUri(rawUrl) ?: return
            val url = uri.toASCIIString()
            val key = canonicalResultUrl(url)
            val existing = sources[key]
            if (existing != null) sources[key] = existing.copy(read = existing.read || read)
            else if (sources.size < limit) sources[key] = Source(title.trim().ifBlank { uri.host }.take(240), url, uri.host.removePrefix("www."), read)
        }
        for (call in calls(messages)) {
            val result = results[call.id] ?: continue
            when (call.name) {
                "web_search" -> {
                    WebSearchText.parse(result.text.lineSequence().take(400).joinToString("\n"))
                        .forEach { add(it.title, it.url, false) }
                    com.androidharness.app.tools.SearchPassages.readSources(result.text).forEach { add(it.title, it.url, true) }
                }
                "web_fetch", "browser_read" -> if (result.generation.research?.pageRead ?: ReadableWebPage.legacyRead(result.text)) {
                    val url = result.generation.research?.pageUrl ?: runCatching { Json.parseToJsonElement(call.argumentsJson).jsonObject["url"]?.jsonPrimitive?.content }.getOrNull()
                    if (url != null) add("", url, true)
                }
            }
        }
        return sources.values.toList()
    }

    /** Direct image URL to the page it was found on, for captions and source actions. */
    fun imageSources(messages: List<ChatMessage>): Map<String, String> {
        val results = messages.filter { it.role == Role.TOOL && !it.isError }.associateBy { it.toolCallId }
        val out = linkedMapOf<String, String>()
        for (call in calls(messages)) {
            if (call.name != "web_fetch" && call.name != "browser_read" && call.name != "web_search") continue
            val text = results[call.id]?.text ?: continue
            for (image in PageImageText.parse(text)) out.putIfAbsent(image.imageUrl, image.pageUrl)
        }
        return out
    }

    /** All matching tool receipts contribute; a later fetch never waits for another search. */
    fun researchProgress(messages: List<ChatMessage>): ResearchProgress? {
        val results = messages.filter { it.role == Role.TOOL && !it.isError }.associateBy { it.toolCallId }
        val pattern = Regex(
            "\\[sources this turn: (\\d+)/(\\d+), \\d+ remaining" +
                "(?:; pages read: (\\d+)/(\\d+) required)?",
        )
        var latest: ResearchProgress? = null
        var readCount = 0
        val readPages = hashSetOf<String>()
        for (call in calls(messages)) {
            val result = results[call.id] ?: continue
            val receipt = result.generation.research
            if (call.name in setOf("web_search", "web_fetch", "browser_read") && receipt != null) {
                readCount = maxOf(readCount, receipt.pagesRead ?: 0)
                if (receipt.pageRead) receipt.pageUrl?.let { readPages += canonicalResultUrl(it) }
                if (receipt.sourcesMax != null && receipt.sourcesMax > 0 && receipt.sourcesUsed != null) latest = ResearchProgress(
                    maxOf(latest?.sourcesUsed ?: 0, receipt.sourcesUsed), receipt.sourcesMax,
                    readCount, receipt.readsRequired ?: latest?.readsRequired ?: 0)
                continue
            }
            if (call.name == "web_fetch" || call.name == "browser_read") {
                if (ReadableWebPage.legacyRead(result.text)) runCatching {
                    Json.parseToJsonElement(call.argumentsJson).jsonObject["url"]?.jsonPrimitive?.content
                }.getOrNull()?.let { readPages += canonicalResultUrl(it) }
                continue
            }
            if (call.name != "web_search") continue
            val text = result.text
            val match = pattern.findAll(text).lastOrNull() ?: continue
            val values = match.groupValues
            latest = ResearchProgress(
                sourcesUsed = maxOf(latest?.sourcesUsed ?: 0, values[1].toIntOrNull() ?: continue),
                sourcesMax = values[2].toIntOrNull() ?: continue,
                pagesRead = values[3].toIntOrNull() ?: 0,
                readsRequired = values[4].toIntOrNull() ?: 0,
            )
            readCount = maxOf(readCount, latest.pagesRead)
        }
        return latest?.copy(pagesRead = maxOf(readCount, readPages.size))
    }
}
