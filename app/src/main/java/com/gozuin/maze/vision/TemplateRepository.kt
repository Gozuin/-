package com.gozuin.maze.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.opencv.android.Utils
import org.opencv.core.Mat
import java.util.concurrent.ConcurrentHashMap

class TemplateRepository(private val context: Context) {
    private val bitmaps = ConcurrentHashMap<String, Bitmap>()
    private val mats = ConcurrentHashMap<String, Mat>()
    private val scaled = ConcurrentHashMap<String, Mat>()

    fun bitmap(name: String): Bitmap? = bitmaps.getOrPut(name) {
        context.assets.open("$name.jpg").use(BitmapFactory::decodeStream)
    } ?: error("模板读取失败: $name")

    fun mat(name: String): Mat = mats.getOrPut(name) {
        Mat().also { target ->
            Utils.bitmapToMat(bitmap(name), target)
        }
    }

    fun scaledMat(name: String, width: Int, height: Int): Mat {
        val key = "$name@${width}x$height"
        return scaled.getOrPut(key) {
            val source = mat(name)
            val resized = Mat()
            try {
                org.opencv.imgproc.Imgproc.resize(
                    source,
                    resized,
                    org.opencv.core.Size(width.toDouble(), height.toDouble()),
                    0.0,
                    0.0,
                    org.opencv.imgproc.Imgproc.INTER_AREA
                )
                Mat().also { gray ->
                    org.opencv.imgproc.Imgproc.cvtColor(
                        resized,
                        gray,
                        org.opencv.imgproc.Imgproc.COLOR_RGBA2GRAY
                    )
                }
            } finally {
                resized.release()
            }
        }
    }
}

