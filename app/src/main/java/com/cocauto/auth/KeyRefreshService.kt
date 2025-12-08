package com.cocauto.auth

import android.content.Context
import kotlinx.coroutines.*
import timber.log.Timber

object KeyRefreshService {

    private const val REFRESH_INTERVAL = 5 * 60 * 1000L // 5 phút
    private var refreshJob: Job? = null
    private var onKeyExpired: (() -> Unit)? = null

    /**
     * Bắt đầu kiểm tra key định kỳ
     */
    fun startRefreshLoop(context: Context, key: String, onExpired: () -> Unit) {
        onKeyExpired = onExpired

        // Hủy job cũ nếu có
        stopRefreshLoop()

        refreshJob = CoroutineScope(Dispatchers.Default).launch {
            while (isActive) {
                try {
                    delay(REFRESH_INTERVAL)

                    val result = KeyValidator.validateKey(context, key)

                    if (!result.success) {
                        // Kiểm tra xem có phải lỗi mạng tạm thời không
                        val isNetworkError = result.message.contains("timeout", ignoreCase = true) ||
                                result.message.contains("kết nối", ignoreCase = true) ||
                                result.message.contains("connection", ignoreCase = true)

                        if (!isNetworkError) {
                            // Key thực sự không hợp lệ, dừng app
                            Timber.w("Key expired or invalid: ${result.message}")
                            withContext(Dispatchers.Main) {
                                onKeyExpired?.invoke()
                            }
                            break
                        } else {
                            // Lỗi mạng, thử lại lần sau
                            Timber.d("Network error during key check, will retry")
                        }
                    } else {
                        Timber.d("Key still valid")
                    }

                } catch (e: CancellationException) {
                    break
                } catch (e: Exception) {
                    Timber.e(e, "Error during key refresh")
                }
            }
        }
    }

    /**
     * Dừng kiểm tra key
     */
    fun stopRefreshLoop() {
        refreshJob?.cancel()
        refreshJob = null
    }
}