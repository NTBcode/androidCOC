package com.cocauto.processor

import android.graphics.Bitmap
import org.opencv.android.Utils
import org.opencv.core.*
import org.opencv.imgproc.Imgproc

class ImageProcessor {

    /**
     * XỬ LÝ CHỮ TRẮNG (Dùng để tìm chữ Wall)
     * Sử dụng Grayscale + Threshold để tách biệt hoàn toàn chữ trắng khỏi nền.
     */
    fun processWhiteText(roi: Mat): Mat {
        val gray = Mat()
        // 1. Chuyển sang ảnh xám
        Imgproc.cvtColor(roi, gray, Imgproc.COLOR_BGR2GRAY)

        // 2. Threshold mạnh: Chỉ giữ lại điểm ảnh rất sáng (> 200)
        val binary = Mat()
        Imgproc.threshold(gray, binary, 200.0, 255.0, Imgproc.THRESH_BINARY)

        // 3. Khử nhiễu
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(2.0, 2.0))
        Imgproc.morphologyEx(binary, binary, Imgproc.MORPH_OPEN, kernel)

        // 4. Đảo màu (Tesseract thích chữ đen trên nền trắng)
        Core.bitwise_not(binary, binary)

        gray.release()
        kernel.release()
        return binary
    }

    // --- CÁC HÀM TIỆN ÍCH ---
    fun cropROI(source: Mat, rect: Rect): Mat {
        val x = rect.x.coerceIn(0, source.cols())
        val y = rect.y.coerceIn(0, source.rows())
        val w = rect.width.coerceAtMost(source.cols() - x)
        val h = rect.height.coerceAtMost(source.rows() - y)
        if (w <= 0 || h <= 0) return Mat()
        return Mat(source, Rect(x, y, w, h))
    }

    fun bitmapToMat(bitmap: Bitmap): Mat {
        val mat = Mat()
        Utils.bitmapToMat(bitmap, mat)
        Imgproc.cvtColor(mat, mat, Imgproc.COLOR_RGBA2BGR)
        return mat
    }

    fun matToBitmap(mat: Mat): Bitmap {
        val bitmap = Bitmap.createBitmap(mat.cols(), mat.rows(), Bitmap.Config.ARGB_8888)
        Utils.matToBitmap(mat, bitmap)
        return bitmap
    }
}