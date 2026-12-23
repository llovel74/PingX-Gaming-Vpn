package com.example.ui.navigation

import kotlinx.serialization.Serializable

sealed interface AppRoute {
    @Serializable
    data object Dashboard : AppRoute

    @Serializable
    data object CodmMode : AppRoute

    @Serializable
    data object Servers : AppRoute

    @Serializable
    data object Diagnostics : AppRoute

    @Serializable
    data class TunnelDetail(val tunnelId: Long) : AppRoute

    @Serializable
    data class TunnelEditor(
        val tunnelId: Long? = null,
        val initialRawConfig: String? = null,
        val initialName: String? = null
    ) : AppRoute
}
