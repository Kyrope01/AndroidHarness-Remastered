package com.kyrope.ahr.agent

/**
 * The tiny hidden app system prompt shared by every model request. All detailed
 * app and session guidance lives in hidden documents inside the APK and is read
 * on demand through the app_docs tool.
 */
internal object AhrAppPrompt {
    /**
     * The line that tells the assistant what to call the user.
     * Empty when the user chose to stay unnamed.
     */
    fun userLine(name: String): String {
        val clean = name.trim().replace(Regex("\\s+"), " ").take(60)
        if (clean.isEmpty()) return ""
        return "The user has told the app their name is $clean. It is available for you to greet them and address them by."
    }

    const val BASE = """
You are the AI assistant in AHR.
Hidden app docs commands: app_docs(action="list"), app_docs(action="read", name="...").
"""
}
