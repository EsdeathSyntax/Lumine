cmake_minimum_required(VERSION 3.18)
project(LumineNative LANGUAGES C CXX)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
set(LUAU_BUILD_CLI OFF CACHE BOOL "" FORCE)
set(LUAU_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LUAU_BUILD_WEB OFF CACHE BOOL "" FORCE)
find_package(JNI REQUIRED)
include(FetchContent)
set(LUAU_SOURCE_DIR "" CACHE PATH "Optional local Luau source checkout")
if(LUAU_SOURCE_DIR)
    add_subdirectory("${LUAU_SOURCE_DIR}" "${CMAKE_CURRENT_BINARY_DIR}/luau" EXCLUDE_FROM_ALL)
else()
    FetchContent_Declare(luau URL "${CMAKE_CURRENT_SOURCE_DIR}/vendor/luau-0.669.tar.gz" URL_HASH SHA256=f1d804f00d78e26b09fb998350c82d989ee1136e0eeccfbeba2de982a9e47311)
    FetchContent_MakeAvailable(luau)
endif()
add_library(lumine_jni SHARED bridge.cpp)
target_include_directories(lumine_jni PRIVATE ${JNI_INCLUDE_DIRS})
target_link_libraries(lumine_jni PRIVATE Luau.VM Luau.Compiler)
set_target_properties(lumine_jni PROPERTIES
    LIBRARY_OUTPUT_DIRECTORY "${CMAKE_BINARY_DIR}/out"
    RUNTIME_OUTPUT_DIRECTORY "${CMAKE_BINARY_DIR}/out"
    CXX_VISIBILITY_PRESET hidden)
foreach(config DEBUG RELEASE RELWITHDEBINFO MINSIZEREL)
    set_target_properties(lumine_jni PROPERTIES
        LIBRARY_OUTPUT_DIRECTORY_${config} "${CMAKE_BINARY_DIR}/out"
        RUNTIME_OUTPUT_DIRECTORY_${config} "${CMAKE_BINARY_DIR}/out")
endforeach()
