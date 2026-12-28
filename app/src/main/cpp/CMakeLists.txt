cmake_minimum_required(VERSION 3.22.1)
project("croply_native" LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

add_library(croply_native SHARED croply_native.cpp)

target_compile_options(croply_native PRIVATE
    -O3
    -ffast-math
    -fvisibility=hidden
    -ffunction-sections
    -fdata-sections
    -flto
    -Wall
    -Wextra
    -Wno-unused-parameter
)

target_link_options(croply_native PRIVATE
    -flto
    -Wl,--gc-sections
    -Wl,-z,max-page-size=16384
)

find_library(log-lib log)
find_library(jnigraphics-lib jnigraphics)

target_link_libraries(croply_native
    ${jnigraphics-lib}
    ${log-lib}
)
