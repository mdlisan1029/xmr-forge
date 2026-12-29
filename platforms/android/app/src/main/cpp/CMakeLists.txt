cmake_minimum_required(VERSION 3.22)
project(xmrforge C CXX ASM)

set(RX ${CMAKE_CURRENT_SOURCE_DIR}/randomx)
set(RANDOMX_SOURCES
  ${RX}/aes_hash.cpp ${RX}/argon2_ref.c ${RX}/argon2_ssse3.c ${RX}/argon2_avx2.c
  ${RX}/bytecode_machine.cpp ${RX}/cpu.cpp ${RX}/dataset.cpp ${RX}/soft_aes.cpp
  ${RX}/virtual_memory.c ${RX}/vm_interpreted.cpp ${RX}/allocator.cpp
  ${RX}/assembly_generator_x86.cpp ${RX}/instruction.cpp ${RX}/randomx.cpp
  ${RX}/superscalar.cpp ${RX}/vm_compiled.cpp ${RX}/vm_interpreted_light.cpp
  ${RX}/argon2_core.c ${RX}/blake2_generator.cpp ${RX}/instructions_portable.cpp
  ${RX}/reciprocal.c ${RX}/virtual_machine.cpp ${RX}/vm_compiled_light.cpp
  ${RX}/blake2/blake2b.c)

if(ANDROID_ABI STREQUAL "arm64-v8a")
  list(APPEND RANDOMX_SOURCES ${RX}/jit_compiler_a64_static.S ${RX}/jit_compiler_a64.cpp)
  add_compile_options(-march=armv8-a+crypto)
  add_definitions(-DHAVE_HWCAP)
elseif(ANDROID_ABI STREQUAL "x86_64")
  list(APPEND RANDOMX_SOURCES ${RX}/jit_compiler_x86.cpp ${RX}/jit_compiler_x86_static.S)
  add_compile_options(-maes -mssse3)
endif()
# armeabi-v7a: portable interpreter path (no JIT), still real RandomX.

add_library(xmrforge SHARED randomx_jni.cpp ${RANDOMX_SOURCES})
target_include_directories(xmrforge PRIVATE ${RX})
target_compile_options(xmrforge PRIVATE -O3)
set_property(TARGET xmrforge PROPERTY CXX_STANDARD 11)
find_library(log-lib log)
target_link_libraries(xmrforge ${log-lib})
