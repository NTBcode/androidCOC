package com.cocauto.utils

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Point
import android.os.Build
import android.util.DisplayMetrics
import android.view.WindowManager
import timber.log.Timber

object CoordinateManager {
    private const val PREF_NAME = "coc_coordinates"

    // Key cho các nút
    const val KEY_BTN_ATTACK = "btn_attack"
    const val KEY_BTN_FIND_MATCH = "btn_find_match"
    const val KEY_BTN_DEPLOY_ATTACK = "btn_deploy"
    const val KEY_BTN_NEXT = "btn_next"
    const val KEY_BTN_END_BATTLE = "btn_end_battle"
    const val KEY_BTN_OK_RESULT = "btn_ok_result"
    const val KEY_BTN_RETURN_HOME = "btn_return_home"
    const val KEY_BTN_UPGRADE_MENU = "btn_upgrade_menu"
    const val KEY_BTN_UPGRADE_WALL_GOLD = "btn_upgrade_wall_gold"
    const val KEY_BTN_UPGRADE_WALL_ELIXIR = "btn_upgrade_wall_elixir"
    const val KEY_BTN_CONFIRM_WALL_UPGRADE = "btn_confirm_wall_upgrade"

    private const val KEY_GAME_WIDTH = "game_width"
    private const val KEY_GAME_HEIGHT = "game_height"
    private const val KEY_DEFAULTS_INITIALIZED = "defaults_initialized"

    // TỌA ĐỘ MẶC ĐỊNH (Từ log của bạn)
    private val DEFAULT_COORDINATES = mapOf(
        KEY_BTN_ATTACK to Point(198, 965),
        KEY_BTN_FIND_MATCH to Point(395, 830),
        KEY_BTN_DEPLOY_ATTACK to Point(1940, 991),
        KEY_BTN_NEXT to Point(2151, 774),
        KEY_BTN_END_BATTLE to Point(222, 827),
        KEY_BTN_OK_RESULT to Point(1417, 688),
        KEY_BTN_RETURN_HOME to Point(1204, 927),
        KEY_BTN_UPGRADE_MENU to Point(1138, 76),
        KEY_BTN_UPGRADE_WALL_GOLD to Point(1421, 908),
        KEY_BTN_UPGRADE_WALL_ELIXIR to Point(1628, 829),
        KEY_BTN_CONFIRM_WALL_UPGRADE to Point(1561, 962)
    )

    private fun getPrefs(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
    }

    /**
     * Khởi tạo tọa độ mặc định nếu chưa có
     * Gọi hàm này khi App khởi động lần đầu
     */
    fun initializeDefaultCoordinates(context: Context) {
        val prefs = getPrefs(context)
        val isInitialized = prefs.getBoolean(KEY_DEFAULTS_INITIALIZED, false)

        if (!isInitialized) {
            Timber.d("╔════════════════════════════════════════════╗")
            Timber.d("║  🎯 INITIALIZING DEFAULT COORDINATES       ║")
            Timber.d("╚════════════════════════════════════════════╝")

            val editor = prefs.edit()

            // Lưu tất cả tọa độ mặc định
            DEFAULT_COORDINATES.forEach { (key, point) ->
                editor.putInt("${key}_x", point.x)
                editor.putInt("${key}_y", point.y)
                Timber.d("✅ ${getButtonDisplayName(key)}: (${point.x}, ${point.y})")
            }

            // Đánh dấu đã khởi tạo
            editor.putBoolean(KEY_DEFAULTS_INITIALIZED, true)
            editor.apply()

            Timber.d("╔════════════════════════════════════════════╗")
            Timber.d("║  ✅ DEFAULT COORDINATES INITIALIZED        ║")
            Timber.d("╚════════════════════════════════════════════╝")
        } else {
            Timber.d("ℹ️ Default coordinates already initialized")
        }
    }

    /**
     * Kiểm tra xem nút đã được config bởi user chưa
     */
    fun isUserConfigured(context: Context, key: String): Boolean {
        val prefs = getPrefs(context)
        return prefs.contains("${key}_x") &&
                prefs.getInt("${key}_x", 0) != DEFAULT_COORDINATES[key]?.x
    }

    /**
     * Reset về tọa độ mặc định
     */
    fun resetToDefault(context: Context, key: String) {
        val defaultPoint = DEFAULT_COORDINATES[key] ?: return
        saveCoordinate(context, key, defaultPoint.x, defaultPoint.y)
        Timber.d("🔄 Reset ${getButtonDisplayName(key)} to default: (${defaultPoint.x}, ${defaultPoint.y})")
    }

    /**
     * Reset TẤT CẢ về tọa độ mặc định
     */
    fun resetAllToDefault(context: Context) {
        Timber.d("╔════════════════════════════════════════════╗")
        Timber.d("║  🔄 RESETTING ALL TO DEFAULT               ║")
        Timber.d("╚════════════════════════════════════════════╝")

        DEFAULT_COORDINATES.forEach { (key, point) ->
            saveCoordinate(context, key, point.x, point.y)
        }

        Timber.d("✅ All coordinates reset to default")
    }

    fun getButtonDisplayName(key: String): String {
        return when (key) {
            KEY_BTN_ATTACK -> "Nút Tấn công"
            KEY_BTN_FIND_MATCH -> "Nút Tìm trận"
            KEY_BTN_DEPLOY_ATTACK -> "Nút Xác nhận tấn công"
            KEY_BTN_NEXT -> "Nút Next"
            KEY_BTN_END_BATTLE -> "Nút End Battle"
            KEY_BTN_OK_RESULT -> "Nút OK"
            KEY_BTN_RETURN_HOME -> "Nút Về nhà"
            KEY_BTN_UPGRADE_MENU -> "Nút Upgrade Menu"
            KEY_BTN_UPGRADE_WALL_GOLD -> "Nút Nâng tường (Vàng)"
            KEY_BTN_UPGRADE_WALL_ELIXIR -> "Nút Nâng tường (Dầu)"
            KEY_BTN_CONFIRM_WALL_UPGRADE -> "Nút Xác nhận nâng tường"
            else -> key
        }
    }

    fun getRealScreenSize(context: Context): Point {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            return Point(bounds.width(), bounds.height())
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(metrics)
            return Point(metrics.widthPixels, metrics.heightPixels)
        }
    }

    fun saveGameResolution(context: Context, width: Int, height: Int) {
        getPrefs(context).edit()
            .putInt(KEY_GAME_WIDTH, width)
            .putInt(KEY_GAME_HEIGHT, height)
            .apply()

        Timber.d("╔════════════════════════════════════════════╗")
        Timber.d("║  GAME RESOLUTION SAVED                     ║")
        Timber.d("╠════════════════════════════════════════════╣")
        Timber.d("║  Width:  ${width}px")
        Timber.d("║  Height: ${height}px")
        Timber.d("╚════════════════════════════════════════════╝")
    }

    fun getGameResolution(context: Context): Point {
        val prefs = getPrefs(context)
        return Point(prefs.getInt(KEY_GAME_WIDTH, 0), prefs.getInt(KEY_GAME_HEIGHT, 0))
    }

    fun convertScreenToGame(context: Context, screenX: Float, screenY: Float): Point {
        val realScreen = getRealScreenSize(context)
        val gameRes = getGameResolution(context)
        if (gameRes.x == 0 || gameRes.y == 0) return Point(screenX.toInt(), screenY.toInt())
        val relativeX = screenX / realScreen.x
        val relativeY = screenY / realScreen.y
        val gameX = (relativeX * gameRes.x).toInt()
        val gameY = (relativeY * gameRes.y).toInt()
        return Point(gameX, gameY)
    }

    fun getCoordinateForGesture(context: Context, key: String): Point {
        val prefs = getPrefs(context)
        val gameX = prefs.getInt("${key}_x", 0)
        val gameY = prefs.getInt("${key}_y", 0)
        if (gameX == 0 && gameY == 0) return Point(0, 0)
        val realScreen = getRealScreenSize(context)
        val gameRes = getGameResolution(context)
        if (gameRes.x == 0) return Point(gameX, gameY)
        val relativeX = gameX.toFloat() / gameRes.x
        val relativeY = gameY.toFloat() / gameRes.y
        val screenX = (relativeX * realScreen.x).toInt()
        val screenY = (relativeY * realScreen.y).toInt()
        return Point(screenX, screenY)
    }

    fun saveCoordinate(context: Context, key: String, gameX: Int, gameY: Int) {
        getPrefs(context).edit()
            .putInt("${key}_x", gameX)
            .putInt("${key}_y", gameY)
            .apply()

        val buttonName = getButtonDisplayName(key)
        val realScreen = getRealScreenSize(context)
        val gameRes = getGameResolution(context)

        val relativeX = gameX.toFloat() / gameRes.x
        val relativeY = gameY.toFloat() / gameRes.y
        val screenX = (relativeX * realScreen.x).toInt()
        val screenY = (relativeY * realScreen.y).toInt()

        // Kiểm tra xem có phải tọa độ mặc định không
        val isDefault = DEFAULT_COORDINATES[key]?.let { it.x == gameX && it.y == gameY } ?: false
        val configType = if (isDefault) "DEFAULT" else "USER CONFIG"

        Timber.d("╔════════════════════════════════════════════╗")
        Timber.d("║  ✅ COORDINATE SAVED ($configType)        ")
        Timber.d("╠════════════════════════════════════════════╣")
        Timber.d("║  Button: $buttonName")
        Timber.d("║  Key: $key")
        Timber.d("╠════════════════════════════════════════════╣")
        Timber.d("║  GAME COORDINATES (Saved):                 ║")
        Timber.d("║    X: $gameX")
        Timber.d("║    Y: $gameY")
        Timber.d("╠════════════════════════════════════════════╣")
        Timber.d("║  SCREEN COORDINATES (Runtime):             ║")
        Timber.d("║    X: $screenX")
        Timber.d("║    Y: $screenY")
        Timber.d("╠════════════════════════════════════════════╣")
        Timber.d("║  RESOLUTION:                               ║")
        Timber.d("║    Game:   ${gameRes.x} x ${gameRes.y}")
        Timber.d("║    Screen: ${realScreen.x} x ${realScreen.y}")
        Timber.d("╚════════════════════════════════════════════╝")
    }

    fun getCoordinate(context: Context, key: String): Point {
        val prefs = getPrefs(context)
        val x = prefs.getInt("${key}_x", 0)
        val y = prefs.getInt("${key}_y", 0)

        // Nếu chưa có tọa độ, trả về tọa độ mặc định
        if (x == 0 && y == 0) {
            return DEFAULT_COORDINATES[key] ?: Point(0, 0)
        }

        return Point(x, y)
    }

    fun logAllSavedCoordinates(context: Context): String {
        val sb = StringBuilder()
        sb.append("--- TRẠNG THÁI CÁC NÚT ---\n")

        val allKeys = listOf(
            KEY_BTN_ATTACK,
            KEY_BTN_FIND_MATCH,
            KEY_BTN_DEPLOY_ATTACK,
            KEY_BTN_NEXT,
            KEY_BTN_END_BATTLE,
            KEY_BTN_OK_RESULT,
            KEY_BTN_RETURN_HOME,
            KEY_BTN_UPGRADE_MENU,
            KEY_BTN_UPGRADE_WALL_GOLD,
            KEY_BTN_UPGRADE_WALL_ELIXIR,
            KEY_BTN_CONFIRM_WALL_UPGRADE
        )

        Timber.d("╔════════════════════════════════════════════════════════════╗")
        Timber.d("║  📊 ALL SAVED COORDINATES SUMMARY                          ║")
        Timber.d("╠════════════════════════════════════════════════════════════╣")

        for (key in allKeys) {
            val p = getCoordinate(context, key)
            val isUserConfig = isUserConfigured(context, key)
            val configType = if (isUserConfig) "[USER]" else "[DEFAULT]"
            val status = if (p.x > 0) "✅" else "❌"
            val buttonName = getButtonDisplayName(key)

            sb.append("$status $configType: $buttonName\n")

            if (p.x > 0) {
                Timber.d("║  $status ${configType.padEnd(10)} ${buttonName.padEnd(25)} │ (${"${p.x}, ${p.y}".padEnd(12)}) ║")
            } else {
                Timber.d("║  ❌ [MISSING]  ${buttonName.padEnd(25)} │ (Not saved)  ║")
            }
        }

        Timber.d("╚════════════════════════════════════════════════════════════╝")

        return sb.toString()
    }
}