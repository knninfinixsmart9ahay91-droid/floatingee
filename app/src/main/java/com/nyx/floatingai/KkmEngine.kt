package com.nyx.floatingai

data class KkmDecision(
    val shouldAnswer: Boolean,
    val displayAnswer: String,
    val displayScore: String,
    val displayConfidence: String,
    val isAboveKkm: Boolean,
    val warningMessage: String?
)

object KkmEngine {

    fun evaluate(result: GeminiResult, kkmTarget: Int): KkmDecision {
        val estimatedScore = result.score
        val isAboveKkm = estimatedScore >= kkmTarget
        val confidencePercent = (result.confidence * 100).toInt()

        // Jawab kalau estimasi score ≥ KKM DAN confidence ≥ 60%
        val shouldAnswer = isAboveKkm && result.confidence >= 0.60f

        val displayAnswer = when (result.type) {
            "multiple_choice" -> result.answer.uppercase().take(1)
            else -> result.answer.take(300)
        }

        val warning = when {
            !isAboveKkm -> "⚠️ Estimasi ${estimatedScore.toInt()} < KKM $kkmTarget, dilewati"
            result.confidence < 0.60f -> "⚠️ Confidence rendah ($confidencePercent%), dilewati"
            result.confidence < 0.75f -> "⚡ Confidence sedang ($confidencePercent%), tetap jawab"
            else -> null
        }

        return KkmDecision(
            shouldAnswer       = shouldAnswer,
            displayAnswer      = displayAnswer,
            displayScore       = "${estimatedScore.toInt()}/100",
            displayConfidence  = "$confidencePercent%",
            isAboveKkm         = isAboveKkm,
            warningMessage     = warning
        )
    }
}