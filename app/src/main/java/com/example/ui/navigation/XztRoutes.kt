package com.example.ui.navigation

object XztRoutes {
    const val HOME = "home"
    const val SEARCH = "search"
    const val WATCHLIST = "watchlist"
    const val SOURCES = "sources"
    const val SETTINGS = "settings"
    const val DETAIL = "detail/{titleId}"
    const val PLAYER = "player/{titleId}?restart={restart}"

    fun detailRoute(titleId: String): String = "detail/$titleId"

    fun playerRoute(titleId: String, restart: Boolean = false): String =
        "player/$titleId?restart=$restart"
}
