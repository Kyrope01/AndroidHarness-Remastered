package com.kyrope.ahr.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Conversation-only capabilities and presentation decisions. Code never uses this prompt. */
object ChatExperience {
    val tools = setOf(
        "web_search", "web_fetch", "browser_read", "view_chat_image", "zoom_chat_image", "read_tool_output", "read_chat_text", "read_chat_file", "read_screen",
        "search_chats", "recent_chats", "read_chat_snippet",
        "github_api", "github_search", "github_file",
        "remember", "recall",
        "visual_guide",
        "app_docs",
        "app_settings_find", "app_settings_change", "app_plugins",
        "reminder_set", "reminder_list", "reminder_cancel", "alarm_set", "timer_set",
    )


    fun title(text: String): String = com.kyrope.ahr.core.response.ColorSpans.strip(
        com.kyrope.ahr.core.response.UserMessageContent.visibleText(text))
        .substringBefore("[Attached file:").replace(Regex("\\s+"), " ").trim().take(72)

    /** Header label: Chat shows the model name without the catalog's provider prefix. */
    fun modelLabel(model: String?): String? = model?.substringAfterLast('/')?.takeIf { it.isNotBlank() }

    /** Chat prompt guidance for the header's research depth control. */
    fun researchDepthPrompt(
        depth: com.kyrope.ahr.data.SearchDepth,
        customSearchCount: Int = com.kyrope.ahr.data.SearchDepth.CUSTOM_SEARCH_DEFAULT,
    ): String {
        val safeCustomCount = com.kyrope.ahr.data.SearchDepth.clampCustomCount(customSearchCount)
        val requiredSearches = com.kyrope.ahr.data.SearchDepth.requiredCustomSearches(safeCustomCount)
        val base = when (depth) {
            com.kyrope.ahr.data.SearchDepth.OFF -> return "Web search is Off. The web_search tool is disabled. Do not search the web or use page-reading tools to run searches. You may still read links and use the other available tools. Answer from the conversation, your knowledge, and any pages you read; be clear when current information cannot be verified."
            com.kyrope.ahr.data.SearchDepth.INSTANT ->
                "The user chose Instant: run one quick search, use at most 5 distinct sources this turn, and answer from its passages as soon as the question is covered. Do not keep researching."
            com.kyrope.ahr.data.SearchDepth.DEEP ->
                "The user chose Deep search: run focused searches, read the strongest result pages with web_fetch, and use up to 20 distinct sources this turn. While budget remains and relevant angles are unexplored, keep searching; stop when the budget is used or new searches return no new sources. Use the reported dates and the freshness filter for time-sensitive questions."
            com.kyrope.ahr.data.SearchDepth.AUTO ->
                "Research depth is Auto: no fixed source limit. Match the effort to the question. A single fact or current figure usually needs one search answered from its passages; a comparison, recommendation or open-ended question needs several angles. Go as deep as the question needs."
            com.kyrope.ahr.data.SearchDepth.DEEP_RESEARCH ->
                "The user chose Deep research: plan queries across different angles, keep searching until the 50-source budget is used or further searches return no new sources, and read the strongest pages with web_fetch before answering. Do not stop early just because the first results look sufficient, and do not answer from snippets alone."
            com.kyrope.ahr.data.SearchDepth.MAX_RESEARCH ->
                "The user chose Max research: research exhaustively across queries and angles, keep searching until the 100-source budget is used or further searches return no new sources, and read the strongest pages with web_fetch before answering. Do not stop early just because the first results look sufficient, and do not answer from snippets alone."
            com.kyrope.ahr.data.SearchDepth.CUSTOM ->
                "The user chose Custom web research: you must perform $requiredSearches searches this turn. That is the exact required number, not a percentage. Plan distinct queries across relevant angles, perform all $requiredSearches web_search calls before answering, and use the strongest results you find."
        }
        val reading = " web_search reads the top result pages at the same time and returns their passages that best match the query; " +
            "those pages count as read. Answer from the passages when they cover the question, and do not fetch a page it already read. " +
            "Use web_fetch for a strong result it did not read, or when a passage is cut short and you need more. " +
            "When you need one specific fact from a long page, call web_fetch with find set to its terms instead of reading the whole page. " +
            "Prefer primary sources: official sites and documentation, the original publisher, papers, filings and dated reports, " +
            "over aggregators, content farms and unsourced summaries. When the best source you found for a claim is weak or secondhand, say so. " +
            "When search passages disagree on a fact, number or date, run one targeted search on that point before answering. " +
            "If they still disagree, or an important claim rests on a single source, put a check marker right after that sentence: " +
            "[short reason](check:URL1,URL2) with the URLs of the sources involved, comma separated, no spaces. Use it only for claims that matter. " +
            "Run independent searches for different angles in the same message: they run at the same time."
        val planning = if (depth == com.kyrope.ahr.data.SearchDepth.INSTANT) "" else
            " Before the first search, decide which angles the question needs and send all of their web_search calls in one message, " +
                "so several searches cost about as long as one. After reading the results, search again only for the gaps or " +
                "disagreements they revealed, and batch those follow-up searches together too. " +
                "When web_search reports that most results were already returned earlier this turn, that angle is covered: " +
                "try a genuinely different one or answer."
        return if (depth == com.kyrope.ahr.data.SearchDepth.CUSTOM)
            base + reading + planning + " This turn allows at most $safeCustomCount web_search calls; perform the required $requiredSearches calls before answering."
        else if (depth.maxSources == null) base + reading + planning
        else base + reading + planning + " web_search enforces this turn's source budget and reports how many sources remain; when it is used up, answer from the sources already collected instead of searching more."
    }

    /** Per-chat Default inherits the global Chat Option setting. */
    fun effectiveImageFrequency(
        perChat: com.kyrope.ahr.data.ImageFrequency,
        global: com.kyrope.ahr.data.ImageFrequency,
    ): com.kyrope.ahr.data.ImageFrequency =
        if (perChat == com.kyrope.ahr.data.ImageFrequency.DEFAULT) global else perChat

    /** This chat's picture setting, described rather than prescribed. */
    fun imageFrequencyPrompt(frequency: com.kyrope.ahr.data.ImageFrequency): String {
        val setting = when (frequency) {
            com.kyrope.ahr.data.ImageFrequency.NONE ->
                "This chat has images turned off: text and links only, with no Markdown image syntax and no image discovery."
            com.kyrope.ahr.data.ImageFrequency.LESS ->
                "This chat has images set to Rare: pictures are for explicit requests and for subjects that text alone cannot carry."
            com.kyrope.ahr.data.ImageFrequency.DEFAULT ->
                "This chat has images set to Default: pictures appear where they genuinely help the answer."
            com.kyrope.ahr.data.ImageFrequency.MORE ->
                "This chat has images set to Often: visual subjects and explicit requests usually carry a picture."
            com.kyrope.ahr.data.ImageFrequency.ALWAYS ->
                "This chat has images set to Always: substantive answers carry at least one relevant picture, and the first answer in a chat carries one too."
        }
        return if (frequency == com.kyrope.ahr.data.ImageFrequency.NONE) setting else "$setting $IMAGE_PRESENTATION_PROMPT"
    }

    private const val IMAGE_PRESENTATION_PROMPT = "Image frequency is a setting about how often pictures appear, not how many or where. " +
        "Pictures may sit before, between or after prose, inside rich components, or in a mix of both, and a gallery is one way of presenting a collection. " +
        "The count and placement the user asked for still apply."

    /** True when an answer shows at least one picture: Markdown, a bare image URL, or a gallery/profile image. */
    fun answerHasImage(text: String): Boolean =
        answerImage.containsMatchIn(text) || answerBareImage.containsMatchIn(text) || answerComponentImage.containsMatchIn(text)

    private val answerImage = Regex("""!\[[^\]]*]\((?:https?://|harness-image:)""")
    private val answerBareImage = Regex("""(?m)^\s*https?://\S+\.(?:png|jpe?g|webp|gif)(?:\?\S*)?\s*$""", RegexOption.IGNORE_CASE)
    private val answerComponentImage = Regex(""""image"\s*:\s*"https?://|"type"\s*:\s*"gallery"""")

    /** Sent when an Always-images chat answers without a picture. */
    const val IMAGE_NUDGE = "This chat's image setting is Always, but your answer has no picture. " +
        "Find a relevant image now: call web_fetch or browser_read with images=true on a relevant page, or use an image the user supplied. " +
        "Then give the complete answer again with relevant pictures, honoring the user's requested count and choosing inline Markdown, rich components, or both to suit the answer. " +
        "If no usable image can be found, give the same answer and say so in one short line."

    /** Answers shorter than this are replies, not answers that need a picture, unless it is the chat's first answer. */
    const val IMAGE_NUDGE_MIN_CHARS = 400

    /** Sent when a research turn tries to answer before reading enough pages. */
    fun researchReadNudge(
        depth: com.kyrope.ahr.data.SearchDepth,
        pagesRead: Int,
        minimum: Int,
    ): String {
        val level = depth.name.lowercase().replace('_', ' ')
        return "You have read $pagesRead page(s) with web_fetch, but this turn's $level level asks for at least " +
            "$minimum sources read before answering. Open the most relevant result pages with web_fetch, " +
            "use their actual content, then answer with inline citations."
    }
/**
 * What the image tools are. The app describes them; it does not tell the model
 * when to reach for them, so a model that can already see an image never
 * inspects or zooms it needlessly.
 */
internal val imageToolGuide = """Image capabilities available in this request:
- Images attached to the conversation are already visible to models with image input, at their full size.
- view_chat_image(url or image_id/image_number) returns the full frame of one image.
- zoom_chat_image(image_id/image_number, left/top/right/bottom) returns a crop on a 0..1000 scale; omitted bounds mean the full frame.
- web_fetch(images=true) and browser_read(images=true) discover image URLs and rendered-page assets; screenshot="viewport" or "full_page" captures HTML/CSS.
- A tool result carries display_url for the exact image or crop that was inspected, and reports delivered/image_attached, available_image, degraded, dimensions and truncated.
- A public image URL renders in the reply as ![caption](url)."""

/** One line anchoring the model to the user's local date; date-sensitive questions need it. */
fun dateLine(now: java.time.ZonedDateTime): String =
    "Current local date: ${now.toLocalDate()} (${now.zone.id}). Interpret today and relative dates using this date unless the user specifies another date or timezone."

/** Answer shape for unified conversations: short paragraphs, follow-up chips, occasional profile cards. */
internal const val ANSWER_STYLE = """# Answer shape
Answers render on a phone touchscreen: short paragraphs, blank lines between blocks, a bold lead-in or a short heading for longer answers, and code fenced with a language tag. A substantive answer can end with a follow-up block on its own lines, exactly like this:
::followups
- A natural next question
- Another useful next question
::
The suggestions are two or three lines under 80 characters each. One-line answers and a requested format carry no such block. A question about a named person, place, organization or product can carry one compact native profile card. Tool internals stay out of the reply."""
}
