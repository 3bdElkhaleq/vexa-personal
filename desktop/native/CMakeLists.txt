# Windows build of the Auto Mix analysis library (log-mel front end + resampler + tempo analysis).
# Same sources the Android app compiles; only the JNI bridges that desktop uses are included.
cmake_minimum_required(VERSION 3.20)
project(bitchord_analysis LANGUAGES C CXX)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(ROOT "${CMAKE_CURRENT_SOURCE_DIR}/../..")
set(NATIVE "${ROOT}/native")
add_library(bitchord_analysis SHARED
    ${NATIVE}/analyzer/audio_analysis.cpp
    ${NATIVE}/analyzer/tempo_analysis.cpp
    ${NATIVE}/analyzer/resampler.cpp
    ${NATIVE}/analyzer/mel_spectrogram.cpp
    ${ROOT}/app/src/main/cpp/jni/analysis_jni.cpp
    ${ROOT}/app/src/main/cpp/jni/mel_jni.cpp
)
target_include_directories(bitchord_analysis PRIVATE
    ${NATIVE}
    $ENV{JAVA_HOME}/include
    $ENV{JAVA_HOME}/include/win32
)
target_compile_definitions(bitchord_analysis PRIVATE _USE_MATH_DEFINES NOMINMAX _CRT_SECURE_NO_WARNINGS)
if(MSVC)
  target_compile_options(bitchord_analysis PRIVATE /O2 /EHsc /utf-8)
endif()
