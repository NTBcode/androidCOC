package com.cocauto.auth

import android.content.Context
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import timber.log.Timber
import java.util.concurrent.TimeUnit

object KeyValidator {

    private const val UUID_API_URL = "https://uploadqr.app/api/uuid.php"
    private const val KEY_API_URL = "https://cazy.store/api/key?key="

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    /**
     * Lấy Android ID thay vì MachineGuid
     */
    fun getDeviceId(context: Context): String {
        return try {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: ""
        } catch (e: Exception) {
            Timber.e(e, "Failed to get Android ID")
            ""
        }
    }

    /**
     * Kiểm tra key hợp lệ
     */
    suspend fun validateKey(context: Context, key: String): KeyValidationResult = withContext(Dispatchers.IO) {
        try {
            // Bước 1: Lấy Device ID
            val deviceId = getDeviceId(context)
            if (deviceId.isEmpty()) {
                return@withContext KeyValidationResult(
                    success = false,
                    message = "Không thể xác định thông tin thiết bị",
                    expiredAt = null
                )
            }

            // Bước 2: Gọi UUID API
            val uuidUrl = "$UUID_API_URL?key=$key&machineguid=$deviceId"
            val uuidRequest = Request.Builder().url(uuidUrl).build()

            val uuidResponse = client.newCall(uuidRequest).execute()
            val uuidBody = uuidResponse.body?.string() ?: ""
            val uuidJson = JSONObject(uuidBody)

            val uuidStatus = uuidJson.optString("status", "")
            val uuidMsg = uuidJson.optString("msg", "")

            // Kiểm tra response từ UUID API
            if (uuidMsg != "done") {
                return@withContext KeyValidationResult(
                    success = false,
                    message = "Key sai, mua key tại: Cazy.Store",
                    expiredAt = null
                )
            }

            if (uuidStatus !in listOf("error", "success")) {
                return@withContext KeyValidationResult(
                    success = false,
                    message = "Key sai, mua key tại: Cazy.Store",
                    expiredAt = null
                )
            }

            // Bước 3: Kiểm tra key với API chính
            val keyRequest = Request.Builder().url("$KEY_API_URL$key").build()
            val keyResponse = client.newCall(keyRequest).execute()
            val keyBody = keyResponse.body?.string() ?: ""
            val keyJson = JSONObject(keyBody)

            if (!keyJson.optBoolean("success", false)) {
                return@withContext KeyValidationResult(
                    success = false,
                    message = keyJson.optString("message", "Key Sai, Mua Key Tại: Cazy.Store"),
                    expiredAt = null
                )
            }

            val dataJson = keyJson.optJSONObject("data")
            val status = dataJson?.optString("status", "") ?: ""
            val expiredAt = dataJson?.optString("expired_at", "") ?: ""
            val apiDeviceId = dataJson?.optString("machineguid", "")?.trim() ?: ""

            // Kiểm tra Device ID phải khớp
            if (apiDeviceId.isEmpty()) {
                return@withContext KeyValidationResult(
                    success = false,
                    message = "Key không hợp lệ!",
                    expiredAt = expiredAt
                )
            }

            if (apiDeviceId != deviceId) {
                return@withContext KeyValidationResult(
                    success = false,
                    message = "1 Key chỉ dùng cho 1 thiết bị!",
                    expiredAt = expiredAt
                )
            }

            // Kiểm tra trạng thái key
            return@withContext when (status) {
                "conhan" -> KeyValidationResult(
                    success = true,
                    message = "Key còn hạn",
                    expiredAt = expiredAt
                )
                "hethan" -> KeyValidationResult(
                    success = false,
                    message = "Key đã hết hạn",
                    expiredAt = expiredAt
                )
                else -> KeyValidationResult(
                    success = false,
                    message = "Key không hợp lệ",
                    expiredAt = expiredAt
                )
            }

        } catch (e: java.net.SocketTimeoutException) {
            return@withContext KeyValidationResult(
                success = false,
                message = "Kết nối timeout. Vui lòng thử lại!",
                expiredAt = null
            )
        } catch (e: java.net.UnknownHostException) {
            return@withContext KeyValidationResult(
                success = false,
                message = "Không thể kết nối tới server. Kiểm tra mạng!",
                expiredAt = null
            )
        } catch (e: Exception) {
            Timber.e(e, "Key validation error")
            return@withContext KeyValidationResult(
                success = false,
                message = "Lỗi khi kiểm tra key: ${e.message}",
                expiredAt = null
            )
        }
    }
}

data class KeyValidationResult(
    val success: Boolean,
    val message: String,
    val expiredAt: String?
)