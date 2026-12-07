package com.emo.companion

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

data class StudyNote(
    val id: Long,
    val topic: String,
    val content: String,
    val synced: Int,
    val ts: Long
)

class EmoPrefs(context: Context) {
    // Device-protected storage allows BootReceiver to read auto_start even during Direct Boot
    private val deCtx = context.createDeviceProtectedStorageContext()
    private val bootPrefs = deCtx.getSharedPreferences("emo_boot_prefs", Context.MODE_PRIVATE)
    private val prefs = context.getSharedPreferences("emo_prefs", Context.MODE_PRIVATE)

    var autoStartOnBoot: Boolean
        get() = bootPrefs.getBoolean("auto_start_boot", true)
        set(value) {
            bootPrefs.edit().putBoolean("auto_start_boot", value).apply()
        }

    var ecoMode: Boolean
        get() = prefs.getBoolean("eco_mode", true)
        set(value) { prefs.edit().putBoolean("eco_mode", value).apply() }

    var muted: Boolean
        get() = prefs.getBoolean("muted", false)
        set(value) { prefs.edit().putBoolean("muted", value).apply() }

    var geminiCloudEnabled: Boolean
        get() = prefs.getBoolean("gemini_cloud_enabled", false)
        set(value) { prefs.edit().putBoolean("gemini_cloud_enabled", value).apply() }

    var geminiApiKey: String
        get() = prefs.getString("gemini_api_key", "") ?: ""
        set(value) { prefs.edit().putString("gemini_api_key", value.trim()).apply() }

    var affection: Float
        get() = prefs.getFloat("emo_affection", 72f)
        set(value) { prefs.edit().putFloat("emo_affection", value.coerceIn(0f, 100f)).apply() }

    var energy: Float
        get() = prefs.getFloat("emo_energy", 85f)
        set(value) { prefs.edit().putFloat("emo_energy", value.coerceIn(0f, 100f)).apply() }
}

class EmoNotesDb(context: Context) :
    SQLiteOpenHelper(context, "emo_notes.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS study_notes (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                topic TEXT,
                content TEXT,
                synced INTEGER DEFAULT 0,
                ts INTEGER
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}

    fun addNote(topic: String, content: String) {
        val cv = ContentValues().apply {
            put("topic", topic.trim().ifEmpty { "General Study" })
            put("content", content.trim())
            put("synced", 0)
            put("ts", System.currentTimeMillis())
        }
        writableDatabase.insert("study_notes", null, cv)
    }

    fun getNotes(limit: Int = 30): List<StudyNote> {
        val list = mutableListOf<StudyNote>()
        readableDatabase.rawQuery(
            "SELECT id, topic, content, synced, ts FROM study_notes ORDER BY id DESC LIMIT ?",
            arrayOf(limit.toString())
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    StudyNote(
                        id = c.getLong(0),
                        topic = c.getString(1) ?: "General",
                        content = c.getString(2) ?: "",
                        synced = c.getInt(3),
                        ts = c.getLong(4)
                    )
                )
            }
        }
        return list
    }

    fun markAllSynced() {
        writableDatabase.execSQL("UPDATE study_notes SET synced = 1 WHERE synced = 0")
    }
}

class GeminiBridge(
    private val context: Context,
    private val prefs: EmoPrefs,
    private val db: EmoNotesDb
) {
    fun exportMarkdown(): Pair<File, Int> {
        val notes = db.getNotes(100).reversed()
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
        val sb = StringBuilder("# EMO Mobile Study Notes (Gemini Notebook Export)\n\n")
        var newCount = 0
        for (n in notes) {
            if (n.synced == 0) newCount++
            sb.append("## [${fmt.format(Date(n.ts))}] ${n.topic}\n${n.content}\n\n")
        }
        if (notes.isEmpty()) sb.append("No study notes saved yet.\n")
        val outDir = context.getExternalFilesDir(null) ?: context.filesDir
        val outFile = File(outDir, "gemini_notebook_export.md")
        outFile.writeText(sb.toString(), Charsets.UTF_8)
        db.markAllSynced()
        return outFile to newCount
    }

    fun askOrSearch(
        query: String,
        topic: String,
        searchMode: Boolean,
        callback: (answer: String, directive: String) -> Unit
    ) {
        val q = query.trim()
        if (q.isEmpty()) return
        val notes = db.getNotes(12)
        val notesCtx = notes.joinToString("\n") { "- [${it.topic}]: ${it.content}" }

        if (!prefs.geminiCloudEnabled || prefs.geminiApiKey.isBlank()) {
            val local = offlineNotesFallback(q, topic, notes)
            if (searchMode) {
                try {
                    val intent = Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("https://gemini.google.com/app?q=" + URLEncoder.encode(q, "UTF-8"))
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                } catch (_: Exception) {
                }
                callback("Opened Gemini Search in browser for '$q'.\n$local", "STUDY_NOTES")
            } else {
                callback(local, "STUDY_NOTES")
            }
            return
        }

        thread {
            try {
                val model = "gemini-2.5-flash"
                val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=${prefs.geminiApiKey}")
                val sysPrompt = "You are Gemini connected to EMO Mobile Companion. Answer concisely using the user's notes when helpful. Optionally end with one tag: [EMO_CMD:DANCE], [EMO_CMD:RIFLE], [EMO_CMD:WALK], or [EMO_CMD:STUDY_NOTES]."
                val prompt = "Topic: ${topic.ifBlank { "General" }}\nNotes:\n${notesCtx.ifBlank { "None" }}\n\n${if (searchMode) "Search: " else ""}$q"

                val body = JSONObject().apply {
                    put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", sysPrompt))))
                    put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
                    put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
                    put("generationConfig", JSONObject().put("maxOutputTokens", 240).put("temperature", 0.4))
                }

                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 10000
                    readTimeout = 10000
                    setRequestProperty("Content-Type", "application/json")
                    doOutput = true
                    outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                }

                val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
                val raw = stream.bufferedReader().readText()
                if (conn.responseCode !in 200..299) {
                    val fb = offlineNotesFallback(q, topic, notes)
                    callback("(Gemini HTTP ${conn.responseCode} fallback)\n$fb", "STUDY_NOTES")
                    return@thread
                }

                val parts = JSONObject(raw)
                    .optJSONArray("candidates")?.optJSONObject(0)
                    ?.optJSONObject("content")?.optJSONArray("parts")
                val textBuilder = StringBuilder()
                if (parts != null) {
                    for (i in 0 until parts.length()) {
                        textBuilder.append(parts.optJSONObject(i)?.optString("text", "") ?: "")
                    }
                }
                var directive = ""
                val cleanLines = mutableListOf<String>()
                for (line in textBuilder.toString().lines()) {
                    val s = line.trim()
                    if (s.startsWith("[EMO_CMD:") && s.endsWith("]")) {
                        directive = s.substring(9, s.length - 1).trim()
                    } else {
                        cleanLines.add(line)
                    }
                }
                callback(cleanLines.joinToString("\n").trim(), directive)
            } catch (e: Exception) {
                val fb = offlineNotesFallback(q, topic, notes)
                callback("(Offline fallback: ${e.message})\n$fb", "STUDY_NOTES")
            }
        }
    }

    private fun offlineNotesFallback(q: String, topic: String, notes: List<StudyNote>): String {
        val words = q.lowercase().split(Regex("[^a-z0-9]+")).filter { it.length >= 3 }
        val scored = notes.mapNotNull { n ->
            val hay = "${n.topic} ${n.content}".lowercase()
            val sc = words.count { hay.contains(it) }
            if (sc > 0) sc to n else null
        }.sortedByDescending { it.first }

        return if (scored.isNotEmpty()) {
            "Found in your saved notes:\n" + scored.take(3).joinToString("\n") { (_, n) -> "• [${n.topic}]: ${n.content}" }
        } else {
            "No exact match in local notes for '$q' (Topic: ${topic.ifBlank { "General" }}). Save a note or add a Gemini API key in the Hub."
        }
    }
}