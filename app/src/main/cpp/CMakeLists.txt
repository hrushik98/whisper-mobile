cmake_minimum_required(VERSION 3.22.1)
project(whisper_mobile)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_C_STANDARD 11)

include(FetchContent)

FetchContent_Declare(
    whisper_cpp
    GIT_REPOSITORY https://github.com/ggerganov/whisper.cpp.git
    GIT_TAG        v1.7.1
    GIT_SHALLOW    TRUE
)

set(WHISPER_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(WHISPER_NO_AVX OFF CACHE BOOL "" FORCE)
set(WHISPER_NO_AVX2 OFF CACHE BOOL "" FORCE)
set(WHISPER_NO_FMA OFF CACHE BOOL "" FORCE)
set(WHISPER_NO_F16C OFF CACHE BOOL "" FORCE)

FetchContent_MakeAvailable(whisper_cpp)

add_library(whisper_jni SHARED jni_bridge.c)

target_include_directories(whisper_jni PRIVATE
    ${whisper_cpp_SOURCE_DIR}
    ${whisper_cpp_SOURCE_DIR}/include
    ${whisper_cpp_SOURCE_DIR}/ggml/include
)

target_link_libraries(whisper_jni
    whisper
    android
    log
)
