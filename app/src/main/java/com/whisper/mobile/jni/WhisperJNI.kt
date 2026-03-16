package com.whisper.mobile.jni

object WhisperJNI {
    init {
        System.loadLibrary("whisper_jni")
    }

    external fun loadModel(modelPath: String): Long
    external fun freeModel(contextPtr: Long)
    external fun transcribeAudio(contextPtr: Long, wavPath: String, numThreads: Int): String
}
