package com.cocauto.utils

/**
 * Class đại diện cho một hành động trọn vẹn (Start -> End)
 * Thay đổi: Lưu cả tọa độ đầu và cuối + thời gian delay trước đó
 */
data class TouchAction(
    val type: String,                 // "CLICK" hoặc "SWIPE"
    val startX: Int, val startY: Int, // Tọa độ lúc chạm xuống
    val endX: Int, val endY: Int,     // Tọa độ lúc nhấc lên
    val duration: Long,               // Thời gian giữ tay (ms)
    val delayBefore: Long             // Thời gian nghỉ so với hành động trước (ms)
)