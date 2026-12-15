cmake_minimum_required(VERSION 3.22.1)
project(mozc_jni LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

option(HAVE_EXTERNAL_LIBMOZC "Link upstream Google Mozc prebuilt static libraries" OFF)

add_library(mozc_jni SHARED
    mozc_core_engine.cpp
    mozc_jni.cpp
)

target_link_options(mozc_jni PRIVATE "-Wl,-z,max-page-size=16384")

target_include_directories(mozc_jni PRIVATE ${CMAKE_CURRENT_SOURCE_DIR})

if(HAVE_EXTERNAL_LIBMOZC)
    set(MOZC_PREBUILT_DIR "${CMAKE_CURRENT_SOURCE_DIR}/prebuilt/${ANDROID_ABI}")
    if(EXISTS "${MOZC_PREBUILT_DIR}/libmozc_engine.a")
        target_compile_definitions(mozc_jni PRIVATE HAVE_EXTERNAL_LIBMOZC=1)
        target_include_directories(mozc_jni PRIVATE "${CMAKE_CURRENT_SOURCE_DIR}/prebuilt/include")
        target_link_libraries(mozc_jni PRIVATE "${MOZC_PREBUILT_DIR}/libmozc_engine.a")
    endif()
endif()

find_library(log-lib log)
target_link_libraries(mozc_jni PRIVATE ${log-lib} z)
