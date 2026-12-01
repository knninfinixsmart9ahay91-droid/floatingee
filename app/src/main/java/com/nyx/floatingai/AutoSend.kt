package com.nyx.floatingai

import android.graphics.Bitmap
import android.util.Base64
import org.json.JSONObject
import java.io.ByteArrayOutputStream

/**
 * Bantu kirim screenshot otomatis ke halaman AI di WebView:
 * tempel gambar ke kolom unggah / kolom chat, ketik prompt, lalu klik kirim.
 * Sifatnya best-effort, karena tiap situs AI beda struktur halamannya.
 */
object AutoSend {

    const val PROMPT = "Jelaskan isi gambar ini dan jawab pertanyaan yang ada di dalamnya."

    fun toJpegBytes(src: Bitmap): ByteArray {
        val s = minOf(1f, 1280f / maxOf(src.width, src.height))
        val bmp = if (s < 1f)
            Bitmap.createScaledBitmap(src, (src.width * s).toInt(), (src.height * s).toInt(), true)
        else src
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 80, out)
        return out.toByteArray()
    }

    fun b64(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)

    fun script(b64: String): String =
        JS.replace("__B64__", b64).replace("__PROMPT__", JSONObject.quote(PROMPT))

    private val JS = """
(function () {
  var rid = (window.__tanyaRid = (window.__tanyaRid || 0) + 1);
  var B64 = "__B64__";
  var PROMPT = __PROMPT__;

  function mkDT() {
    var bin = atob(B64), u = new Uint8Array(bin.length);
    for (var i = 0; i < bin.length; i++) u[i] = bin.charCodeAt(i);
    var dt = new DataTransfer();
    dt.items.add(new File([u], "screenshot.jpg", { type: "image/jpeg" }));
    return dt;
  }

  function attach() {
    var dt = mkDT();
    var inp = document.querySelector('input[type=file][accept*="image"]') ||
              document.querySelector('input[type=file]');
    if (inp) {
      inp.files = dt.files;
      inp.dispatchEvent(new Event('input', { bubbles: true }));
      inp.dispatchEvent(new Event('change', { bubbles: true }));
      return true;
    }
    var t = document.querySelector('textarea, [contenteditable="true"], [role="textbox"]');
    if (t) {
      t.focus();
      t.dispatchEvent(new ClipboardEvent('paste', { clipboardData: dt, bubbles: true, cancelable: true }));
      return true;
    }
    return false;
  }

  function typeAndSend() {
    var t = document.querySelector('textarea, [contenteditable="true"], [role="textbox"]');
    if (t) {
      t.focus();
      if (t.tagName === 'TEXTAREA' || t.tagName === 'INPUT') {
        var set = Object.getOwnPropertyDescriptor(Object.getPrototypeOf(t), 'value').set;
        set.call(t, PROMPT);
        t.dispatchEvent(new Event('input', { bubbles: true }));
      } else {
        document.execCommand('insertText', false, PROMPT);
      }
    }
    setTimeout(function () {
      var b = document.querySelector(
        'button[data-testid="send-button"], button[aria-label*="Send" i], ' +
        'button[aria-label*="Kirim" i], button[aria-label*="Submit" i], button[type="submit"]');
      if (b && !b.disabled) b.click();
    }, 1500);
  }

  setTimeout(function () {
    var tries = 0;
    var iv = setInterval(function () {
      tries++;
      if (window.__tanyaRid !== rid) { clearInterval(iv); return; }
      var ok = false;
      try { ok = attach(); } catch (e) {}
      if (ok) { clearInterval(iv); setTimeout(typeAndSend, 2500); }
      else if (tries > 30) { clearInterval(iv); }
    }, 500);
  }, 2500);
})();
"""
}
