package com.cocauto

import android.content.ComponentName
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.cocauto.auth.*
import com.cocauto.service.AutoService
import com.cocauto.service.FloatingControlService
import com.cocauto.service.GeminiVisionService
import com.cocauto.utils.SettingsManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

class MainActivity : AppCompatActivity() {

    private lateinit var etApiKey: EditText
    private lateinit var btnCheck: Button
    private lateinit var tvStatus: TextView
    private lateinit var btnStart: Button
    private lateinit var btnStop: Button

    private var isKeyValidated = false

    private val overlayLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        updateButtonState()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (BuildConfig.DEBUG) Timber.plant(Timber.DebugTree())

        // ⭐ KIỂM TRA KEY TRƯỚC KHI VÀO APP
        checkLicenseKey()
    }

    /**
     * Kiểm tra license key trước khi cho vào app
     */
    private fun checkLicenseKey() {
        val savedKey = KeyStorage.getKey(this)

        if (savedKey.isEmpty()) {
            // Chưa có key, hiển thị dialog nhập key
            showKeyAuthDialog()
        } else {
            // Đã có key, kiểm tra tính hợp lệ
            validateSavedKey(savedKey)
        }
    }

    /**
     * Hiển thị dialog nhập key
     */
    private fun showKeyAuthDialog() {
        val dialog = KeyAuthDialog(
            context = this,
            onKeyValidated = { key, expiredAt ->
                isKeyValidated = true
                KeyStorage.saveKey(this, key, expiredAt)

                // Bắt đầu kiểm tra key định kỳ
                KeyRefreshService.startRefreshLoop(this, key) {
                    handleKeyExpired()
                }

                // Khởi tạo giao diện chính
                initMainUI()
            },
            onCancel = {
                // Người dùng hủy, thoát app
                Toast.makeText(this, "Cần key để sử dụng ứng dụng!", Toast.LENGTH_LONG).show()
                finish()
            }
        )
        dialog.show()
    }

    /**
     * Kiểm tra key đã lưu
     */
    private fun validateSavedKey(key: String) {
        CoroutineScope(Dispatchers.Main).launch {
            val result = withContext(Dispatchers.IO) {
                KeyValidator.validateKey(this@MainActivity, key)
            }

            if (result.success) {
                isKeyValidated = true

                // Bắt đầu kiểm tra key định kỳ
                KeyRefreshService.startRefreshLoop(this@MainActivity, key) {
                    handleKeyExpired()
                }

                // Khởi tạo giao diện chính
                initMainUI()
            } else {
                // Key không hợp lệ, xóa và yêu cầu nhập lại
                KeyStorage.clearKey(this@MainActivity)

                AlertDialog.Builder(this@MainActivity)
                    .setTitle("Key không hợp lệ")
                    .setMessage(result.message)
                    .setCancelable(false)
                    .setPositiveButton("Nhập lại") { _, _ ->
                        showKeyAuthDialog()
                    }
                    .setNegativeButton("Thoát") { _, _ ->
                        finish()
                    }
                    .show()
            }
        }
    }

    /**
     * Xử lý khi key hết hạn
     */
    private fun handleKeyExpired() {
        runOnUiThread {
            // Dừng tất cả service
            try {
                AutoService.getInstance()?.stopBot { }
                stopService(Intent(this, FloatingControlService::class.java))
            } catch (e: Exception) {
                Timber.e(e, "Error stopping services")
            }

            // Xóa key
            KeyStorage.clearKey(this)

            // Hiển thị thông báo
            AlertDialog.Builder(this)
                .setTitle("Key hết hạn")
                .setMessage("Key đã hết hạn hoặc không hợp lệ. Ứng dụng sẽ đóng.")
                .setCancelable(false)
                .setPositiveButton("OK") { _, _ ->
                    finish()
                }
                .show()
        }
    }

    /**
     * Khởi tạo giao diện chính sau khi key hợp lệ
     */
    private fun initMainUI() {
        setContentView(R.layout.activity_main)

        etApiKey = findViewById(R.id.etApiKeyMain)
        btnCheck = findViewById(R.id.btnCheckApi)
        tvStatus = findViewById(R.id.tvApiStatus)
        btnStart = findViewById(R.id.btnStartApp)
        btnStop = findViewById(R.id.btnStopService)

        val settings = SettingsManager.loadSettings(this)
        val savedApiKey = settings.apiKey

        if (savedApiKey.isNotEmpty()) {
            etApiKey.setText(savedApiKey)
            checkApiKey(savedApiKey, isAutoCheck = true)
        }

        btnCheck.setOnClickListener {
            val key = etApiKey.text.toString().trim()
            if (key.isEmpty()) {
                Toast.makeText(this, "Vui lòng nhập API Key!", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            checkApiKey(key, isAutoCheck = false)
        }

        btnStart.setOnClickListener {
            if (checkAllPermissions()) {
                startBotProcess()
            }
        }

        btnStop.setOnClickListener {
            val intent = Intent(this, FloatingControlService::class.java)
            stopService(intent)

            try {
                AutoService.getInstance()?.stopScript()
            } catch (e: Exception) {
                Timber.e(e, "Error stopping AutoService")
            }

            Toast.makeText(this, "Đã tắt Menu & Dừng Bot!", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onResume() {
        super.onResume()
        if (isKeyValidated && ::btnStart.isInitialized && btnStart.visibility == View.VISIBLE) {
            updateButtonState()
        }
    }

    private fun checkApiKey(key: String, isAutoCheck: Boolean) {
        if (!isAutoCheck) {
            tvStatus.text = "⏳ Đang kiểm tra..."
            tvStatus.setTextColor(Color.DKGRAY)
            btnCheck.isEnabled = false
        }
        btnStart.visibility = View.GONE

        CoroutineScope(Dispatchers.IO).launch {
            val service = GeminiVisionService(key)
            val isValid = service.testApiKey()

            withContext(Dispatchers.Main) {
                btnCheck.isEnabled = true

                if (isValid) {
                    tvStatus.text = "✅ API Key hợp lệ! (${GeminiVisionService.workingModelName})"
                    tvStatus.setTextColor(Color.parseColor("#4CAF50"))

                    if (!isAutoCheck) {
                        SettingsManager.saveApiKey(this@MainActivity, key)
                        Toast.makeText(this@MainActivity, "Đã lưu API Key", Toast.LENGTH_SHORT).show()
                    }
                    btnStart.visibility = View.VISIBLE
                    updateButtonState()
                } else {
                    if (isAutoCheck) {
                        tvStatus.text = "⚠️ Key cũ lỗi. Vui lòng kiểm tra lại."
                        tvStatus.setTextColor(Color.RED)
                    } else {
                        tvStatus.text = "❌ API Key sai hoặc lỗi mạng!"
                        tvStatus.setTextColor(Color.RED)
                    }
                    btnStart.visibility = View.GONE
                }
            }
        }
    }

    private fun updateButtonState() {
        if (checkAllPermissions()) {
            btnStart.text = "🚀 MỞ GAME & BẬT BOT"
            btnStart.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#4CAF50"))
        } else {
            btnStart.text = "⚠️ CẤP QUYỀN & KHỞI ĐỘNG"
            btnStart.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#FF9800"))
        }
    }

    private fun checkAllPermissions(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            showOverlayDialog()
            return false
        }
        if (!isAccessibilityServiceEnabled()) {
            showAccessibilityDialog()
            return false
        }
        return true
    }

    private fun startBotProcess() {
        val packageName = "com.supercell.clashofclans"
        try {
            val intent = packageManager.getLaunchIntentForPackage(packageName)
            if (intent != null) {
                startActivity(intent)
                Toast.makeText(this, "Đang mở Clash of Clans...", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Không tìm thấy game!", Toast.LENGTH_LONG).show()
            }
        } catch (e: Exception) {
            Toast.makeText(this, "Lỗi mở game: ${e.message}", Toast.LENGTH_SHORT).show()
        }

        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            val serviceIntent = Intent(this, FloatingControlService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }
        }, 1000)
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        val expectedComponentName = ComponentName(this, AutoService::class.java)
        val enabledServicesSetting = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        val colonSplitter = TextUtils.SimpleStringSplitter(':')
        colonSplitter.setString(enabledServicesSetting)
        while (colonSplitter.hasNext()) {
            val componentNameString = colonSplitter.next()
            val enabledComponent = ComponentName.unflattenFromString(componentNameString)
            if (enabledComponent != null && enabledComponent == expectedComponentName) return true
        }
        return false
    }

    private fun showOverlayDialog() {
        AlertDialog.Builder(this)
            .setTitle("Cần quyền hiển thị")
            .setMessage("Bot cần hiển thị trên ứng dụng khác.")
            .setPositiveButton("Cấp quyền") { _, _ ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
                    overlayLauncher.launch(intent)
                }
            }
            .setNegativeButton("Hủy", null).show()
    }

    private fun showAccessibilityDialog() {
        AlertDialog.Builder(this)
            .setTitle("Cần quyền Trợ năng")
            .setMessage("Vui lòng tìm 'COC Auto Bot' và BẬT lên.")
            .setPositiveButton("Đi tới Cài đặt") { _, _ ->
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            .setNegativeButton("Hủy", null).show()
    }

    override fun onDestroy() {
        super.onDestroy()
        KeyRefreshService.stopRefreshLoop()
    }
}