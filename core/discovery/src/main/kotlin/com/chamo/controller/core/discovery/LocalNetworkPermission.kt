package com.chamo.controller.core.discovery

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/**
 * Permiso de acceso a la red local.
 *
 * Android 16 lo introdujo como opcional y Android 17 (API 37) lo exige a las apps que
 * apuntan a targetSdk 37 o superior. Sin el, las conexiones TCP a la LAN dan timeout y
 * las UDP dan EPERM: exactamente lo que un usuario interpretaria como "mi TV no aparece".
 * Por eso conviene distinguir el caso y decirselo.
 */
object LocalNetworkPermission {

    /** API 37 = Android 17. La constante con nombre puede no existir aun en todas las SDK. */
    private const val ANDROID_17 = 37

    const val PERMISSION: String = Manifest.permission.ACCESS_LOCAL_NETWORK

    /** true si en este dispositivo el sistema realmente lo aplica. */
    fun isEnforced(): Boolean = Build.VERSION.SDK_INT >= ANDROID_17

    fun isGranted(context: Context): Boolean =
        !isEnforced() ||
            context.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED

    /** Lo que hay que pedir en runtime; vacio si esta version no lo exige. */
    fun required(): Array<String> = if (isEnforced()) arrayOf(PERMISSION) else emptyArray()
}
