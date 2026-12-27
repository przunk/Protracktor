cmake_minimum_required(VERSION 3.22)
project(protracktor_native C CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Oboe reaches CMake as a prefab package unpacked from an AAR, which only the Gradle build does.
# Configuring the backends alone is a much faster way to check that a newly vendored decoder
# compiles, so that path stays supported -- pass -DPROTRACKTOR_BUILD_ENGINE=OFF for it. An explicit
# option rather than sniffing for Gradle: a build that guesses which mode it is in guesses wrong
# eventually, and silently.
option(PROTRACKTOR_BUILD_ENGINE "Build the JNI engine (needs Oboe from Gradle)" ON)

# **A decoder is not built without our patches.** The sources are fetched, not kept in git, so a tree fetched
# before a patch was added looks complete and lacks it. scripts/fetch-native-deps.sh writes down what it applied.
file(GLOB PROTRACKTOR_PATCHED LIST_DIRECTORIES true "${CMAKE_CURRENT_SOURCE_DIR}/patches/*")
foreach(patched ${PROTRACKTOR_PATCHED})
    get_filename_component(name "${patched}" NAME)
    file(GLOB patches "${patched}/*.patch")
    list(SORT patches)
    set(wanted "")
    foreach(patch ${patches})
        file(SHA256 "${patch}" sum)
        get_filename_component(patch_name "${patch}" NAME)
        string(APPEND wanted "${sum}  ${patch_name}\n")
        set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS "${patch}")
    endforeach()
    set(applied "")
    set(applied_file "${CMAKE_CURRENT_SOURCE_DIR}/vendor/${name}/.protracktor-patches")
    if(EXISTS "${applied_file}")
        file(READ "${applied_file}" applied)
        set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS "${applied_file}")
    endif()
    if(NOT applied STREQUAL wanted)
        message(FATAL_ERROR "native/vendor/${name} lacks our patches. Run ./scripts/fetch-native-deps.sh")
    endif()
endforeach()

# lhasa first: it is not a decoder and nothing here plays an LHA file, but ZXTune's `.ym`/`.vtx`
# path links against it and the UnExoticA catalogue will want its archive reader. Built whatever
# `PROTRACKTOR_WITH_ZXTUNE` says, because the second use does not depend on the first.
add_subdirectory(lhasa)

add_subdirectory(backends/libopenmpt)
add_subdirectory(backends/sc68)
add_subdirectory(backends/asap)
add_subdirectory(backends/gme)
add_subdirectory(backends/sidplayfp)
add_subdirectory(backends/hively)
add_subdirectory(backends/minimp3)
add_subdirectory(backends/usf)
# UADE is a second process, not a library, so it is Android-only: `fork` and `exec` do not exist
# in WebAssembly. Off by default for that reason -- the browser build asks for nothing and the
# Gradle build turns it on. `docs/PLAN_FORMATS.md` §4 has why the process model settles it.
option(PROTRACKTOR_WITH_UADE "Build the Amiga custom-format decoder (needs fork/exec)" OFF)
if(PROTRACKTOR_WITH_UADE)
    add_subdirectory(backends/uade)
endif()
# ZXTune is optional for the opposite reason to UADE: not a process model, but a compiler.
# Emscripten's libc++ rejects `lexic_analysis.cpp`, and patching it means forking a library §3 of
# docs/ARCHITECTURE.md says we do not fork. On by default, so Android is unchanged; the web build
# turns it off.
option(PROTRACKTOR_WITH_ZXTUNE "Build the ZX Spectrum decoder" ON)
if(PROTRACKTOR_WITH_ZXTUNE)
    add_subdirectory(backends/zxtune)
endif()

if(PROTRACKTOR_BUILD_ENGINE)
    add_subdirectory(engine)
endif()

# The engine on the host, driving UADE. `engine.cpp` compiled unchanged with the host compiler, the
# way the web build compiles it with Emscripten -- so our code around a backend runs before a phone
# is asked to, rather than being tried there first (`native/probe/engine/uade_drive.cpp`).
option(PROTRACKTOR_BUILD_HOST_PROBE "Build the host driver for UADE through the real engine" OFF)
if(PROTRACKTOR_BUILD_HOST_PROBE)
    add_executable(uade-drive probe/engine/uade_drive.cpp engine/engine.cpp)
    target_include_directories(uade-drive PRIVATE engine)
    target_compile_options(uade-drive PRIVATE -fexceptions -frtti)
    target_link_libraries(uade-drive PRIVATE openmpt sc68 asap gme::gme sidplayfp hively minimp3 usf
                          $<$<BOOL:${PROTRACKTOR_WITH_ZXTUNE}>:zxtune> uade_frontend lhasa pthread)
    add_dependencies(uade-drive uadecore)
    # The same engine, given files with damage in them (`scripts/probe-damaged-files.sh`).
    get_target_property(uade_drive_links uade-drive LINK_LIBRARIES)
    add_executable(damaged-files EXCLUDE_FROM_ALL probe/engine/damaged_files.cpp engine/engine.cpp)
    target_include_directories(damaged-files PRIVATE engine)
    target_compile_options(damaged-files PRIVATE -fexceptions -frtti)
    target_link_libraries(damaged-files PRIVATE ${uade_drive_links})
    add_dependencies(damaged-files uadecore)
    # sc68's 68000 reaches the address registers through the data registers' array on purpose.
    target_compile_options(sc68 PRIVATE -fno-sanitize=bounds)
endif()
