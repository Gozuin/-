package com.gozuin.maze.vision

object ThumbnailSimilarity {
    fun score(a: IntArray, b: IntArray): Double {
        if (a.size != b.size || a.isEmpty()) return 0.0
        val meanA = a.average()
        val meanB = b.average()
        var numerator = 0.0
        var denomA = 0.0
        var denomB = 0.0
        for (i in a.indices) {
            val da = a[i] - meanA
            val db = b[i] - meanB
            numerator += da * db
            denomA += da * da
            denomB += db * db
        }
        val denom = kotlin.math.sqrt(denomA * denomB)
        if (denom <= 1e-9) return if (meanA == meanB) 1.0 else 0.0
        return (numerator / denom).coerceIn(-1.0, 1.0)
    }
}

