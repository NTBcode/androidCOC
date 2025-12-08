package com.cocauto.service

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.view.accessibility.AccessibilityEvent
import com.cocauto.logic.GameLogic
import com.cocauto.utils.GestureDispatcher
import com.cocauto.utils.SettingsManager
import kotlinx.coroutines.*
import timber.log.Timber

class AutoService : AccessibilityService() {

    private lateinit var gestureDispatcher: GestureDispatcher
    private var gameLogic: GameLogic? = null

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var botJob: Job? = null
    private var currentLogCallback: ((String) -> Unit)? = null

    private var savedApiKey = ""
    private var savedGoldThreshold = 100_000
    private var savedElixirThreshold = 100_000
    private var savedAttackDuration = 60
    private var savedUpgradeGoldTrigger = 5_000_000
    private var savedUpgradeElixirTrigger = 5_000_000
    private var savedMatchesBeforeUpgrade = 3
    private var savedEnableWallUpgrade = true
    private var savedEnableResourceFilter = true
    private var savedEnableLoopAttack = true // MỚI
    private var savedAttackScripts: List<String> = emptyList()

    companion object {
        @Volatile
        private var instance: AutoService? = null
        fun getInstance(): AutoService? = instance
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        try {
            instance = this
            gestureDispatcher = GestureDispatcher(this)
            Timber.d("AutoService connected")
        } catch (e: Exception) { Timber.e(e) }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() { stopBot { } }

    suspend fun calibrateResolutionSync(getScreenshot: suspend () -> Bitmap?): Boolean {
        ensureGameLogicCreated()
        return gameLogic?.initializeResolution(getScreenshot) ?: false
    }

    fun performPassThroughTap(x: Float, y: Float) {
        if (::gestureDispatcher.isInitialized) {
            gestureDispatcher.tapScreenDirect(x, y)
        }
    }

    fun performPassThroughSwipe(x1: Float, y1: Float, x2: Float, y2: Float, duration: Long) {
        if (::gestureDispatcher.isInitialized) {
            gestureDispatcher.swipeScreenDirect(x1, y1, x2, y2, duration)
        }
    }

    fun startBot(onLog: (String) -> Unit, getScreenshot: suspend () -> Bitmap?) {
        if (botJob?.isActive == true) botJob?.cancel()

        currentLogCallback = onLog
        ensureGameLogicCreated()
        reloadSettings()
        applySavedSettingsToLogic()

        gameLogic?.isRunning = true

        botJob = serviceScope.launch {
            try {
                gameLogic?.mainLoop(getScreenshot)
            } catch (e: CancellationException) {
                currentLogCallback?.invoke("⏹️ Đã dừng")
            } catch (e: Exception) {
                Timber.e(e, "Bot error")
                currentLogCallback?.invoke("❌ Lỗi: ${e.message}")
            }
        }
        onLog("▶️ Bot đã khởi động")
    }

    fun stopBot(onLog: (String) -> Unit) {
        gameLogic?.isRunning = false
        gameLogic?.isTesting = false

        if (botJob?.isActive == true) botJob?.cancel()
        botJob = null
    }

    fun testAttackScript(scriptPath: String, onLog: (String) -> Unit) {
        ensureGameLogicCreated()
        applySavedSettingsToLogic()

        serviceScope.launch {
            try { gameLogic?.testAttackScript(scriptPath, onLog) }
            catch (e: Exception) { onLog("❌ Lỗi test: ${e.message}") }
        }
    }

    fun updateSettings(
        apiKey: String,
        goldThreshold: Int,
        elixirThreshold: Int,
        attackDuration: Int,
        upgradeGoldTrigger: Int,
        upgradeElixirTrigger: Int,
        matchesBeforeUpgrade: Int,
        enableWallUpgrade: Boolean,
        enableResourceFilter: Boolean,
        enableLoopAttack: Boolean // MỚI
    ) {
        this.savedApiKey = apiKey
        this.savedGoldThreshold = goldThreshold
        this.savedElixirThreshold = elixirThreshold
        this.savedAttackDuration = attackDuration
        this.savedUpgradeGoldTrigger = upgradeGoldTrigger
        this.savedUpgradeElixirTrigger = upgradeElixirTrigger
        this.savedMatchesBeforeUpgrade = matchesBeforeUpgrade
        this.savedEnableWallUpgrade = enableWallUpgrade
        this.savedEnableResourceFilter = enableResourceFilter
        this.savedEnableLoopAttack = enableLoopAttack

        if (gameLogic != null) applySavedSettingsToLogic()
    }

    fun reloadSettings() {
        val s = SettingsManager.loadSettings(this)
        updateSettings(
            s.apiKey,
            s.goldThreshold,
            s.elixirThreshold,
            s.attackDuration,
            s.upgradeGold,
            s.upgradeElixir,
            s.matchesBeforeUpgrade,
            s.enableWall,
            true,
            s.enableLoopAttack // MỚI
        )
    }

    fun updateAttackScripts(scriptPaths: List<String>) {
        this.savedAttackScripts = scriptPaths
        gameLogic?.setAttackScripts(scriptPaths)
    }

    private fun ensureGameLogicCreated() {
        if (gameLogic == null) {
            gameLogic = GameLogic(this, gestureDispatcher) { msg ->
                currentLogCallback?.invoke(msg) ?: Timber.i("BotLog: $msg")
            }
        }
    }

    private fun applySavedSettingsToLogic() {
        gameLogic?.apply {
            setApiKey(savedApiKey)
            goldThreshold = savedGoldThreshold
            elixirThreshold = savedElixirThreshold
            attackDuration = savedAttackDuration
            upgradeGoldTrigger = savedUpgradeGoldTrigger
            upgradeElixirTrigger = savedUpgradeElixirTrigger
            matchesBeforeUpgrade = savedMatchesBeforeUpgrade
            enableWallUpgrade = savedEnableWallUpgrade
            enableResourceFilter = savedEnableResourceFilter
            enableLoopAttack = savedEnableLoopAttack // MỚI
            setAttackScripts(savedAttackScripts)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        gameLogic?.isRunning = false
        gameLogic?.isTesting = false
        botJob?.cancel()
        serviceScope.cancel()
        gameLogic?.release()
        instance = null
        Timber.d("AutoService destroyed")
    }

    fun stopScript() {
        gameLogic?.isRunning = false
        gameLogic?.isTesting = false
        botJob?.cancel()
        Timber.d("Bot đã được dừng thủ công")
    }
}