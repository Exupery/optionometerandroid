package com.optionometer.core.strategy

/** Registry of the strategies the app can screen for, in home-screen order. */
object Strategies {
    val all: List<Strategy> = listOf(BullPutSpreadStrategy, NakedPutStrategy)

    fun byId(id: String): Strategy = all.firstOrNull { it.id == id }
        ?: throw IllegalArgumentException("Unknown strategy: $id")
}
