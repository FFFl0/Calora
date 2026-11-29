package com.calora.app.data.ai

/**
 * Vision services the photo analysis can use with the user's own API key.
 * Model IDs are defaults only: the user can change them on the key screen, since
 * providers rename and retire models more often than the app is updated.
 */
enum class AiProvider(
    val id: String,
    val title: String,
    val subtitle: String,
    val keyHint: String,
    val defaultModel: String,
    val keySite: String,
) {
    ANTHROPIC("anthropic", "Claude", "Anthropic", "sk-ant-…", "claude-opus-5-5", "platform.claude.com"),
    OPENAI("openai", "ChatGPT", "OpenAI", "sk-…", "gpt-4o", "platform.openai.com"),
    GEMINI("gemini", "Gemini", "Google AI Studio", "AIza…", "gemini-2.5-flash", "aistudio.google.com"),
    OPENROUTER("openrouter", "OpenRouter", "Сотни моделей по одному ключу", "sk-or-…", "openai/gpt-4o", "openrouter.ai");

    companion object {
        fun of(id: String?) = entries.firstOrNull { it.id == id } ?: ANTHROPIC
    }
}
