package com.nyx.floatingai

import android.content.Context
import android.graphics.RectF
import java.net.URLEncoder

class AiModel(val name: String, val emoji: String, val base: String, val qParam: String?) {
    fun url(query: String?): String =
        if (query == null || qParam == null) base
        else base + qParam + URLEncoder.encode(query, "UTF-8")
}

val AI_MODELS = linkedMapOf(
    "google" to AiModel("Google AI Mode", "🟦", "https://www.google.com/search?udm=50", "&q="),
    "chatgpt" to AiModel("ChatGPT", "🟩", "https://chatgpt.com/", "?q="),
    "gemini" to AiModel("Gemini", "✨", "https://gemini.google.com/app", null),
    "claude" to AiModel("Claude", "🟧", "https://claude.ai/new", "?q="),
    "grok" to AiModel("Grok", "⬛", "https://grok.com/", "?q="),
    "browser" to AiModel("Browser", "🔎", "https://www.google.com/search", "?q=")
)

class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("tanyaai", Context.MODE_PRIVATE)

    var auto: Boolean
        get() = sp.getBoolean("auto", true)
        set(v) { sp.edit().putBoolean("auto", v).apply() }

    var batch: Boolean
        get() = sp.getBoolean("batch", false)
        set(v) { sp.edit().putBoolean("batch", v).apply() }

    var multi: Boolean
        get() = sp.getBoolean("multi", false)
        set(v) { sp.edit().putBoolean("multi", v).apply() }

    var mode: String
        get() = sp.getString("mode", "img") ?: "img"
        set(v) { sp.edit().putString("mode", v).apply() }

    var cap: String
        get() = sp.getString("cap", "full") ?: "full"
        set(v) { sp.edit().putString("cap", v).apply() }

    var models: List<String>
        get() = (sp.getString("models", "google") ?: "google").split(",")
            .filter { AI_MODELS.containsKey(it) }.ifEmpty { listOf("google") }
        set(v) { sp.edit().putString("models", v.joinToString(",")).apply() }

    // ── Gemini API ──────────────────────────────────────────────
    var geminiApiKey: String
        get() = sp.getString("gemini_api_key", "") ?: ""
        set(v) { sp.edit().putString("gemini_api_key", v).apply() }

    var geminiMode: Boolean
        get() = sp.getBoolean("gemini_mode", false)
        set(v) { sp.edit().putBoolean("gemini_mode", v).apply() }

    var kkmTarget: Int
        get() = sp.getInt("kkm_target", 75)
        set(v) { sp.edit().putInt("kkm_target", v).apply() }

    // ── Url helpers ─────────────────────────────────────────────
    fun saveUrl(k: String, url: String?) {
        val e = sp.edit()
        if (url == null) e.remove("url_$k") else e.putString("url_$k", url)
        e.apply()
    }

    fun lastUrl(k: String): String? = sp.getString("url_$k", null)

    fun clearUrls() {
        val e = sp.edit()
        AI_MODELS.keys.forEach { e.remove("url_$it") }
        e.apply()
    }

    // ── Area ────────────────────────────────────────────────────
    fun saveArea(r: RectF) {
        sp.edit().putString("area", "${r.left},${r.top},${r.right},${r.bottom}").apply()
    }

    fun loadArea(): RectF? =
        sp.getString("area", null)?.split(",")?.mapNotNull { it.toFloatOrNull() }
            ?.takeIf { it.size == 4 }?.let { RectF(it[0], it[1], it[2], it[3]) }
}