package com.chamo.controller.core.model

/** Maquina de estados de la sesion con una TV. */
sealed interface ConnectionState {

    data object Disconnected : ConnectionState

    data class Connecting(val attempt: Int = 1) : ConnectionState

    /**
     * La TV exige emparejar antes de aceptar comandos.
     * [requiresCode] true cuando el usuario debe teclear un codigo mostrado en pantalla
     * (Android TV); false cuando basta aceptar un aviso en la TV (Samsung, LG).
     */
    data class NeedsPairing(val requiresCode: Boolean) : ConnectionState

    data object Connected : ConnectionState

    data class Failed(val error: TvError) : ConnectionState
}

/** Fallos que la UI necesita distinguir para decir algo util. */
sealed interface TvError {

    /** No hay ruta hasta la TV: apagada, otra red, o router aislando clientes. */
    data class Unreachable(val host: String) : TvError

    /** Falta el permiso de red local (ACCESS_LOCAL_NETWORK). Sin esto todo da timeout. */
    data object LocalNetworkPermissionDenied : TvError

    /** Credencial invalida o revocada: hay que volver a emparejar. */
    data object AuthRejected : TvError

    /** Codigo de emparejamiento incorrecto (Android TV devuelve STATUS_BAD_SECRET). */
    data object BadPairingCode : TvError

    /** La TV corto la conexion. */
    data class Disconnected(val reason: String?) : TvError

    /** El adapter no soporta la operacion pedida. */
    data class Unsupported(val what: String) : TvError

    data class Unknown(val message: String?, val cause: Throwable? = null) : TvError
}
