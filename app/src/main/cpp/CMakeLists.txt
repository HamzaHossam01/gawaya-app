# Builds the whisper.cpp JNI library used by Gawaya's on-device speech recognition.
# whisper.cpp sources are cloned into ./whisper.cpp by the CI workflow (MIT licensed,
# see THIRD_PARTY_NOTICES.md). No network access happens at runtime.
cmake_minimum_required(VERSION 3.22)
project(gawaya_asr C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

set(WHISPER_DIR ${CMAKE_CURRENT_SOURCE_DIR}/whisper.cpp)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)

add_subdirectory(${WHISPER_DIR} ${CMAKE_BINARY_DIR}/whisper_build)

add_library(gawaya_asr SHARED jni.c)
set_target_properties(gawaya_asr PROPERTIES OUTPUT_NAME "whisper" PREFIX "lib")
target_include_directories(gawaya_asr PRIVATE ${WHISPER_DIR}/include ${WHISPER_DIR}/ggml/include)
target_compile_options(gawaya_asr PRIVATE -O3 -fvisibility=hidden)
target_link_libraries(gawaya_asr whisper ggml log android)
