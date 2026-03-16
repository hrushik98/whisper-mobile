package com.whisper.mobile.viewmodel

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.whisper.mobile.audio.AudioRecorder
import com.whisper.mobile.data.AppSettings
import com.whisper.mobile.data.ModelState
import com.whisper.mobile.data.TranscriptionState
import com.whisper.mobile.data.WhisperModel
import com.whisper.mobile.jni.WhisperJNI
import com.whisper.mobile.model.ModelDownloadManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class WhisperViewModel(application: Application) : AndroidViewModel(application) {

    private val _transcriptionState = MutableStateFlow<TranscriptionState>(TranscriptionState.Idle)
    val transcriptionState: StateFlow<TranscriptionState> = _transcriptionState.asStateFlow()

    private val _modelState = MutableStateFlow<ModelState>(ModelState.Checking)
    val modelState: StateFlow<ModelState> = _modelState.asStateFlow()

    private val _settings = MutableStateFlow(AppSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _transcriptionHistory = MutableStateFlow<List<String>>(emptyList())
    val transcriptionHistory: StateFlow<List<String>> = _transcriptionHistory.asStateFlow()

    private var whisperContextPtr: Long = 0
    private val audioRecorder = AudioRecorder(application.applicationContext)

    init {
        checkAndInitModel()
    }

    fun checkAndInitModel() {
        val context = getApplication<Application>().applicationContext
        val model = _settings.value.selectedModel

        viewModelScope.launch {
            _modelState.value = ModelState.Checking
            if (ModelDownloadManager.isModelDownloaded(context, model)) {
                _modelState.value = ModelState.Downloaded
                loadWhisperModel(model)
            } else {
                _modelState.value = ModelState.NotDownloaded
            }
        }
    }

    private suspend fun loadWhisperModel(model: WhisperModel) {
        val context = getApplication<Application>().applicationContext
        val modelFile = ModelDownloadManager.getModelFile(context, model)

        withContext(Dispatchers.Default) {
            if (whisperContextPtr != 0L) {
                WhisperJNI.freeModel(whisperContextPtr)
                whisperContextPtr = 0L
            }
            whisperContextPtr = WhisperJNI.loadModel(modelFile.absolutePath)
        }
    }

    fun downloadModel(model: WhisperModel) {
        val context = getApplication<Application>().applicationContext

        viewModelScope.launch {
            try {
                ModelDownloadManager.downloadModel(
                    context = context,
                    model = model,
                    onProgress = { downloadingState ->
                        _modelState.value = downloadingState
                    }
                ).onSuccess {
                    _settings.value = _settings.value.copy(selectedModel = model)
                    _modelState.value = ModelState.Downloaded
                    loadWhisperModel(model)
                }.onFailure { e ->
                    _modelState.value = ModelState.Error(e.message ?: "Download failed")
                }
            } catch (e: Exception) {
                _modelState.value = ModelState.Error(e.message ?: "Download failed")
            }
        }
    }

    fun startRecording() {
        val context = getApplication<Application>().applicationContext

        if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            _transcriptionState.value = TranscriptionState.Error("Microphone permission not granted")
            return
        }

        if (whisperContextPtr == 0L) {
            _transcriptionState.value = TranscriptionState.Error("Model not loaded. Please wait or re-download.")
            return
        }

        try {
            audioRecorder.startRecording()
            _transcriptionState.value = TranscriptionState.Recording
        } catch (e: Exception) {
            _transcriptionState.value = TranscriptionState.Error("Failed to start recording: ${e.message}")
        }
    }

    fun stopRecordingAndTranscribe() {
        if (!audioRecorder.isCurrentlyRecording()) return

        viewModelScope.launch {
            _transcriptionState.value = TranscriptionState.Processing()

            try {
                val wavFile = withContext(Dispatchers.IO) {
                    audioRecorder.stopRecording()
                }

                val numThreads = _settings.value.numThreads
                val contextPtr = whisperContextPtr

                if (contextPtr == 0L) {
                    _transcriptionState.value = TranscriptionState.Error("Model not loaded")
                    return@launch
                }

                val result = withContext(Dispatchers.Default) {
                    WhisperJNI.transcribeAudio(contextPtr, wavFile.absolutePath, numThreads)
                }

                // Clean up the temp wav file
                withContext(Dispatchers.IO) {
                    wavFile.delete()
                }

                val trimmed = result.trim()
                if (trimmed.startsWith("Error:")) {
                    _transcriptionState.value = TranscriptionState.Error(trimmed)
                } else {
                    _transcriptionState.value = TranscriptionState.Done(trimmed)
                    if (trimmed.isNotEmpty()) {
                        _transcriptionHistory.value = listOf(trimmed) + _transcriptionHistory.value
                    }
                }
            } catch (e: Exception) {
                _transcriptionState.value = TranscriptionState.Error("Transcription error: ${e.message}")
            }
        }
    }

    fun updateSettings(newSettings: AppSettings) {
        val oldModel = _settings.value.selectedModel
        _settings.value = newSettings

        // If model changed, reload it
        if (newSettings.selectedModel != oldModel) {
            viewModelScope.launch {
                val context = getApplication<Application>().applicationContext
                if (ModelDownloadManager.isModelDownloaded(context, newSettings.selectedModel)) {
                    loadWhisperModel(newSettings.selectedModel)
                } else {
                    _modelState.value = ModelState.NotDownloaded
                }
            }
        }
    }

    fun clearTranscription() {
        _transcriptionState.value = TranscriptionState.Idle
    }

    fun clearHistory() {
        _transcriptionHistory.value = emptyList()
    }

    fun copyToClipboard(text: String) {
        val context = getApplication<Application>().applicationContext
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = ClipData.newPlainText("Transcription", text)
        clipboard.setPrimaryClip(clip)
    }

    fun shareText(text: String) {
        val context = getApplication<Application>().applicationContext
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Share transcription").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
    }

    fun deleteModel(model: WhisperModel) {
        val context = getApplication<Application>().applicationContext

        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                // Free native context first if it's the active model
                if (model == _settings.value.selectedModel && whisperContextPtr != 0L) {
                    withContext(Dispatchers.Default) {
                        WhisperJNI.freeModel(whisperContextPtr)
                        whisperContextPtr = 0L
                    }
                }
                ModelDownloadManager.deleteModel(context, model)
            }
            _modelState.value = ModelState.NotDownloaded
            _transcriptionState.value = TranscriptionState.Idle
        }
    }

    override fun onCleared() {
        super.onCleared()
        if (whisperContextPtr != 0L) {
            WhisperJNI.freeModel(whisperContextPtr)
            whisperContextPtr = 0L
        }
    }
}
