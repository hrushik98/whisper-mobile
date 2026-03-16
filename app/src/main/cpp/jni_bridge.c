#include <jni.h>
#include <android/log.h>
#include <stdlib.h>
#include <string.h>
#include <stdio.h>
#include "whisper.h"

#define LOG_TAG "WhisperJNI"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

JNIEXPORT jlong JNICALL
Java_com_whisper_mobile_jni_WhisperJNI_loadModel(JNIEnv *env, jobject thiz, jstring modelPath) {
    const char *model_path_cstr = (*env)->GetStringUTFChars(env, modelPath, NULL);
    if (model_path_cstr == NULL) {
        LOGE("Failed to get model path string");
        return 0;
    }

    LOGI("Loading model from: %s", model_path_cstr);

    struct whisper_context_params cparams = whisper_context_default_params();
    cparams.use_gpu = false;

    struct whisper_context *ctx = whisper_init_from_file_with_params(model_path_cstr, cparams);

    (*env)->ReleaseStringUTFChars(env, modelPath, model_path_cstr);

    if (ctx == NULL) {
        LOGE("Failed to initialize whisper context");
        return 0;
    }

    LOGI("Model loaded successfully, ctx ptr = %p", ctx);
    return (jlong)(intptr_t)ctx;
}

JNIEXPORT void JNICALL
Java_com_whisper_mobile_jni_WhisperJNI_freeModel(JNIEnv *env, jobject thiz, jlong contextPtr) {
    if (contextPtr == 0) {
        LOGE("freeModel called with null context pointer");
        return;
    }

    struct whisper_context *ctx = (struct whisper_context *)(intptr_t)contextPtr;
    LOGI("Freeing whisper context at %p", ctx);
    whisper_free(ctx);
    LOGI("Whisper context freed");
}

JNIEXPORT jstring JNICALL
Java_com_whisper_mobile_jni_WhisperJNI_transcribeAudio(JNIEnv *env, jobject thiz,
                                                        jlong contextPtr,
                                                        jstring wavPath,
                                                        jint numThreads) {
    if (contextPtr == 0) {
        LOGE("transcribeAudio called with null context pointer");
        return (*env)->NewStringUTF(env, "Error: model not loaded");
    }

    struct whisper_context *ctx = (struct whisper_context *)(intptr_t)contextPtr;

    const char *wav_path_cstr = (*env)->GetStringUTFChars(env, wavPath, NULL);
    if (wav_path_cstr == NULL) {
        LOGE("Failed to get wav path string");
        return (*env)->NewStringUTF(env, "Error: failed to get wav path");
    }

    LOGI("Transcribing audio from: %s with %d threads", wav_path_cstr, numThreads);

    FILE *wav_file = fopen(wav_path_cstr, "rb");
    if (wav_file == NULL) {
        LOGE("Failed to open wav file: %s", wav_path_cstr);
        (*env)->ReleaseStringUTFChars(env, wavPath, wav_path_cstr);
        return (*env)->NewStringUTF(env, "Error: failed to open audio file");
    }

    /* Read WAV header (44 bytes) */
    unsigned char header[44];
    size_t header_read = fread(header, 1, 44, wav_file);
    if (header_read < 44) {
        LOGE("Failed to read WAV header, got %zu bytes", header_read);
        fclose(wav_file);
        (*env)->ReleaseStringUTFChars(env, wavPath, wav_path_cstr);
        return (*env)->NewStringUTF(env, "Error: invalid WAV file header");
    }

    /* Validate RIFF header */
    if (header[0] != 'R' || header[1] != 'I' || header[2] != 'F' || header[3] != 'F') {
        LOGE("Not a valid RIFF file");
        fclose(wav_file);
        (*env)->ReleaseStringUTFChars(env, wavPath, wav_path_cstr);
        return (*env)->NewStringUTF(env, "Error: not a valid WAV file");
    }

    /* Read data size from header bytes 40-43 */
    uint32_t data_size = (uint32_t)header[40]
                       | ((uint32_t)header[41] << 8)
                       | ((uint32_t)header[42] << 16)
                       | ((uint32_t)header[43] << 24);

    LOGI("WAV data size: %u bytes", data_size);

    if (data_size == 0) {
        LOGE("WAV file has zero data size");
        fclose(wav_file);
        (*env)->ReleaseStringUTFChars(env, wavPath, wav_path_cstr);
        return (*env)->NewStringUTF(env, "Error: WAV file is empty");
    }

    /* Allocate buffer for PCM int16 data */
    int16_t *pcm_data = (int16_t *)malloc(data_size);
    if (pcm_data == NULL) {
        LOGE("Failed to allocate PCM buffer of size %u", data_size);
        fclose(wav_file);
        (*env)->ReleaseStringUTFChars(env, wavPath, wav_path_cstr);
        return (*env)->NewStringUTF(env, "Error: out of memory");
    }

    size_t bytes_read = fread(pcm_data, 1, data_size, wav_file);
    fclose(wav_file);

    if (bytes_read == 0) {
        LOGE("Failed to read PCM data");
        free(pcm_data);
        (*env)->ReleaseStringUTFChars(env, wavPath, wav_path_cstr);
        return (*env)->NewStringUTF(env, "Error: failed to read audio data");
    }

    /* Number of samples (each int16 sample is 2 bytes) */
    int n_samples = (int)(bytes_read / sizeof(int16_t));
    LOGI("Read %d PCM samples", n_samples);

    /* Convert int16 PCM to float32 normalized [-1.0, 1.0] */
    float *float_samples = (float *)malloc(n_samples * sizeof(float));
    if (float_samples == NULL) {
        LOGE("Failed to allocate float samples buffer");
        free(pcm_data);
        (*env)->ReleaseStringUTFChars(env, wavPath, wav_path_cstr);
        return (*env)->NewStringUTF(env, "Error: out of memory");
    }

    for (int i = 0; i < n_samples; i++) {
        float_samples[i] = (float)pcm_data[i] / 32768.0f;
    }

    free(pcm_data);

    /* Set up whisper params */
    struct whisper_full_params params = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    params.n_threads        = numThreads;
    params.language         = "en";
    params.translate        = false;
    params.print_special    = false;
    params.print_progress   = false;
    params.print_realtime   = false;
    params.print_timestamps = false;
    params.single_segment   = false;
    params.no_timestamps    = true;

    LOGI("Running whisper_full with %d samples, %d threads", n_samples, numThreads);

    int result = whisper_full(ctx, params, float_samples, n_samples);
    free(float_samples);

    (*env)->ReleaseStringUTFChars(env, wavPath, wav_path_cstr);

    if (result != 0) {
        LOGE("whisper_full failed with result: %d", result);
        return (*env)->NewStringUTF(env, "Error: transcription failed");
    }

    /* Collect all segments */
    int n_segments = whisper_full_n_segments(ctx);
    LOGI("Transcription produced %d segments", n_segments);

    if (n_segments == 0) {
        return (*env)->NewStringUTF(env, "");
    }

    /* Calculate total length needed */
    size_t total_len = 0;
    for (int i = 0; i < n_segments; i++) {
        const char *segment_text = whisper_full_get_segment_text(ctx, i);
        if (segment_text != NULL) {
            total_len += strlen(segment_text);
        }
    }

    /* Allocate and build output string */
    char *output = (char *)malloc(total_len + 1);
    if (output == NULL) {
        LOGE("Failed to allocate output buffer");
        return (*env)->NewStringUTF(env, "Error: out of memory");
    }
    output[0] = '\0';

    for (int i = 0; i < n_segments; i++) {
        const char *segment_text = whisper_full_get_segment_text(ctx, i);
        if (segment_text != NULL) {
            strcat(output, segment_text);
        }
    }

    LOGI("Transcription result: %s", output);

    jstring java_result = (*env)->NewStringUTF(env, output);
    free(output);

    return java_result;
}
