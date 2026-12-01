package com.nyx.floatingai

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Riwayat scan: disimpan di memori internal aplikasi (maksimal 50 terakhir). */
class HistoryStore(ctx: Context) {

    class Entry(val id: Long, val mode: String, val text: String?, val file: String?)

    private val dir = File(ctx.filesDir, "history").apply { mkdirs() }
    private val index = File(dir, "index.json")
    private val max = 50

    private fun str(o: JSONObject, k: String): String? =
        if (o.has(k) && !o.isNull(k)) o.getString(k) else null

    @Synchronized
    fun list(): List<Entry> {
        if (!index.exists()) return emptyList()
        return try {
            val a = JSONArray(index.readText())
            (0 until a.length()).map {
                val o = a.getJSONObject(it)
                Entry(o.getLong("id"), o.getString("mode"), str(o, "text"), str(o, "file"))
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    @Synchronized
    private fun save(l: List<Entry>) {
        val a = JSONArray()
        l.forEach { e ->
            a.put(
                JSONObject()
                    .put("id", e.id)
                    .put("mode", e.mode)
                    .put("text", e.text ?: JSONObject.NULL)
                    .put("file", e.file ?: JSONObject.NULL)
            )
        }
        index.writeText(a.toString())
    }

    @Synchronized
    private fun add(e: Entry): Entry {
        val l = list().toMutableList()
        l.add(0, e)
        while (l.size > max) {
            val old = l.removeAt(l.size - 1)
            old.file?.let { File(dir, it).delete() }
        }
        save(l)
        return e
    }

    fun addImage(bytes: ByteArray): Entry {
        val id = System.currentTimeMillis()
        val name = "h_$id.jpg"
        File(dir, name).writeBytes(bytes)
        return add(Entry(id, "img", null, name))
    }

    fun addText(text: String): Entry = add(Entry(System.currentTimeMillis(), "txt", text, null))

    fun find(id: Long): Entry? = list().find { it.id == id }

    fun imageFile(e: Entry): File? = e.file?.let { File(dir, it) }?.takeIf { it.exists() }

    @Synchronized
    fun delete(id: Long) {
        val l = list().toMutableList()
        val e = l.find { it.id == id } ?: return
        e.file?.let { File(dir, it).delete() }
        l.remove(e)
        save(l)
    }

    @Synchronized
    fun clear() {
        dir.listFiles()?.forEach { it.delete() }
    }
}
