# mh4n_services_dsp: the dsp::DSP service, the audio frame timer and --capture-dsp (N1-18). The model
# of the DSP is mh4n_audio. (MH4U-Project Zax, beta 0.1.0: the DSP that sounds is mh4n_dsp_hle, N3-11.)
mh4n_module(
    SOURCES
        dsp_capture.cpp
        dsp_dsp.cpp
    DEPENDS
        mh4n_audio
        mh4n_dsp_hle
        mh4n_ipc
        mh4n_kernel
        mh4n_memory
        mh4n_runtime
    THIRD_PARTY
        mh4n_fmt
)
target_include_directories(mh4n_services_dsp PRIVATE "${CMAKE_CURRENT_SOURCE_DIR}")
# MH4U-Project Zax (APK 98): the menu's reverb after the DSP's mix (zax_motor/audio/reverberacion.cpp), compiled here as
# the RomFS source is in mh4n_services_fs
target_include_directories(mh4n_services_dsp PRIVATE "${MH4N_SRC_DIR}/../../..")
target_sources(mh4n_services_dsp PRIVATE "${MH4N_SRC_DIR}/../../../zax_motor/audio/reverberacion.cpp")
