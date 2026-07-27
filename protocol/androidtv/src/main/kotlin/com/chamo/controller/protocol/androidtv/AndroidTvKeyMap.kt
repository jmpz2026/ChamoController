package com.chamo.controller.protocol.androidtv

import com.chamo.controller.core.model.TvKey
import com.chamo.controller.protocol.androidtv.proto.remote.RemoteKeyCode

/**
 * Traduce teclas neutras a los codigos del protocolo, que son espejo de
 * `android.view.KeyEvent`.
 *
 * Lo que no este en este mapa se considera no soportado y la UI lo deshabilita.
 */
internal object AndroidTvKeyMap {

    private val map: Map<TvKey, RemoteKeyCode> = mapOf(
        TvKey.DPAD_UP to RemoteKeyCode.KEYCODE_DPAD_UP,
        TvKey.DPAD_DOWN to RemoteKeyCode.KEYCODE_DPAD_DOWN,
        TvKey.DPAD_LEFT to RemoteKeyCode.KEYCODE_DPAD_LEFT,
        TvKey.DPAD_RIGHT to RemoteKeyCode.KEYCODE_DPAD_RIGHT,
        TvKey.DPAD_CENTER to RemoteKeyCode.KEYCODE_DPAD_CENTER,

        TvKey.BACK to RemoteKeyCode.KEYCODE_BACK,
        TvKey.HOME to RemoteKeyCode.KEYCODE_HOME,
        TvKey.MENU to RemoteKeyCode.KEYCODE_MENU,
        TvKey.INFO to RemoteKeyCode.KEYCODE_INFO,
        TvKey.GUIDE to RemoteKeyCode.KEYCODE_GUIDE,

        TvKey.VOLUME_UP to RemoteKeyCode.KEYCODE_VOLUME_UP,
        TvKey.VOLUME_DOWN to RemoteKeyCode.KEYCODE_VOLUME_DOWN,
        TvKey.MUTE to RemoteKeyCode.KEYCODE_VOLUME_MUTE,

        TvKey.CHANNEL_UP to RemoteKeyCode.KEYCODE_CHANNEL_UP,
        TvKey.CHANNEL_DOWN to RemoteKeyCode.KEYCODE_CHANNEL_DOWN,

        TvKey.MEDIA_PLAY_PAUSE to RemoteKeyCode.KEYCODE_MEDIA_PLAY_PAUSE,
        TvKey.MEDIA_PLAY to RemoteKeyCode.KEYCODE_MEDIA_PLAY,
        TvKey.MEDIA_PAUSE to RemoteKeyCode.KEYCODE_MEDIA_PAUSE,
        TvKey.MEDIA_STOP to RemoteKeyCode.KEYCODE_MEDIA_STOP,
        TvKey.MEDIA_NEXT to RemoteKeyCode.KEYCODE_MEDIA_NEXT,
        TvKey.MEDIA_PREVIOUS to RemoteKeyCode.KEYCODE_MEDIA_PREVIOUS,
        TvKey.MEDIA_REWIND to RemoteKeyCode.KEYCODE_MEDIA_REWIND,
        TvKey.MEDIA_FAST_FORWARD to RemoteKeyCode.KEYCODE_MEDIA_FAST_FORWARD,
        TvKey.MEDIA_RECORD to RemoteKeyCode.KEYCODE_MEDIA_RECORD,

        TvKey.POWER to RemoteKeyCode.KEYCODE_POWER,
        TvKey.INPUT_SOURCE to RemoteKeyCode.KEYCODE_TV_INPUT,
        TvKey.INPUT_HDMI_1 to RemoteKeyCode.KEYCODE_TV_INPUT_HDMI_1,
        TvKey.INPUT_HDMI_2 to RemoteKeyCode.KEYCODE_TV_INPUT_HDMI_2,
        TvKey.INPUT_HDMI_3 to RemoteKeyCode.KEYCODE_TV_INPUT_HDMI_3,
        TvKey.INPUT_HDMI_4 to RemoteKeyCode.KEYCODE_TV_INPUT_HDMI_4,

        TvKey.SEARCH to RemoteKeyCode.KEYCODE_SEARCH,
        TvKey.ASSISTANT to RemoteKeyCode.KEYCODE_ASSIST,
        TvKey.SETTINGS to RemoteKeyCode.KEYCODE_SETTINGS,

        TvKey.NUM_0 to RemoteKeyCode.KEYCODE_0,
        TvKey.NUM_1 to RemoteKeyCode.KEYCODE_1,
        TvKey.NUM_2 to RemoteKeyCode.KEYCODE_2,
        TvKey.NUM_3 to RemoteKeyCode.KEYCODE_3,
        TvKey.NUM_4 to RemoteKeyCode.KEYCODE_4,
        TvKey.NUM_5 to RemoteKeyCode.KEYCODE_5,
        TvKey.NUM_6 to RemoteKeyCode.KEYCODE_6,
        TvKey.NUM_7 to RemoteKeyCode.KEYCODE_7,
        TvKey.NUM_8 to RemoteKeyCode.KEYCODE_8,
        TvKey.NUM_9 to RemoteKeyCode.KEYCODE_9,

        TvKey.COLOR_RED to RemoteKeyCode.KEYCODE_PROG_RED,
        TvKey.COLOR_GREEN to RemoteKeyCode.KEYCODE_PROG_GREEN,
        TvKey.COLOR_YELLOW to RemoteKeyCode.KEYCODE_PROG_YELLOW,
        TvKey.COLOR_BLUE to RemoteKeyCode.KEYCODE_PROG_BLUE,
    )

    val supportedKeys: Set<TvKey> = map.keys

    operator fun get(key: TvKey): RemoteKeyCode? = map[key]
}
