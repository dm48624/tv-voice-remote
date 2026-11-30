package com.masselli.tvremote

import android.content.Context
import android.os.Handler
import android.os.Looper
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

/**
 * Listens for the wake word ("Remote") using Vosk, a free speech recognizer that runs entirely on
 * the tablet: nothing is sent anywhere while it waits. When it hears the word it stops listening
 * (so the normal voice recognition can use the microphone) and calls onWake.
 */
class HandsFree(
    private val context: Context,
    private val prefs: Prefs,
    private val onWake: () -> Unit,
    private val onStatus: (String) -> Unit
) {
    companion object {
        private const val MODEL_URL = "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip"
        private const val SAMPLE_RATE = 16000.0f
    }

    private val main = Handler(Looper.getMainLooper())
    private var model: Model? = null
    private var recognizer: Recognizer? = null
    private var service: SpeechService? = null
    private var loading = false

    /** True while the user has hands-free turned on (even during a command). */
    @Volatile var enabled = false
        private set

    private val wakeWord get() = prefs.wakeWord.lowercase().trim().ifEmpty { "remote" }

    fun enable() {
        enabled = true
        if (model == null) load() else listen()
    }

    fun disable() {
        enabled = false
        stopMic()
        onStatus("")
    }

    /** Let go of the microphone (for a command, or while the app isn't on screen). */
    fun pause() {
        paused = true
        stopMic()
    }

    /** Start waiting for the wake word again, if hands-free is on. */
    fun resume() {
        paused = false
        if (enabled && model != null) listen()
    }

    fun destroy() {
        stopMic()
        recognizer?.close(); recognizer = null
        model?.close(); model = null
    }

    private fun stopMic() {
        service?.let {
            try { it.stop() } catch (_: Exception) {}
            try { it.shutdown() } catch (_: Exception) {}
        }
        service = null
    }

    /** True while waiting for the wake word. */
    val isListening get() = service != null

    /** While true (a command is being heard), don't grab the microphone. */
    @Volatile var paused = false

    private fun listen() {
        if (service != null || !enabled || paused) return
        val rec = recognizer ?: return
        try {
            rec.reset()
            service = SpeechService(rec, SAMPLE_RATE).also { it.startListening(listener) }
            onStatus("Hands-free is on. Say \u201C" + wakeWord.replaceFirstChar { it.uppercase() } + "\u201D, wait for the beep, then your command.")
        } catch (e: Exception) {
            // Usually the microphone is still busy finishing the last command: try again shortly.
            service = null
            onStatus("Hands-free is waiting for the microphone…")
            main.postDelayed({ resume() }, 1500)
        }
    }

    private val listener = object : RecognitionListener {
        // Only finished phrases count; partial guesses were too eager.
        override fun onPartialResult(hypothesis: String?) {}
        override fun onResult(hypothesis: String?) = check(hypothesis)
        override fun onFinalResult(hypothesis: String?) = check(hypothesis)
        override fun onError(exception: Exception?) {
            onStatus("Hands-free stopped: ${exception?.message ?: "microphone error"}")
            stopMic()
            main.postDelayed({ if (!paused) resume() }, 2000)
        }
        override fun onTimeout() { stopMic(); if (!paused) resume() }
    }

    /**
     * Wake only when the wake word was said on its own (or with at most one other short word,
     * like "hey remote"), and the recognizer is confident about it. A TV line such as
     * "where's the remote" doesn't count.
     */
    private fun check(json: String?) {
        if (json.isNullOrEmpty() || service == null) return
        val o = try { JSONObject(json) } catch (_: Exception) { return }
        val words = o.optJSONArray("result") ?: return
        val list = (0 until words.length()).mapNotNull { words.optJSONObject(it) }
        if (list.isEmpty() || list.size > 2) return
        val hit = list.firstOrNull { it.optString("word") == wakeWord } ?: return
        if (hit.optDouble("conf", 0.0) < 0.85) return
        paused = true
        stopMic()
        main.post { onWake() }
    }

    // ---------- the speech model (about 40 MB, downloaded once) ----------

    private fun load() {
        if (loading) return
        loading = true
        Thread {
            try {
                val dir = ensureModel()
                val m = Model(dir.absolutePath)
                // Recognize ordinary speech (so other words aren't forced into "remote"),
                // with per-word confidence so we can insist on a clear "remote".
                val r = Recognizer(m, SAMPLE_RATE).apply { setWords(true) }
                model = m
                recognizer = r
                main.post { loading = false; if (enabled) listen() }
            } catch (e: Exception) {
                main.post {
                    loading = false
                    enabled = false
                    onStatus("Hands-free couldn't start: ${e.message}")
                }
            }
        }.start()
    }

    private fun findModelDir(root: File): File? {
        if (!root.isDirectory) return null
        if (File(root, "am").isDirectory || File(root, "conf").isDirectory) return root
        return root.listFiles()?.firstNotNullOfOrNull { if (it.isDirectory) findModelDir(it) else null }
    }

    private fun ensureModel(): File {
        val root = File(context.filesDir, "vosk")
        findModelDir(root)?.let { return it }
        root.deleteRecursively()
        root.mkdirs()
        main.post { onStatus("Getting hands-free ready: downloading the speech model (about 40 MB, one time only)…") }
        val client = OkHttpClient.Builder().readTimeout(60, TimeUnit.SECONDS).callTimeout(15, TimeUnit.MINUTES).build()
        val zip = File(context.filesDir, "vosk-model.zip")
        client.newCall(Request.Builder().url(MODEL_URL).build()).execute().use { r ->
            if (!r.isSuccessful) throw TvException("the download failed (error ${r.code})")
            val body = r.body ?: throw TvException("the download was empty")
            body.byteStream().use { input -> zip.outputStream().use { input.copyTo(it) } }
        }
        main.post { onStatus("Getting hands-free ready: unpacking the speech model…") }
        ZipInputStream(zip.inputStream().buffered()).use { zin ->
            var entry = zin.nextEntry
            while (entry != null) {
                val out = File(root, entry.name)
                if (!out.canonicalPath.startsWith(root.canonicalPath)) throw TvException("bad file in download")
                if (entry.isDirectory) out.mkdirs() else {
                    out.parentFile?.mkdirs()
                    out.outputStream().use { zin.copyTo(it) }
                }
                entry = zin.nextEntry
            }
        }
        zip.delete()
        return findModelDir(root) ?: throw TvException("the speech model didn't unpack correctly")
    }
}
