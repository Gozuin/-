package com.gozuin.maze.vision

import android.content.Context
import android.graphics.Bitmap
import com.gozuin.maze.domain.CardMatch
import org.json.JSONObject
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import kotlin.math.sqrt

class CardEmbeddingModel private constructor(context: Context) {
    private val interpreter: Interpreter
    private val labels: List<String>
    private val vectors: List<FloatArray>

    init {
        val descriptor = context.assets.openFd(MODEL_ASSET)
        val mapped = FileInputStream(descriptor.fileDescriptor).channel.use { channel ->
            channel.map(
                FileChannel.MapMode.READ_ONLY,
                descriptor.startOffset,
                descriptor.declaredLength
            )
        }
        descriptor.close()
        interpreter = Interpreter(mapped)

        val json = context.assets.open(EMBEDDINGS_ASSET).bufferedReader().use { it.readText() }
        val root = JSONObject(json)
        val labelArray = root.getJSONArray("labels")
        val vectorArray = root.getJSONArray("vectors")
        labels = buildList {
            for (i in 0 until labelArray.length()) add(labelArray.getString(i))
        }
        vectors = buildList {
            for (i in 0 until vectorArray.length()) {
                val item = vectorArray.getJSONArray(i)
                add(FloatArray(item.length()) { index -> item.getDouble(index).toFloat() })
            }
        }
    }

    fun match(screen: Bitmap, catalog: List<Pair<Int, String>>): List<CardMatch> {
        val priorityByName = catalog.associate { it.second.substringAfterLast('/') to it.first }
        val scale = screen.width / 2400f
        val iconSize = (170 * scale).toInt().coerceAtLeast(24)
        val slotCenters = listOf(0.295f, 0.508f, 0.745f)
        val iconCenterY = (screen.height * 0.336f).toInt()
        val clickY = (screen.height * 0.508f).toInt()
        val result = mutableListOf<CardMatch>()

        for ((slot, ratioX) in slotCenters.withIndex()) {
            val centerX = (screen.width * ratioX).toInt()
            val left = (centerX - iconSize / 2).coerceIn(0, screen.width - iconSize)
            val top = (iconCenterY - iconSize / 2).coerceIn(0, screen.height - iconSize)
            val crop = Bitmap.createBitmap(screen, left, top, iconSize, iconSize)
            val vector = try {
                embed(crop)
            } finally {
                crop.recycle()
            }

            var bestIndex = -1
            var bestScore = -1f
            for (index in vectors.indices) {
                val score = dot(vector, vectors[index])
                if (score > bestScore) {
                    bestScore = score
                    bestIndex = index
                }
            }
            if (bestIndex >= 0 && bestScore >= MIN_SCORE) {
                val label = labels[bestIndex]
                result += CardMatch(
                    name = label,
                    priority = priorityByName[label] ?: 99,
                    slot = slot,
                    clickX = centerX,
                    clickY = clickY
                )
            }
        }
        return result
    }

    private fun embed(bitmap: Bitmap): FloatArray {
        val scaled = Bitmap.createScaledBitmap(bitmap, INPUT_SIZE, INPUT_SIZE, true)
        val pixels = IntArray(INPUT_SIZE * INPUT_SIZE)
        scaled.getPixels(pixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)
        if (scaled !== bitmap) scaled.recycle()

        val input = ByteBuffer.allocateDirect(INPUT_SIZE * INPUT_SIZE * 3 * 4)
            .order(ByteOrder.nativeOrder())
        for (color in pixels) {
            input.putFloat((android.graphics.Color.red(color) / 127.5f) - 1f)
            input.putFloat((android.graphics.Color.green(color) / 127.5f) - 1f)
            input.putFloat((android.graphics.Color.blue(color) / 127.5f) - 1f)
        }
        input.rewind()
        val output = Array(1) { FloatArray(EMBEDDING_SIZE) }
        synchronized(interpreter) {
            interpreter.run(input, output)
        }
        return normalize(output[0])
    }

    private fun normalize(vector: FloatArray): FloatArray {
        var norm = 0.0
        for (value in vector) norm += value * value
        val scale = sqrt(norm).toFloat().coerceAtLeast(1e-6f)
        return FloatArray(vector.size) { vector[it] / scale }
    }

    private fun dot(a: FloatArray, b: FloatArray): Float {
        var value = 0f
        val size = minOf(a.size, b.size)
        for (i in 0 until size) value += a[i] * b[i]
        return value
    }

    companion object {
        private const val MODEL_ASSET = "models/card_icon_embedder.tflite"
        private const val EMBEDDINGS_ASSET = "models/card_embeddings.json"
        private const val INPUT_SIZE = 96
        private const val EMBEDDING_SIZE = 576
        private const val MIN_SCORE = 0.995f

        @Volatile
        private var instance: CardEmbeddingModel? = null

        fun get(context: Context): CardEmbeddingModel {
            return instance ?: synchronized(this) {
                instance ?: CardEmbeddingModel(context.applicationContext).also { instance = it }
            }
        }
    }
}

