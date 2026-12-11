#
# Copyright 2024 The Android Open Source Project
#
# Licensed under the Apache License, Version 2.0 (the "License");
# you may not use this file except in compliance with the License.
# You may obtain a copy of the License at
#
#      http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.
#

cmake_minimum_required(VERSION 3.21.0 FATAL_ERROR)

# Enable C++11 features.
set(CMAKE_CXX_STANDARD 11)

# Define project name for your JNI module
project(libflacJNI C CXX)

set(libflac_jni_root "${CMAKE_CURRENT_SOURCE_DIR}")

# Build libflac.
include(FetchContent)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(BUILD_PROGRAMS OFF CACHE BOOL "" FORCE)
set(BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(BUILD_TESTING OFF CACHE BOOL "" FORCE)
set(BUILD_CXXLIBS OFF CACHE BOOL "" FORCE)
set(WITH_OGG OFF CACHE BOOL "" FORCE)
set(INSTALL_MANPAGES OFF CACHE BOOL "" FORCE)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
FetchContent_Declare(flac
    URL https://codeload.github.com/xiph/flac/tar.gz/1507800de4b70e21be71f38caa0d9079d0bc6e45
    URL_HASH SHA256=d80ef5facdb21972efe91774da03d6b9abf216aa17093d740fcc411cd8afbb41)
# Bionic exposes fseeko through the stdio header at API 24+. A bare
# symbol probe can miss the 32-bit large-file redirect.
if(ANDROID AND CMAKE_SYSTEM_VERSION VERSION_GREATER_EQUAL 24)
    set(HAVE_FSEEKO 1 CACHE INTERNAL "")
endif()
FetchContent_MakeAvailable(flac)

# Build libflacJNI.
add_library(flacJNI
            SHARED
            flac_jni.cc
            flac_parser.cc)

# Add the include directory from libflac.
include_directories("${flac_SOURCE_DIR}/include")

# Locate NDK log library.
find_library(android_log_lib log)

# Link libflacJNI against used libraries.
target_link_libraries(flacJNI
                      PRIVATE android
                      PRIVATE FLAC
                      PRIVATE ${android_log_lib})
