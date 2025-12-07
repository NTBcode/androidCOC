package com.cocauto.logic

import android.content.Context
import android.graphics.Bitmap
import com.cocauto.processor.ImageProcessor
import com.cocauto.processor.OCREngine
import com.cocauto.service.GeminiVisionService
import com.cocauto.utils.CoordinateManager
import com.cocauto.utils.GestureDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import org.opencv.core.Rect
import timber.log.Timber
import kotlin.coroutines.coroutineContext

class GameLogic(
    private val context: Context,
    private val gestureDispatcher: GestureDispatcher,
    private val onLog: (String) -> Unit
) {
    private var geminiService: GeminiVisionService? = null
    private val imageProcessor = ImageProcessor()
    private val ocrEngine = OCREngine(context)
    private val attackRecorder = AttackRecorder(context)

    var goldThreshold = 100_000
    var elixirThreshold = 100_000
    var attackDuration = 60
    var upgradeGoldTrigger = 5_000_000
    var upgradeElixirTrigger = 5_000_000
    var matchesBeforeUpgrade = 3
    var enableWallUpgrade = true
    var enableResourceFilter = true

    // Cờ trạng thái chính (Farm)
    @Volatile
    var isRunning = false

    // Cờ trạng thái Test (Mới thêm)
    @Volatile
    var isTesting = false

    private var gameWidth = 0
    private var gameHeight = 0
    private var selectedAttackScripts: List<String> = emptyList()
    private var currentScriptIndex = 0

    fun setApiKey(key: String) {
        if (key.isNotBlank()) geminiService = GeminiVisionService(key)
    }

    suspend fun initializeResolution(getScreenshot: suspend () -> Bitmap?): Boolean {
        var attempts = 0
        while (attempts < 5) {
            val screenshot = getScreenshot()
            if (screenshot != null && screenshot.width > 0 && screenshot.height > 0) {
                gameWidth = screenshot.width
                gameHeight = screenshot.height
                CoordinateManager.saveGameResolution(context, gameWidth, gameHeight)
                return true
            }
            attempts++
            delay(500)
        }
        return false
    }

    suspend fun mainLoop(getScreenshot: suspend () -> Bitmap?) {
        onLog("=== BOT BẮT ĐẦU ===")
        delay(1000)

        if (geminiService == null) {
            onLog("❌ Lỗi: Chưa nhập API Key!")
            return
        }

        val savedRes = CoordinateManager.getGameResolution(context)
        if (savedRes.x > 0) {
            gameWidth = savedRes.x
            gameHeight = savedRes.y
        } else {
            if (!initializeResolution(getScreenshot)) return
        }

        var matchesSinceCheck = 0

        while (isRunning && coroutineContext.isActive) {
            try {
                val screenshot = getScreenshot()
                if (screenshot == null) { delay(2000); continue }
                if (gameWidth != screenshot.width) {
                    gameWidth = screenshot.width
                    gameHeight = screenshot.height
                }

                if (enableWallUpgrade) {
                    onLog("🤖 AI Check nhà...")
                    val aiResult = geminiService?.analyzeScreenshot(screenshot)

                    if (aiResult != null && aiResult.type == "home") {
                        val playerRes = aiResult.resources
                        onLog("Kho: 🟡${formatK(playerRes.gold)} 🟣${formatK(playerRes.elixir)}")

                        if (playerRes.gold >= upgradeGoldTrigger || playerRes.elixir >= upgradeElixirTrigger) {
                            val useGold = playerRes.gold >= upgradeGoldTrigger
                            onLog("=> Dư tiền. Nâng tường...")
                            if (upgradeWallSmart(getScreenshot, useGold)) {
                                onLog("✅ Đã nâng!")
                            } else {
                                onLog("⚠️ Lỗi nâng. Farm tiếp...")
                                if (performFarming(getScreenshot)) matchesSinceCheck++
                            }
                            delay(2000)
                        } else {
                            onLog("=> Thiếu tiền. Farm tiếp...")
                            if (performFarming(getScreenshot)) matchesSinceCheck++
                        }
                    } else {
                        onLog("⚠️ AI: Không phải nhà chính")
                        delay(2000)
                    }
                } else {
                    onLog("Chế độ: CHỈ FARM")
                    if (performFarming(getScreenshot)) matchesSinceCheck++
                }
                if (isRunning) delay(3000)
            } catch (e: Exception) {
                onLog("Lỗi Main: ${e.message}")
                e.printStackTrace()
                delay(3000)
            }
        }
        onLog("Bot đã dừng.")
    }

    // --- LOGIC PHÁT LẠI (HỖ TRỢ CẢ CHẠY THẬT VÀ TEST) ---
    private suspend fun playGestures(gestures: List<SimplifiedGesture>) {
        if (gestures.isEmpty()) return

        val startTime = System.currentTimeMillis()
        var gestureIndex = 0

        while ((isRunning || isTesting) && gestureIndex < gestures.size) {
            val gesture = gestures[gestureIndex]
            val elapsedTime = System.currentTimeMillis() - startTime

            // --- ĐOẠN NÀY QUAN TRỌNG ---
            if (elapsedTime < gesture.startTimeMs) {
                val wait = gesture.startTimeMs - elapsedTime
                // Delay chính xác để khớp tốc độ người thật
                if (wait > 5) delay(wait)
            }
            // ---------------------------

            val x1 = gesture.startPoint.first.toFloat()
            val y1 = gesture.startPoint.second.toFloat()
            val x2 = gesture.endPoint.first.toFloat()
            val y2 = gesture.endPoint.second.toFloat()

            if (gesture.type == "tap") {
                gestureDispatcher.tap(x1, y1)
            } else {
                gestureDispatcher.swipe(x1, y1, x2, y2, gesture.durationMs)
            }
            gestureIndex++
        }
    }

    // --- HÀM TEST ĐỘC LẬP (KHÔNG DỰA VÀO isRunning) ---
    suspend fun testAttackScript(scriptPath: String, onLog: (String) -> Unit) {
        onLog("🎬 Test script: ${scriptPath.substringAfterLast("/")}")

        val recordingData = if (scriptPath.startsWith("assets/")) {
            attackRecorder.loadRecordingFromAssets(scriptPath.substringAfter("assets/"))
        } else {
            attackRecorder.loadRecording(scriptPath)
        }

        if (recordingData == null || recordingData.actions.isEmpty()) {
            onLog("❌ Lỗi: Script rỗng!")
            return
        }

        val gestures = attackRecorder.buildGestureSummary(recordingData.actions)
        if (gestures.isEmpty()) {
            onLog("⚠️ Không có thao tác nào để chạy.")
            return
        }

        // BẬT CỜ TEST
        isTesting = true

        try {
            onLog("▶️ Bắt đầu phát lại (${recordingData.metadata.durationMs/1000}s)...")
            playGestures(gestures)
            onLog("✅ Test hoàn tất.")
        } catch (e: Exception) {
            onLog("❌ Lỗi khi test: ${e.message}")
        } finally {
            // LUÔN TẮT CỜ TEST KHI XONG HOẶC LỖI
            isTesting = false
        }
    }

    private suspend fun performFarming(getScreenshot: suspend () -> Bitmap?): Boolean {
        if (!clickButton(CoordinateManager.KEY_BTN_ATTACK)) return false
        delay(2000)
        if (!clickButton(CoordinateManager.KEY_BTN_FIND_MATCH)) return false
        delay(1500)
        if (!clickButton(CoordinateManager.KEY_BTN_DEPLOY_ATTACK)) { }

        onLog("☁️ Tìm địch (3.5s)...")
        delay(3500)

        var searchCount = 0
        val maxSearch = 99
        var foundTarget = false

        while (isRunning && searchCount < maxSearch && coroutineContext.isActive) {
            searchCount++
            val screenshot = getScreenshot() ?: continue
            onLog("🤖 AI quét #$searchCount...")
            val aiResult = geminiService?.analyzeScreenshot(screenshot)

            if (aiResult != null && aiResult.type == "enemy") {
                val enemyRes = aiResult.resources
                val isGoldOk = enemyRes.gold >= goldThreshold
                val isElixirOk = enemyRes.elixir >= elixirThreshold

                if (isGoldOk && isElixirOk) {
                    onLog("⚔️ TẤN CÔNG: 🟡${formatK(enemyRes.gold)} 🟣${formatK(enemyRes.elixir)}")
                    foundTarget = true
                    break
                } else {
                    onLog("⏭️ Next: 🟡${formatK(enemyRes.gold)} 🟣${formatK(enemyRes.elixir)}")
                    if (!clickButton(CoordinateManager.KEY_BTN_NEXT)) return false
                    delay(3500)
                }
            } else {
                onLog("⚠️ AI chưa rõ. Thử lại...")
                delay(1000)
            }
        }

        if (foundTarget) {
            executeAttackSequence()
            return true
        } else {
            onLog("🏠 Không tìm thấy. Về nhà.")
            returnHome()
            return false
        }
    }

    private suspend fun executeAttackSequence() {
        val startTime = System.currentTimeMillis()
        val durationMs = attackDuration * 1000L
        onLog("🔥 BẮT ĐẦU TẤN CÔNG...")

        while (System.currentTimeMillis() - startTime < durationMs && isRunning && coroutineContext.isActive) {
            runOneScriptCycle()
            delay(500)
        }

        onLog("🏁 Kết thúc trận.")
        clickButton(CoordinateManager.KEY_BTN_END_BATTLE)
        delay(1500)
        clickButton(CoordinateManager.KEY_BTN_OK_RESULT)
        delay(4000)
        clickButton(CoordinateManager.KEY_BTN_RETURN_HOME)
        delay(3000)
    }

    private suspend fun runOneScriptCycle() {
        if (selectedAttackScripts.isEmpty()) return
        val scriptPath = selectedAttackScripts[currentScriptIndex % selectedAttackScripts.size]
        val recordingData = if (scriptPath.startsWith("assets/")) {
            attackRecorder.loadRecordingFromAssets(scriptPath.substringAfter("assets/"))
        } else {
            attackRecorder.loadRecording(scriptPath)
        }

        if (recordingData != null) {
            val gestures = attackRecorder.buildGestureSummary(recordingData.actions)
            playGestures(gestures)
        }
        currentScriptIndex = (currentScriptIndex + 1) % selectedAttackScripts.size
    }

    private suspend fun upgradeWallSmart(getScreenshot: suspend () -> Bitmap?, useGold: Boolean): Boolean {
        if (!clickButton(CoordinateManager.KEY_BTN_UPGRADE_MENU)) return false
        delay(1500)
        val wallFound = findWallInMenu(getScreenshot)
        if (!wallFound) { clickButton(CoordinateManager.KEY_BTN_RETURN_HOME); return false }
        delay(1500)
        val upgradeKey = if (useGold) CoordinateManager.KEY_BTN_UPGRADE_WALL_GOLD else CoordinateManager.KEY_BTN_UPGRADE_WALL_ELIXIR
        clickButton(upgradeKey)
        delay(1000)
        clickButton(CoordinateManager.KEY_BTN_CONFIRM_WALL_UPGRADE)
        return true
    }

    private suspend fun findWallInMenu(getScreenshot: suspend () -> Bitmap?): Boolean {
        val maxSwipes = 5
        var direction = "down"
        var swipeCount = 0
        var totalAttempts = 0
        val searchRegion = Rect((gameWidth*0.2).toInt(), (gameHeight*0.25).toInt(), (gameWidth*0.6).toInt(), (gameHeight*0.6).toInt())
        while (totalAttempts < 15 && isRunning) {
            totalAttempts++
            val ss = getScreenshot()
            if (ss != null) {
                val mat = imageProcessor.bitmapToMat(ss)
                val pt = ocrEngine.findTextInRegion(mat, "Wall", searchRegion)
                mat.release()
                if (pt != null) {
                    val gp = CoordinateManager.convertScreenToGame(context, pt.x.toFloat(), pt.y.toFloat())
                    gestureDispatcher.tap(gp.x.toFloat(), gp.y.toFloat())
                    return true
                }
            }
            swipeCount++
            if (swipeCount > maxSwipes) { direction = if(direction=="down") "up" else "down"; swipeCount=0 }
            performMenuSwipe(direction)
            delay(1000)
        }
        return false
    }

    private suspend fun performMenuSwipe(direction: String) {
        val cx = gameWidth / 2f
        val sy = if(direction=="down") (gameHeight*0.7).toFloat() else (gameHeight*0.3).toFloat()
        val ey = if(direction=="down") (gameHeight*0.3).toFloat() else (gameHeight*0.7).toFloat()
        gestureDispatcher.swipe(cx, sy, cx, ey, 500L)
    }

    private suspend fun clickButton(key: String): Boolean {
        val pt = CoordinateManager.getCoordinate(context, key)
        if (pt.x <= 0) {
            if (key == CoordinateManager.KEY_BTN_DEPLOY_ATTACK) return true
            onLog("⚠️ Chưa cài: ${CoordinateManager.getButtonDisplayName(key)}")
            return false
        }
        onLog("👆 Click '${CoordinateManager.getButtonDisplayName(key)}'")
        gestureDispatcher.tap(pt.x.toFloat(), pt.y.toFloat())
        return true
    }

    private suspend fun returnHome() {
        clickButton(CoordinateManager.KEY_BTN_END_BATTLE)
        delay(1000)
        clickButton(CoordinateManager.KEY_BTN_OK_RESULT)
        delay(3000)
        clickButton(CoordinateManager.KEY_BTN_RETURN_HOME)
    }

    private fun formatK(value: Int): String = if (value >= 1000) "${value / 1000}k" else "$value"
    fun setAttackScripts(scriptPaths: List<String>) { selectedAttackScripts = scriptPaths }
    fun release() { ocrEngine.release() }
}