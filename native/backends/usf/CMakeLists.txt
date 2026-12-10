# LazyUSF2 from the pinned ZXTune checkout. Use its portable interpreter on every ABI.
set(LAZYUSF "${CMAKE_CURRENT_SOURCE_DIR}/../../vendor/zxtune/3rdparty/lazyusf2")
if(NOT EXISTS "${LAZYUSF}/usf/usf.c")
    message(FATAL_ERROR "LazyUSF2 is missing. Run ./scripts/fetch-zxtune.py.")
endif()

# The source list is the one in ZXTune's LazyUSF2 Makefile, without its optional debugger.
set(LAZYUSF_SOURCES
    ai/ai_controller api/callbacks main/main main/rom main/savestates main/util memory/memory
    pi/cart_rom pi/pi_controller r4300/cached_interp r4300/cp0 r4300/cp1 r4300/exception
    r4300/interupt r4300/mi_controller r4300/r4300 r4300/r4300_core r4300/recomp
    r4300/reset r4300/tlb r4300/pure_interp rdp/rdp_core ri/rdram ri/rdram_detection_hack
    ri/ri_controller rsp/rsp_core rsp_hle/alist rsp_hle/alist_audio rsp_hle/alist_naudio
    rsp_hle/alist_nead rsp_hle/audio rsp_hle/cicx105 rsp_hle/hle rsp_hle/hvqm rsp_hle/jpeg
    rsp_hle/memory rsp_hle/mp3 rsp_hle/musyx rsp_hle/plugin rsp_hle/re2 rsp_lle/rsp si/cic
    si/game_controller si/n64_cic_nus_6105 si/pif si/si_controller usf/usf usf/resampler
    vi/vi_controller
)
list(TRANSFORM LAZYUSF_SOURCES PREPEND "${LAZYUSF}/")
list(TRANSFORM LAZYUSF_SOURCES APPEND ".c")
add_library(lazyusf2 STATIC ${LAZYUSF_SOURCES})
set_target_properties(lazyusf2 PROPERTIES C_STANDARD 99 POSITION_INDEPENDENT_CODE ON)
target_include_directories(lazyusf2 PUBLIC "${LAZYUSF}" PRIVATE "${LAZYUSF}/usf")
target_compile_definitions(lazyusf2 PRIVATE NO_TRIMMING)
target_compile_options(lazyusf2 PRIVATE -w -include "${CMAKE_CURRENT_SOURCE_DIR}/execution_limit.h")
if(EMSCRIPTEN)
    target_compile_options(lazyusf2 PRIVATE -sUSE_ZLIB=1)
    target_link_options(lazyusf2 INTERFACE -sUSE_ZLIB=1)
else()
    target_link_libraries(lazyusf2 PRIVATE z)
endif()

add_library(usf STATIC usf_backend.cpp)
set_target_properties(usf PROPERTIES POSITION_INDEPENDENT_CODE ON)
target_include_directories(usf PRIVATE ../../engine)
target_compile_options(usf PRIVATE -Wall -Wextra -fexceptions -frtti)
target_link_libraries(usf PRIVATE lazyusf2)
