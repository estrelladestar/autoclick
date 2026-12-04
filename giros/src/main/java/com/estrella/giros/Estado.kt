package com.estrella.giros

/** Estado compartido entre el servicio y la pantalla (mismo proceso). */
object Estado {
    @Volatile var texto: String = "Listo. Pulsa el botón para canjear todos los giros."
    @Volatile var corriendo: Boolean = false
}
