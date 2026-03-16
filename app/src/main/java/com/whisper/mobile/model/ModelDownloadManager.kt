package com.whisper.mobile.model

import android.content.Context
import com.whisper.mobile.data.ModelState
import com.whisper.mobile.data.WhisperModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.buffer
import okio.sink
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

object ModelDownloadManager {

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.SECONDS) // no read timeout for large files
            .writeTimeout(0, TimeUnit.SECONDS)
            .build()
    }

    fun isModelDownloaded(context: Context, model: WhisperModel): Boolean {
        val modelFile = getModelFile(context, model)
        return modelFile.exists() && modelFile.length() > 0
    }

    fun getModelFile(context: Context, model: WhisperModel): File {
        val modelsDir = File(context.filesDir, "models")
        return File(modelsDir, model.fileName)
    }

    suspend fun downloadModel(
        context: Context,
        model: WhisperModel,
        onProgress: (ModelState.Downloading) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val modelsDir = File(context.filesDir, "models")
        if (!modelsDir.exists()) {
            modelsDir.mkdirs()
        }

        val targetFile = File(modelsDir, model.fileName)
        val tempFile = File(modelsDir, "${model.fileName}.tmp")

        try {
            val request = Request.Builder()
                .url(model.downloadUrl)
                .build()

            val response = httpClient.newCall(request).execute()

            if (!response.isSuccessful) {
                return@withContext Result.failure(
                    IOException("Server returned error: ${response.code} ${response.message}")
                )
            }

            val responseBody = response.body
                ?: return@withContext Result.failure(IOException("Empty response body"))

            val totalBytes = responseBody.contentLength()
            var bytesDownloaded = 0L

            val source = responseBody.source()
            val sink = tempFile.sink().buffer()

            val bufferSize = 8192L

            try {
                while (true) {
                    val bytesRead = source.read(sink.buffer, bufferSize)
                    if (bytesRead == -1L) break

                    sink.emit()
                    bytesDownloaded += bytesRead

                    val progress = if (totalBytes > 0) {
                        bytesDownloaded.toFloat() / totalBytes.toFloat()
                    } else {
                        0f
                    }

                    onProgress(
                        ModelState.Downloading(
                            progress = progress,
                            bytesDownloaded = bytesDownloaded,
                            totalBytes = totalBytes
                        )
                    )
                }
                sink.flush()
            } finally {
                sink.close()
                source.close()
            }

            // Rename temp file to final file
            if (targetFile.exists()) {
                targetFile.delete()
            }
            tempFile.renameTo(targetFile)

            Result.success(targetFile)
        } catch (e: Exception) {
            // Clean up temp file on failure
            if (tempFile.exists()) {
                tempFile.delete()
            }
            Result.failure(e)
        }
    }

    fun deleteModel(context: Context, model: WhisperModel): Boolean {
        val modelFile = getModelFile(context, model)
        return if (modelFile.exists()) {
            modelFile.delete()
        } else {
            false
        }
    }

    fun getDownloadedModels(context: Context): List<WhisperModel> {
        return WhisperModel.values().filter { isModelDownloaded(context, it) }
    }
}
