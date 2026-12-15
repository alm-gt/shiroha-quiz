package com.yiqiu.shirohaquiz.plugins

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.widget.Toast
import com.yiqiu.shirohaquiz.core.logging.AppLog
import com.yiqiu.shirohaquiz.core.store.RoomStore
import com.yiqiu.shirohaquiz.state.QuizRepository
import com.yiqiu.shirohaquiz.ui.text.PluginBridge
import org.json.JSONArray
import org.json.JSONObject

/**
 * `window.ShirohaBridge` 的原生实现。
 *
 * JS 调用发生在 WebView 的 JavaBridge 线程，因此所有碰 UI 的动作（Toast/震动）都 post 回主线程；
 * [reportDuration] 只写 Room（review_log 的 durationMs），不触发任何界面操作。
 */
class QuizPluginBridge(private val context: Context) : PluginBridge {

    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())

    override fun getQuestionData(): String {
        val question = runCatching { QuizRepository.currentPracticeQuestion() }.getOrNull()
            ?: return """{"question":null}"""
        val payload = JSONObject().apply {
            put("id", question.id)
            put("number", question.number)
            put("type", question.type.name)
            put("question", question.question)
            put("analysis", question.analysis)
            put("options", JSONArray().apply {
                question.options.forEach { option ->
                    put(JSONObject().apply {
                        put("key", option.key)
                        put("text", option.text)
                    })
                }
            })
            put("answer", JSONArray().apply { question.answer.forEach { put(it) } })
        }
        return JSONObject().put("question", payload).toString()
    }

    override fun reportDuration(durationMs: Long): Boolean {
        if (durationMs <= 0L) return false
        val question = runCatching { QuizRepository.currentPracticeQuestion() }.getOrNull() ?: return false
        return RoomStore.updateLatestReviewDurationBlocking(question.id, durationMs.coerceAtMost(6 * 60 * 60 * 1000L))
    }

    override fun playSound(type: String) {
        main.post {
            val tone = if (type.equals("fail", true)) ToneGenerator.TONE_PROP_NACK else ToneGenerator.TONE_PROP_ACK
            runCatching {
                val generator = ToneGenerator(AudioManager.STREAM_MUSIC, 60)
                generator.startTone(tone, 120)
                main.postDelayed({ runCatching { generator.release() } }, 400)
            }
        }
    }

    override fun triggerHaptic() {
        main.post {
            runCatching {
                val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    (appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                } ?: return@post
                if (!vibrator.hasVibrator()) return@post
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createOneShot(24L, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(24L)
                }
            }
        }
    }

    override fun log(level: String, message: String) {
        if (message.isBlank()) return
        // 插件可能在循环里刷日志，这里硬截断 300 字
        val safe = message.take(300)
        when (level.trim().uppercase()) {
            "E", "ERROR" -> AppLog.e("Plugin", safe)
            "W", "WARN", "WARNING" -> AppLog.w("Plugin", safe)
            "D", "DEBUG" -> AppLog.d("Plugin", safe)
            else -> AppLog.i("Plugin", safe)
        }
    }

    override fun showToast(message: String) {
        if (message.isBlank()) return
        val text = message.take(200)
        main.post { runCatching { Toast.makeText(appContext, text, Toast.LENGTH_SHORT).show() } }
    }
}