cmake_minimum_required(VERSION 3.0)

project(lucky-bridge C)

get_filename_component(GIT_ROOT "${CMAKE_CURRENT_SOURCE_DIR}/../.." ABSOLUTE)

execute_process(
  COMMAND git log -1 --format=%H
  WORKING_DIRECTORY ${GIT_ROOT}
  OUTPUT_VARIABLE COMMIT_HASH_FULL
  OUTPUT_STRIP_TRAILING_WHITESPACE
)
if(COMMIT_HASH_FULL)
  string(SUBSTRING "${COMMIT_HASH_FULL}" 0 7 COMMIT_HASH)
else()
  set(COMMIT_HASH "unknown")
endif()
message(STATUS "git hash= ${COMMIT_HASH}")

execute_process(
  COMMAND git rev-parse --abbrev-ref HEAD
  WORKING_DIRECTORY ${GIT_ROOT}
  OUTPUT_VARIABLE CURRENT_BRANCH
  OUTPUT_STRIP_TRAILING_WHITESPACE
)
if(NOT CURRENT_BRANCH OR CURRENT_BRANCH STREQUAL "HEAD")
  set(CURRENT_BRANCH "detached")
endif()
message(STATUS "git current branch = ${CURRENT_BRANCH}")

string(TIMESTAMP COMPILE_TIME "%y%m%d")
message(STATUS "compile time = ${COMPILE_TIME}")

set(GIT_VERSION "${CURRENT_BRANCH}_${COMMIT_HASH}_${COMPILE_TIME}")
message(STATUS "version info = ${GIT_VERSION}")

configure_file(${CMAKE_CURRENT_SOURCE_DIR}/version.h.in ${CMAKE_CURRENT_BINARY_DIR}/version.h @ONLY)
include_directories(${CMAKE_CURRENT_BINARY_DIR})

set(CMAKE_POSITION_INDEPENDENT_CODE on)
set(CMAKE_C_FLAGS_RELEASE "${CMAKE_C_FLAGS_RELEASE} -O3")

set(GO_OUTPUT_BASE ${GO_OUTPUT}/${FLAVOR_NAME})

if ("${CMAKE_BUILD_TYPE}" STREQUAL "Debug")
    set(GO_OUTPUT_BASE "${GO_OUTPUT_BASE}Debug")
elseif ("${CMAKE_BUILD_TYPE}" STREQUAL "Release")
    set(GO_OUTPUT_BASE "${GO_OUTPUT_BASE}Release")
elseif ("${CMAKE_BUILD_TYPE}" STREQUAL "RelWithDebInfo")
    set(GO_OUTPUT_BASE "${GO_OUTPUT_BASE}Release")
else ()
    message(FATAL_ERROR "Unknown build type ${CMAKE_BUILD_TYPE}")
endif ()

include_directories("${GO_OUTPUT_BASE}/${CMAKE_ANDROID_ARCH_ABI}")
include_directories("${GO_SOURCE}")

link_directories("${GO_OUTPUT_BASE}/${CMAKE_ANDROID_ARCH_ABI}")

add_library(bridge SHARED main.c jni_helper.c bridge_helper.c)
target_link_libraries(bridge log lucky)
