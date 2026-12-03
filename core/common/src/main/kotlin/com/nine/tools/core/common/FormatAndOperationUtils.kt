package com.nine.tools.core.common

import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

data class ActiveOperation(
    val id: Int,
    val titleFa: String,
    val titleEn: String,
    val progress: Float,
    val cancellable: Boolean = true
)

object OperationManager {
    private val nextId = AtomicInteger(1)
    private val _activeOperation = MutableStateFlow<ActiveOperation?>(null)
    val activeOperation: StateFlow<ActiveOperation?> = _activeOperation.asStateFlow()

    @Volatile
    private var currentJob: Job? = null

    fun isBusy(): Boolean = _activeOperation.value != null

    fun start(titleFa: String, titleEn: String, job: Job? = null, cancellable: Boolean = true): Int {
        val id = nextId.getAndIncrement()
        currentJob = job
        _activeOperation.value = ActiveOperation(
            id = id,
            titleFa = titleFa,
            titleEn = titleEn,
            progress = 0f,
            cancellable = cancellable
        )
        return id
    }

    fun updateProgress(id: Int, progress: Float) {
        val current = _activeOperation.value ?: return
        if (current.id == id) {
            _activeOperation.value = current.copy(progress = progress.coerceIn(0f, 1f))
        }
    }

    fun finish(id: Int) {
        if (_activeOperation.value?.id == id) {
            currentJob = null
            _activeOperation.value = null
        }
    }

    fun cancelCurrent() {
        currentJob?.cancel()
        currentJob = null
        _activeOperation.value = null
    }
}

object FormatUtils {
    fun formatFileSize(bytes: Long): String {
        if (bytes < 0) return "0 B"
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024) return String.format(Locale.US, "%.2f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f GB", gb)
    }

    fun formatDurationMs(durationMs: Long): String {
        val totalMs = durationMs.coerceAtLeast(0L)
        val ms = totalMs % 1000
        val totalSec = totalMs / 1000
        val sec = totalSec % 60
        val min = (totalSec / 60) % 60
        val hr = totalSec / 3600
        return if (hr > 0) {
            String.format(Locale.US, "%02d:%02d:%02d.%03d", hr, min, sec, ms)
        } else {
            String.format(Locale.US, "%02d:%02d.%03d", min, sec, ms)
        }
    }

    fun formatTimestampForFile(timeMs: Long = System.currentTimeMillis()): String {
        return SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date(timeMs))
    }

    fun formatDateTime(timeMs: Long): String {
        return SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(timeMs))
    }
}
