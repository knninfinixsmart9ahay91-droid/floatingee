package com.nyx.floatingai

import android.graphics.Bitmap
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class GeminiResult(
    val type: String,          // "multiple_choice" | "essay"
    val answer: String,        // "B" atau teks jawaban essay
    val confidence: Float,     // 0.0–1.0
    val score: Float,          // estimasi nilai 0–100
    val reasoning: String      // penjelasan singkat
)

object GeminiClient {

    private const val BASE = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent"

    private val SYSTEM_PROMPT = """
Kamu adalah asisten pengerjaan soal ujian. Analisis gambar soal dan jawab dengan format JSON berikut TANPA markdown, TANPA backtick, hanya JSON murni:

Jika soal PILIHAN GANDA:
{
  "type": "multiple_choice",
  "answer": "B",
  "confidence": 0.95,
  "score": 100,
  "reasoning": "alasan singkat"
}

Jika soal ESSAY/ISIAN:
{
  "type": "essay",
  "answer": "jawaban lengkap di sini",
  "confidence": 0.85,
  "score": 88,
  "reasoning": "alasan singkat"
}

Rules:
- "answer" untuk pilihan ganda: HANYA huruf pilihan (A/B/C/D/E), tidak lebih
- "score": estimasi nilai yang akan didapat (0–100)
- "confidence": keyakinan kamu atas jawaban (0.0–1.0)
- Jika tidak yakin, tetap jawab dengan confidence rendah, JANGAN return format lain
- Output HANYA JSON, tidak ada teks lain
""".trimIndent()

    fun ask(bitmap: Bitmap, apiKey: String): GeminiResult {
        val b64 = bitmapToB64(bitmap)

        val payload = JSONObject().apply {
            put("system_instruction", JSONObject().apply {
                put("parts", JSONArray().apply {
                    put(JSONObject().put("text", SYSTEM_PROMPT))
                })
            })
            put("contents", JSONArray().apply {
                put(JSONObject().apply {
                    put("parts", JSONArray().apply {
                        put(JSONObject().apply {
                            put("inline_data", JSONObject().apply {
                                put("mime_type", "image/jpeg")
                                put("data", b64)
                            })
                        })
                        put(JSONObject().put("text", "Analisis soal ini dan jawab sesuai format."))
                    })
                })
            })
            put("generationConfig", JSONObject().apply {
                put("temperature", 0.1)
                put("maxOutputTokens", 512)
            })
        }

        val url = URL("$BASE?key=$apiKey")
        val conn = url.openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.setRequestProperty("Content-Type", "application/json")
        conn.doOutput = true
        conn.connectTimeout = 15_000
        conn.readTimeout = 20_000

        conn.outputStream.use { it.write(payload.toString().toByteArray()) }

        val raw = conn.inputStream.bufferedReader().readText()
        conn.disconnect()

        return parseResponse(raw)
    }

    private fun parseResponse(raw: String): GeminiResult {
        val root = JSONObject(raw)
        val text = root
            .getJSONArray("candidates")
            .getJSONObject(0)
            .getJSONObject("content")
            .getJSONArray("parts")
            .getJSONObject(0)
            .getString("text")
            .trim()

        // strip markdown fence kalau Gemini bandel
        val clean = text
            .removePrefix("```json").removePrefix("```")
            .removeSuffix("```").trim()

        val j = JSONObject(clean)
        return GeminiResult(
            type       = j.optString("type", "essay"),
            answer     = j.optString("answer", ""),
            confidence = j.optDouble("confidence", 0.0).toFloat(),
            score      = j.optDouble("score", 0.0).toFloat(),
            reasoning  = j.optString("reasoning", "")
        )
    }

    private fun bitmapToB64(bmp: Bitmap): String {
        val scale = minOf(1f, 1280f / maxOf(bmp.width, bmp.height))
        val scaled = if (scale < 1f)
            Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true)
        else bmp
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }
}