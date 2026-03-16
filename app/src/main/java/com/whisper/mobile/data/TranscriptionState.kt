package com.whisper.mobile.data

sealed class TranscriptionState {
    object Idle : TranscriptionState()
    object Recording : TranscriptionState()
    data class Processing(val progress: String = "Transcribing...") : TranscriptionState()
    data class Done(val text: String) : TranscriptionState()
    data class Error(val message: String) : TranscriptionState()
}

sealed class ModelState {
    object Checking : ModelState()
    object NotDownloaded : ModelState()
    data class Downloading(val progress: Float, val bytesDownloaded: Long, val totalBytes: Long) : ModelState()
    object Downloaded : ModelState()
    data class Error(val message: String) : ModelState()
}

data class AppSettings(
    val selectedModel: WhisperModel = WhisperModel.SMALL_EN,
    val numThreads: Int = 4,
    val language: String = "en"
)

enum class WhisperModel(
    val displayName: String,
    val fileName: String,
    val sizeBytes: Long,
    val description: String
) {
    TINY_EN("Tiny (English)", "ggml-tiny.en.bin", 75_000_000L, "Fastest, basic accuracy"),
    BASE_EN("Base (English)", "ggml-base.en.bin", 142_000_000L, "Fast, good accuracy"),
    SMALL_EN("Small (English)", "ggml-small.en.bin", 466_000_000L, "Balanced, recommended"),
    MEDIUM_EN("Medium (English)", "ggml-medium.en.bin", 1_500_000_000L, "Slower, great accuracy");

    val downloadUrl: String
        get() = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/$fileName"
}
