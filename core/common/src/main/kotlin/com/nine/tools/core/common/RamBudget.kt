package com.nine.tools.core.common

/**
 * Shared adaptive RAM budget calculator for Nine Tools.
 * Allocates up to 50% of currently available JVM heap headroom (bounded safely)
 * so Audio, Video, Image, PDF, and APK pipelines can stay fast in RAM and spill
 * cleanly to disk on large workloads.
 */
object RamBudget {
    const val DEFAULT_IO_BUFFER_BYTES: Int = 256 * 1024
    const val DEFAULT_HEAP_FRACTION: Double = 0.50

    fun availableHeapHeadroomBytes(): Long {
        val rt = Runtime.getRuntime()
        val used = (rt.totalMemory() - rt.freeMemory()).coerceAtLeast(0L)
        return (rt.maxMemory() - used).coerceAtLeast(16L * 1024 * 1024)
    }

    fun adaptiveHeapBudgetBytes(
        fraction: Double = DEFAULT_HEAP_FRACTION,
        minBytes: Long = 16L * 1024 * 1024,
        maxBytes: Long = 128L * 1024 * 1024
    ): Long {
        val clampedFraction = fraction.coerceIn(0.10, 0.65)
        val safeMax = maxBytes.coerceAtLeast(minBytes)
        val raw = (availableHeapHeadroomBytes() * clampedFraction).toLong()
        return raw.coerceIn(minBytes, safeMax)
    }

    fun fitsInRamBudget(
        sizeBytes: Long,
        fraction: Double = DEFAULT_HEAP_FRACTION,
        maxBytes: Long = 96L * 1024 * 1024
    ): Boolean {
        if (sizeBytes <= 0L) return false
        return sizeBytes <= adaptiveHeapBudgetBytes(fraction = fraction, maxBytes = maxBytes)
    }

    fun suggestedClusterStageBytes(): Int {
        return adaptiveHeapBudgetBytes(
            fraction = 0.08,
            minBytes = 512L * 1024,
            maxBytes = 4L * 1024 * 1024
        ).toInt()
    }
}
