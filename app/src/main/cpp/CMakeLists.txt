cmake_minimum_required(VERSION 3.22.1)
project(echojdsp C)

# libjamesdsp (JamesDSP) —— 源清单与上游 Android.mk 保持一致
set(JD ${CMAKE_CURRENT_SOURCE_DIR}/jamesdsp)

set(JDSP_SRC
  ${CMAKE_CURRENT_SOURCE_DIR}/jdsp_bridge.c
  ${JD}/cpthread.c
  ${JD}/jdsp/generalDSP/spectralInterpolatorFloat.c
  ${JD}/jdsp/generalDSP/ArbFIRGen.c
  ${JD}/jdsp/Effects/eel2/numericSys/codelet.c
  ${JD}/jdsp/generalDSP/digitalFilters.c
  ${JD}/jdsp/Effects/eel2/numericSys/FFTConvolver.c
  ${JD}/jdsp/generalDSP/TwoStageFFTConvolver.c
  ${JD}/jdsp/generalDSP/interpolation.c
  ${JD}/jdsp/generalDSP/generalProg.c
  ${JD}/jdsp/Effects/vdc.c
  ${JD}/jdsp/Effects/vacuumTube.c
  ${JD}/jdsp/Effects/stereoEnhancement.c
  ${JD}/jdsp/Effects/reverb.c
  ${JD}/jdsp/Effects/liveprogWrapper.c
  ${JD}/jdsp/Effects/multimodalEQ.c
  ${JD}/jdsp/Effects/dynamic.c
  ${JD}/jdsp/Effects/dbb.c
  ${JD}/jdsp/Effects/convolver1D.c
  ${JD}/jdsp/Effects/crossfeed.c
  ${JD}/jdsp/Effects/bs2b.c
  ${JD}/jdsp/Effects/arbEqConv.c
  ${JD}/jdsp/Effects/eel2/numericSys/libsamplerate/samplerate.c
  ${JD}/jdsp/Effects/eel2/numericSys/libsamplerate/src_sinc.c
  ${JD}/jdsp/Effects/eel2/numericSys/libsamplerate/src_linear.c
  ${JD}/jdsp/Effects/eel2/numericSys/FilterDesign/generalFdesign.c
  ${JD}/jdsp/Effects/eel2/numericSys/FilterDesign/cos_fib_paraunitary.c
  ${JD}/jdsp/Effects/eel2/numericSys/FilterDesign/polyphaseFilterbank.c
  ${JD}/jdsp/Effects/eel2/numericSys/FilterDesign/polyphaseASRC.c
  ${JD}/jdsp/Effects/eel2/numericSys/FilterDesign/eqnerror.c
  ${JD}/jdsp/Effects/eel2/numericSys/FilterDesign/firls.c
  ${JD}/jdsp/Effects/eel2/numericSys/SolveLinearSystem/inv.c
  ${JD}/jdsp/Effects/eel2/numericSys/SolveLinearSystem/pinv.c
  ${JD}/jdsp/Effects/eel2/numericSys/SolveLinearSystem/mldivide.c
  ${JD}/jdsp/Effects/eel2/numericSys/SolveLinearSystem/mrdivide.c
  ${JD}/jdsp/Effects/eel2/numericSys/SolveLinearSystem/qr_fact.c
  ${JD}/jdsp/Effects/eel2/numericSys/solvopt.c
  ${JD}/jdsp/Effects/eel2/numericSys/cpoly.c
  ${JD}/jdsp/Effects/eel2/numericSys/MersenneTwister.c
  ${JD}/jdsp/Effects/eel2/numericSys/quadprog.c
  ${JD}/jdsp/Effects/eel2/numericSys/HPFloat/atox.c
  ${JD}/jdsp/Effects/eel2/numericSys/HPFloat/constant.c
  ${JD}/jdsp/Effects/eel2/numericSys/HPFloat/cxaop.c
  ${JD}/jdsp/Effects/eel2/numericSys/HPFloat/cxbasic.c
  ${JD}/jdsp/Effects/eel2/numericSys/HPFloat/cxconstant.c
  ${JD}/jdsp/Effects/eel2/numericSys/HPFloat/cxconvf.c
  ${JD}/jdsp/Effects/eel2/numericSys/HPFloat/cxexp.c
  ${JD}/jdsp/Effects/eel2/numericSys/HPFloat/cxhypb.c
  ${JD}/jdsp/Effects/eel2/numericSys/HPFloat/cxidiv.c
  ${JD}/jdsp/Effects/eel2/numericSys/HPFloat/cxpow.c
  ${JD}/jdsp/Effects/eel2/numericSys/HPFloat/cxprcmp.c
  ${JD}/jdsp/Effects/eel2/numericSys/HPFloat/cxtrig.c
  ${JD}/jdsp/Effects/eel2/numericSys/HPFloat/hpaconf.c
  ${JD}/jdsp/Effects/eel2/numericSys/HPFloat/prcxpr.c
  ${JD}/jdsp/Effects/eel2/numericSys/HPFloat/print.c
  ${JD}/jdsp/Effects/eel2/numericSys/HPFloat/prxpr.c
  ${JD}/jdsp/Effects/eel2/numericSys/HPFloat/sfmod.c
  ${JD}/jdsp/Effects/eel2/numericSys/HPFloat/shift.c
  ${JD}/jdsp/Effects/eel2/numericSys/HPFloat/xadd.c
  ${JD}/jdsp/Effects/eel2/numericSys/HPFloat/xchcof.c
  ${JD}/jdsp/Effects/eel2/numericSys/HPFloat/xdiv.c
  ${JD}/jdsp/Effects/eel2/numericSys/HPFloat/xevtch.c
  ${JD}/jdsp/Effects/eel2/numericSys/HPFloat/xexp.c
  ${JD}/jdsp/Effects/eel2/numericSys/HPFloat/xfmod.c
  ${JD}/jdsp/Effects/eel2/numericSys/HPFloat/xfrac.c
  ${JD}/jdsp/Effects/eel2/numericSys/HPFloat/xhypb.c
  ${JD}/jdsp/Effects/eel2/numericSys/HPFloat/xivhypb.c
  ${JD}/jdsp/Effects/eel2/numericSys/HPFloat/xivtrg.c
  ${JD}/jdsp/Effects/eel2/numericSys/HPFloat/xlog.c
  ${JD}/jdsp/Effects/eel2/numericSys/HPFloat/xmul.c
  ${JD}/jdsp/Effects/eel2/numericSys/HPFloat/xneg.c
  ${JD}/jdsp/Effects/eel2/numericSys/HPFloat/xprcmp.c
  ${JD}/jdsp/Effects/eel2/numericSys/HPFloat/xpwr.c
  ${JD}/jdsp/Effects/eel2/numericSys/HPFloat/xsigerr.c
  ${JD}/jdsp/Effects/eel2/numericSys/HPFloat/xsqrt.c
  ${JD}/jdsp/Effects/eel2/numericSys/HPFloat/xtodbl.c
  ${JD}/jdsp/Effects/eel2/numericSys/HPFloat/xtoflt.c
  ${JD}/jdsp/Effects/eel2/numericSys/HPFloat/xtrig.c
  ${JD}/jdsp/Effects/eel2/s_str.c
  ${JD}/jdsp/Effects/eel2/fft.c
  ${JD}/jdsp/Effects/eel2/nseel-compiler.c
  ${JD}/jdsp/Effects/eel2/nseel-ram.c
  ${JD}/jdsp/Effects/eel2/y.tab.c
  ${JD}/jdsp/binaryBlobs.c
  ${JD}/jdsp/jdspController.c
  ${JD}/jamesdsp.c
)

add_library(echojdsp SHARED ${JDSP_SRC})

target_include_directories(echojdsp PRIVATE ${JD} ${JD}/jdsp)

# 与上游 Android.mk 相同的编译选项
target_compile_options(echojdsp PRIVATE
  -Ofast
  -ffunction-sections
  -fdata-sections
  -ftree-vectorize
  -fvisibility=hidden
  -DJAMESDSP_REFERENCE_IMPL
)

# libjamesdsp 是 2019 年前后的老 C 代码（K&R 风格、隐式声明、跨指针类型），
# NDK r27 的 clang 18 默认把 C99 违规当硬错误。这些诊断只关错误级别，
# 不影响代码生成语义（隐式 int 仍按 int、隐式声明仍按旧式原型解析）。
target_compile_options(echojdsp PRIVATE
  -Wno-implicit-int
  -Wno-implicit-function-declaration
  -Wno-incompatible-function-pointer-types
  -Wno-incompatible-pointer-types
  -Wno-int-conversion
  -Wno-return-type
  -Wno-pointer-sign
  -Wno-discarded-qualifiers
  -Wno-tautological-constant-out-of-range-compare
  -Wno-unused-value
)
if(ANDROID_ABI STREQUAL "armeabi-v7a")
  target_compile_options(echojdsp PRIVATE -march=armv7-a -mfpu=neon)
elseif(ANDROID_ABI STREQUAL "arm64-v8a")
  target_compile_options(echojdsp PRIVATE -march=armv8-a)
endif()

target_link_options(echojdsp PRIVATE
  -Wl,--gc-sections
  -Wl,--exclude-libs,ALL
  # NDK r27 默认未开 16KB 页对齐（r28 起默认），targetSdk 36 需要
  -Wl,-z,max-page-size=16384
)
target_link_libraries(echojdsp PRIVATE log)
