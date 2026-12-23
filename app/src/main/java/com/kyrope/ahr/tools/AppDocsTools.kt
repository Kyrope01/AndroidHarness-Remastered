package com.kyrope.ahr.tools

import android.content.res.AssetManager
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/** Hidden documentation shipped inside the APK. It is never placed in the system prompt. */
object AppDocsAssets {
    const val ROOT = "ahr-docs"

    fun load(assets: AssetManager): Map<String, String> = buildMap {
        val names = runCatching { assets.list(ROOT) }.getOrNull().orEmpty()
        for (entry in names.filter { it.endsWith(".md") }.sorted()) {
            val text = runCatching {
                assets.open("$ROOT/$entry").bufferedReader().use { it.readText() }
            }.getOrNull() ?: continue
            put(entry.removeSuffix(".md"), text)
        }
    }
}

/**
 * Reads the app's hidden Markdown documentation on demand. Static docs come from
 * the APK assets; runtime docs such as the current session context are supplied
 * on [ToolContext.appDocs].
 */
class AppDocsTool(
    private val staticDocs: Map<String, String> = emptyMap(),
) : Tool {
    override val name = "app_docs"
    override val description =
        "Read AHR's hidden documentation and current session notes. Use action=list to see available documents, " +
            "then action=read with name to load one."
    override val parametersSchema = Schema.obj(
        mapOf(
            "action" to Schema.string("list or read. Defaults to list when name is omitted."),
            "name" to Schema.string("Document name from action=list, for example overview, guide, responses, chat or session."),
        ),
    )
    override val isReadOnly = true

    override suspend fun execute(args: JsonObject, ctx: ToolContext): ToolResult {
        val action = args["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase()?.ifBlank { null }
            ?: if (args["name"]?.jsonPrimitive?.contentOrNull.isNullOrBlank()) "list" else "read"
        val docs = linkedMapOf<String, String>().apply {
            putAll(staticDocs)
            putAll(ctx.appDocs)
        }
        return when (action) {
            "list" -> {
                if (docs.isEmpty()) return ToolResult(true, "No AHR documentation is available in this request.")
                val lines = docs.entries.joinToString("\n") { (name, content) ->
                    val summary = content.lineSequence()
                        .map { it.trim().removePrefix("#").trim() }
                        .firstOrNull { it.isNotEmpty() }
                        .orEmpty()
                    "- $name" + if (summary.isNotEmpty()) ": $summary" else ""
                }
                ToolResult(true, "AHR documentation (read one with app_docs(action=\"read\", name=\"...\")):\n$lines")
            }
            "read" -> {
                val name = args["name"]?.jsonPrimitive?.contentOrNull?.trim()?.removeSuffix(".md")?.lowercase()
                if (name.isNullOrBlank()) return ToolResult(false, "app_docs read needs a document name. Use action=list to see available names.")
                val content = docs[name]
                    ?: return ToolResult(false, "No document named '$name'. Available: ${docs.keys.sorted().joinToString(", ")}")
                ToolResult(true, content.trimEnd())
            }
            else -> ToolResult(false, "Unknown app_docs action '$action'. Use list or read.")
        }
    }
}
