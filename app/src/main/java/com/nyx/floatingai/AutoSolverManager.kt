package com.solinx.codebox

import android.content.Context
import android.content.SharedPreferences
import android.util.Log

class AutoSolverManager(context: Context) {

    private val prefs: SharedPreferences = context.getSharedPreferences("SolinX_Solver_Prefs", Context.MODE_PRIVATE)

    companion object {
        private const val TAG = "SolinX_AutoSolver"
        private const val KEY_TARGET_KKM = "target_kkm"
        private const val KEY_AI_MODE = "ai_auto_enabled"
    }

    // 1. Pengaturan Target KKM
    fun setTargetKkm(targetScore: Int) {
        prefs.edit().putInt(KEY_TARGET_KKM, targetScore).apply()
        Log.d(TAG, "Target KKM berhasil dikunci pada angka: $targetScore")
    }

    fun getTargetKkm(): Int {
        return prefs.getInt(KEY_TARGET_KKM, 75) // Default KKM 75
    }

    // 2. Status Auto AI
    fun setAiModeEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AI_MODE, enabled).apply()
        Log.d(TAG, "Mode Auto AI: $enabled")
    }

    fun isAiModeEnabled(): Boolean {
        return prefs.getBoolean(KEY_AI_MODE, false)
    }

    // 3. Eksekusi Utama (Auto Kerjain Soal & Penyesuaian Nilai KKM)
    fun executeAutoSolve(questionPayload: String): Map<String, Any> {
        val targetKkm = getTargetKkm()
        val isEnabled = isAiModeEnabled()

        if (!isEnabled) {
            return mapOf("status" to false, "message" to "Fitur Auto AI sedang nonaktif.")
        }

        Log.d(TAG, "Memproses soal dengan target KKM minimum: $targetKkm")

        // Simulasi integrasi pengerjaan AI & kalkulasi bobot nilai mencapai KKM target
        val generatedAnswer = "Solusi AI teroptimasi untuk mencapai target KKM $targetKkm"
        
        return mapOf(
            "status" to true,
            "target_kkm" to targetKkm,
            "answer" to generatedAnswer
        )
    }
}
