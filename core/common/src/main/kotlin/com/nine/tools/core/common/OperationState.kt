package com.nine.tools.core.common

sealed interface AppError {
    val messageFa: String
    val messageEn: String

    fun message(lang: AppLanguage): String = if (lang == AppLanguage.FA) messageFa else messageEn

    data class InvalidFile(
        override val messageFa: String = "فایل انتخاب‌شده نامعتبر است یا قابل خواندن نیست.",
        override val messageEn: String = "Selected file is invalid or unreadable."
    ) : AppError

    data class CorruptedFile(
        override val messageFa: String = "ساختار فایل خراب است یا آسیب دیده است.",
        override val messageEn: String = "The file appears corrupted or damaged."
    ) : AppError

    data class UnsupportedFormat(
        val format: String = "",
        override val messageFa: String = if (format.isBlank()) "این فرمت در دستگاه پشتیبانی نمی‌شود." else "فرمت $format روی این دستگاه پشتیبانی نمی‌شود.",
        override val messageEn: String = if (format.isBlank()) "This format is not supported on this device." else "Format $format is not supported on this device."
    ) : AppError

    data class OutOfMemory(
        override val messageFa: String = "حافظه رم برای پردازش این فایل کافی نیست. کیفیت یا ابعاد کمتری انتخاب کنید.",
        override val messageEn: String = "Not enough memory to process this file. Try lower resolution or quality."
    ) : AppError

    data class InsufficientStorage(
        override val messageFa: String = "فضای ذخیره‌سازی دستگاه کافی نیست.",
        override val messageEn: String = "Insufficient storage space on device."
    ) : AppError

    data class Cancelled(
        override val messageFa: String = "عملیات توسط کاربر لغو شد.",
        override val messageEn: String = "Operation was cancelled by user."
    ) : AppError

    data class ApiError(
        val code: Int? = null,
        val detail: String = "",
        override val messageFa: String = "خطای سرویس هوش مصنوعی${if (code != null) " ($code)" else ""}: $detail",
        override val messageEn: String = "AI service error${if (code != null) " ($code)" else ""}: $detail"
    ) : AppError

    data class StorageError(
        val detail: String = "",
        override val messageFa: String = "خطا در ذخیره‌سازی خروجی: $detail",
        override val messageEn: String = "Failed to save output file: $detail"
    ) : AppError

    data class DurationLimitExceeded(
        val maxSeconds: Int = 60,
        override val messageFa: String = "مدت زمان ویدئو نباید بیشتر از $maxSeconds ثانیه باشد.",
        override val messageEn: String = "Video duration must not exceed $maxSeconds seconds."
    ) : AppError

    data class Unknown(
        val detail: String,
        override val messageFa: String = "خطای پردازش: $detail",
        override val messageEn: String = "Processing error: $detail"
    ) : AppError
}

sealed interface OperationState<out T> {
    data object Idle : OperationState<Nothing>
    data class Processing(
        val progress: Float = 0f,
        val statusFa: String = "در حال پردازش...",
        val statusEn: String = "Processing..."
    ) : OperationState<Nothing> {
        fun status(lang: AppLanguage) = if (lang == AppLanguage.FA) statusFa else statusEn
    }

    data class Success<T>(
        val data: T,
        val outputPath: String = "",
        val outputUriString: String = "",
        val messageFa: String = "عملیات با موفقیت انجام شد.",
        val messageEn: String = "Completed successfully."
    ) : OperationState<T> {
        fun message(lang: AppLanguage) = if (lang == AppLanguage.FA) messageFa else messageEn
    }

    data class Error(val error: AppError) : OperationState<Nothing>
}
