package com.cocauto.logic

import android.content.Context
import com.cocauto.utils.TouchAction
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import timber.log.Timber
import java.io.File
import java.io.FileReader
import java.io.FileWriter

class AttackRecorder(private val context: Context) {

    private val gson = Gson()
    private val recordingsDir: File = File(context.filesDir, "attack_recordings")

    init {
        if (!recordingsDir.exists()) recordingsDir.mkdirs()
    }

    // Lưu file với cấu trúc mới
    fun saveRecording(sessionName: String, actions: List<TouchAction>): String? {
        try {
            val timestamp = System.currentTimeMillis()
            val filename = "${sessionName}_$timestamp.json"
            val file = File(recordingsDir, filename)

            // Tổng thời gian = Tổng delay + Tổng duration
            val totalDuration = actions.fold(0L) { acc, act -> acc + act.delayBefore + act.duration }

            val data = RecordingData(
                metadata = RecordingMetadata("${sessionName}_$timestamp", timestamp, totalDuration, actions.size),
                actions = actions
            )

            FileWriter(file).use { gson.toJson(data, it) }
            return file.absolutePath
        } catch (e: Exception) {
            Timber.e(e, "Save error")
            return null
        }
    }

    fun loadRecording(filepath: String): RecordingData? {
        try {
            val file = File(filepath)
            if (!file.exists()) return null
            FileReader(file).use {
                return gson.fromJson(it, object : TypeToken<RecordingData>() {}.type)
            }
        } catch (e: Exception) { return null }
        return null
    }

    fun loadRecordingFromAssets(filename: String): RecordingData? {
        try {
            val path = if (filename.contains("/")) filename else "attack_scripts/$filename"
            context.assets.open(path).use {
                val json = it.bufferedReader().readText()
                return gson.fromJson(json, object : TypeToken<RecordingData>() {}.type)
            }
        } catch (e: Exception) { return null }
        return null
    }

    // Chuyển đổi dữ liệu sạch sang Gesture để GameLogic chạy
    fun buildGestureSummary(actions: List<TouchAction>): List<SimplifiedGesture> {
        val gestures = mutableListOf<SimplifiedGesture>()
        var timeline = 0L

        for (action in actions) {
            // Cộng thời gian nghỉ trước đó
            timeline += action.delayBefore
            val startT = timeline

            val type = if (action.type == "CLICK") "tap" else "swipe"

            gestures.add(SimplifiedGesture(
                type = type,
                startTimeMs = startT,
                durationMs = action.duration,
                startPoint = Pair(action.startX, action.startY),
                endPoint = Pair(action.endX, action.endY)
            ))

            // Cộng thời gian giữ tay để chuẩn bị cho action sau
            timeline += action.duration
        }
        return gestures
    }
}

data class RecordingData(val metadata: RecordingMetadata, val actions: List<TouchAction>)
data class RecordingMetadata(val name: String, val created: Long, val durationMs: Long, val totalActions: Int)
data class SimplifiedGesture(
    val type: String,
    val startTimeMs: Long,
    val durationMs: Long,
    val startPoint: Pair<Int, Int>,
    val endPoint: Pair<Int, Int>
)