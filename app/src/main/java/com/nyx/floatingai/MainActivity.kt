package com.nyx.floatingai

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        status = findViewById(R.id.status)
        val startBtn = findViewById<Button>(R.id.btnStart)
        val stopBtn = findViewById<Button>(R.id.btnStop)

        startBtn.setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                startActivity(intent)
            } else {
                ContextCompat.startForegroundService(this, Intent(this, BubbleService::class.java))
                status.text = "Bulatan aktif. Minimize app ini, bulatannya tetap ngambang."
            }
        }

        stopBtn.setOnClickListener {
            stopService(Intent(this, BubbleService::class.java))
            status.text = "Bulatan dimatikan."
        }
    }

    override fun onResume() {
        super.onResume()
        if (Settings.canDrawOverlays(this)) {
            status.text = "Izin overlay sudah diberikan. Tekan Start Bubble."
        } else {
            status.text = "Izin 'tampil di atas aplikasi lain' belum diberikan. Tekan Start Bubble untuk mengizinkan."
        }
    }
}
