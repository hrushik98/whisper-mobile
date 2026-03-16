package com.whisper.mobile.audio

import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

class AudioRecorder(private val context: Context) {

    private val SAMPLE_RATE = 16000
    private val CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
    private val AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT

    private var audioRecord: AudioRecord? = null
    @Volatile private var isRecording = false
    private val recordedData = mutableListOf<ByteArray>()

    @Suppress("MissingPermission")
    fun startRecording() {
        val minBufferSize = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL_CONFIG, AUDIO_FORMAT)
        val bufferSize = maxOf(minBufferSize, SAMPLE_RATE * 2) // at least 1 second

        audioRecord = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            SAMPLE_RATE,
            CHANNEL_CONFIG,
            AUDIO_FORMAT,
            bufferSize
        )

        if (audioRecord?.state != AudioRecord.STATE_INITIALIZED) {
            audioRecord?.release()
            audioRecord = null
            throw IllegalStateException("AudioRecord failed to initialize")
        }

        recordedData.clear()
        isRecording = true
        audioRecord?.startRecording()

        // Start reading in a background thread
        Thread {
            val buffer = ByteArray(SAMPLE_RATE / 4 * 2) // 0.25s of audio
            while (isRecording) {
                val bytesRead = audioRecord?.read(buffer, 0, buffer.size) ?: break
                if (bytesRead > 0) {
                    val chunk = buffer.copyOf(bytesRead)
                    synchronized(recordedData) {
                        recordedData.add(chunk)
                    }
                }
            }
        }.start()
    }

    suspend fun stopRecording(): File = withContext(Dispatchers.IO) {
        isRecording = false

        audioRecord?.stop()
        audioRecord?.release()
        audioRecord = null

        // Combine all recorded chunks
        val totalBytes: Int
        val allData: ByteArray
        synchronized(recordedData) {
            totalBytes = recordedData.sumOf { it.size }
            allData = ByteArray(totalBytes)
            var offset = 0
            for (chunk in recordedData) {
                chunk.copyInto(allData, offset)
                offset += chunk.size
            }
            recordedData.clear()
        }

        // Save to WAV file in cache dir
        val audioCacheDir = File(context.cacheDir, "audio")
        if (!audioCacheDir.exists()) {
            audioCacheDir.mkdirs()
        }

        val wavFile = File(audioCacheDir, "recording_${System.currentTimeMillis()}.wav")
        writeWavFile(wavFile, allData)
        wavFile
    }

    private fun writeWavFile(file: File, pcmData: ByteArray) {
        val totalDataLen = pcmData.size + 36
        val byteRate = SAMPLE_RATE * 1 * 16 / 8 // sampleRate * channels * bitsPerSample / 8
        val blockAlign = 1 * 16 / 8 // channels * bitsPerSample / 8

        FileOutputStream(file).use { fos ->
            // RIFF chunk descriptor
            fos.write("RIFF".toByteArray(Charsets.US_ASCII))
            fos.write(intToLittleEndian(totalDataLen))       // ChunkSize
            fos.write("WAVE".toByteArray(Charsets.US_ASCII))

            // "fmt " sub-chunk
            fos.write("fmt ".toByteArray(Charsets.US_ASCII))
            fos.write(intToLittleEndian(16))                  // SubChunk1Size (16 for PCM)
            fos.write(shortToLittleEndian(1))                 // AudioFormat (1 = PCM)
            fos.write(shortToLittleEndian(1))                 // NumChannels (1 = Mono)
            fos.write(intToLittleEndian(SAMPLE_RATE))         // SampleRate
            fos.write(intToLittleEndian(byteRate))            // ByteRate
            fos.write(shortToLittleEndian(blockAlign.toShort()))   // BlockAlign
            fos.write(shortToLittleEndian(16))                // BitsPerSample

            // "data" sub-chunk
            fos.write("data".toByteArray(Charsets.US_ASCII))
            fos.write(intToLittleEndian(pcmData.size))        // SubChunk2Size
            fos.write(pcmData)
        }
    }

    private fun intToLittleEndian(value: Int): ByteArray {
        return ByteArray(4).also { buf ->
            buf[0] = (value and 0xFF).toByte()
            buf[1] = ((value shr 8) and 0xFF).toByte()
            buf[2] = ((value shr 16) and 0xFF).toByte()
            buf[3] = ((value shr 24) and 0xFF).toByte()
        }
    }

    private fun shortToLittleEndian(value: Short): ByteArray {
        return ByteArray(2).also { buf ->
            buf[0] = (value.toInt() and 0xFF).toByte()
            buf[1] = ((value.toInt() shr 8) and 0xFF).toByte()
        }
    }

    private fun shortToLittleEndian(value: Int): ByteArray {
        return shortToLittleEndian(value.toShort())
    }

    fun isCurrentlyRecording(): Boolean = isRecording
}
