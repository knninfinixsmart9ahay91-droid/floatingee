package com.nyx.floatingai

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.view.Display
import android.view.accessibility.AccessibilityEvent

/**
 * Ambil screenshot lewat Accessibility (Android 11+), tanpa rekam layar.
 * Tidak membaca isi layar: onAccessibilityEvent sengaja kosong.
 */
class ScreenshotService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: ScreenshotService? = null
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    /** Hasil dikirim ke cb di main thread; null kalau gagal. */
    fun shot(cb: (Bitmap?) -> Unit) {
        if (Build.VERSION.SDK_INT < 30) { cb(null); return }
        takeScreenshot(
            Display.DEFAULT_DISPLAY,
            mainExecutor,
            object : AccessibilityService.TakeScreenshotCallback {
                override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                    val bmp = try {
                        Bitmap.wrapHardwareBuffer(result.hardwareBuffer, result.colorSpace)
                            ?.copy(Bitmap.Config.ARGB_8888, false)
                    } catch (e: Exception) {
                        null
                    }
                    result.hardwareBuffer.close()
                    cb(bmp)
                }

                override fun onFailure(errorCode: Int) {
                    cb(null)
                }
            }
        )
    }
}
