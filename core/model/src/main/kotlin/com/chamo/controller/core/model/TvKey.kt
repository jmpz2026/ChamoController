package com.chamo.controller.core.model

/**
 * Tecla neutra de mando, independiente de marca.
 *
 * Cada adapter traduce estos valores a su codificacion propia:
 * Android TV -> RemoteKeyCode (espejo de android.view.KeyEvent),
 * Roku -> nombres ECP ("Up", "Home"), Samsung -> "KEY_UP", LG -> URIs SSAP.
 * Si una marca no soporta una tecla, no la mapea y la UI la deshabilita.
 */
enum class TvKey {
    DPAD_UP,
    DPAD_DOWN,
    DPAD_LEFT,
    DPAD_RIGHT,
    DPAD_CENTER,

    BACK,
    HOME,
    MENU,
    INFO,
    GUIDE,

    VOLUME_UP,
    VOLUME_DOWN,
    MUTE,

    CHANNEL_UP,
    CHANNEL_DOWN,

    MEDIA_PLAY_PAUSE,
    MEDIA_PLAY,
    MEDIA_PAUSE,
    MEDIA_STOP,
    MEDIA_NEXT,
    MEDIA_PREVIOUS,
    MEDIA_REWIND,
    MEDIA_FAST_FORWARD,
    MEDIA_RECORD,

    POWER,
    INPUT_SOURCE,
    INPUT_HDMI_1,
    INPUT_HDMI_2,
    INPUT_HDMI_3,
    INPUT_HDMI_4,

    SEARCH,
    ASSISTANT,
    SETTINGS,

    NUM_0,
    NUM_1,
    NUM_2,
    NUM_3,
    NUM_4,
    NUM_5,
    NUM_6,
    NUM_7,
    NUM_8,
    NUM_9,

    COLOR_RED,
    COLOR_GREEN,
    COLOR_YELLOW,
    COLOR_BLUE,
}
