package com.nava.lifeos.core.skills

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Tiny in-process navigation event bus so voice settings commands ("تنظیمات نوا رو باز کن")
 * can navigate MainActivity cleanly without coupling skills to Compose NavController.
 */
object NavaNavEvents {
    private val _routes = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val routes: SharedFlow<String> = _routes.asSharedFlow()

    fun navigateTo(route: String) {
        _routes.tryEmit(route)
    }
}
