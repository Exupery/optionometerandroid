package com.optionometer.core.marketdata

import com.optionometer.core.model.OptionContract
import com.optionometer.core.model.Side
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import java.time.Instant
import java.time.LocalDate

/** Parses Market Data's column-oriented JSON responses. */
object MarketDataParser {

    private val json = Json { ignoreUnknownKeys = true }

    fun parseExpirations(body: String): List<LocalDate> {
        val root = parseRoot(body)
        checkStatus(root)
        val dates = root["expirations"] as? JsonArray
            ?: throw MarketDataException(MarketDataException.Kind.BAD_RESPONSE, "Expirations missing from response")
        return dates.mapNotNull { it.stringOrNull()?.let(LocalDate::parse) }.sorted()
    }

    /**
     * Options without a usable implied volatility are dropped (Market Data
     * returns null IV for contracts it can't price), as oomwin does. Missing
     * bids/asks become 0, which the strategies treat as "can't trade".
     */
    fun parseChain(body: String, underlying: String): ChainData {
        val root = parseRoot(body)
        checkStatus(root)

        val strikes = root.column("strike")
        val sides = root.column("side")
        val expirations = root.column("expiration")
        val symbols = root.column("optionSymbol")
        val bids = root.column("bid")
        val asks = root.column("ask")
        val ivs = root.column("iv")
        val deltas = root.column("delta")
        val prices = root.column("underlyingPrice")

        val underlyingPrice = prices.firstNotNullOfOrNull { it.doubleOrNullSafe() }
            ?: throw MarketDataException(MarketDataException.Kind.BAD_RESPONSE, "Underlying price missing from response")

        val options = strikes.indices.mapNotNull { i ->
            val strike = strikes.getOrNull(i)?.doubleOrNullSafe() ?: return@mapNotNull null
            val side = when (sides.getOrNull(i)?.stringOrNull()?.lowercase()) {
                "call" -> Side.CALL
                "put" -> Side.PUT
                else -> return@mapNotNull null
            }
            val expiration = expirations.getOrNull(i)?.longOrNullSafe() ?: return@mapNotNull null
            val iv = ivs.getOrNull(i)?.doubleOrNullSafe() ?: return@mapNotNull null
            if (iv <= 0.0) return@mapNotNull null
            OptionContract(
                symbol = symbols.getOrNull(i)?.stringOrNull().orEmpty(),
                underlying = underlying,
                side = side,
                strike = strike,
                expiration = Instant.ofEpochSecond(expiration),
                bid = bids.getOrNull(i)?.doubleOrNullSafe() ?: 0.0,
                ask = asks.getOrNull(i)?.doubleOrNullSafe() ?: 0.0,
                impliedVolatility = iv,
                delta = deltas.getOrNull(i)?.doubleOrNullSafe() ?: 0.0,
            )
        }
        return ChainData(underlying, underlyingPrice, options)
    }

    /** The `errmsg` of an error body, if it is Market Data JSON. */
    fun errorMessage(body: String): String? = runCatching {
        (json.parseToJsonElement(body).jsonObject["errmsg"])?.stringOrNull()
    }.getOrNull()

    /** The `s` status of a body, if it is Market Data JSON. */
    fun status(body: String): String? = runCatching {
        json.parseToJsonElement(body).jsonObject["s"]?.stringOrNull()
    }.getOrNull()

    private fun parseRoot(body: String): JsonObject = try {
        json.parseToJsonElement(body).jsonObject
    } catch (e: Exception) {
        throw MarketDataException(MarketDataException.Kind.BAD_RESPONSE, "Unreadable response from Market Data", e)
    }

    private fun checkStatus(root: JsonObject) {
        when (root["s"]?.stringOrNull()) {
            "ok" -> Unit
            "no_data" -> throw MarketDataException(MarketDataException.Kind.NO_DATA, "No data returned")
            "error" -> throw MarketDataException(
                MarketDataException.Kind.API_ERROR,
                root["errmsg"]?.stringOrNull() ?: "Market Data returned an error",
            )
            else -> throw MarketDataException(MarketDataException.Kind.BAD_RESPONSE, "Unexpected response status")
        }
    }

    private fun JsonObject.column(name: String): List<JsonElement> = (this[name] as? JsonArray) ?: emptyList()

    private fun JsonElement.stringOrNull(): String? = (this as? JsonPrimitive)?.contentOrNull
    private fun JsonElement.doubleOrNullSafe(): Double? = (this as? JsonPrimitive)?.doubleOrNull
    private fun JsonElement.longOrNullSafe(): Long? =
        (this as? JsonPrimitive)?.let { it.longOrNull ?: it.doubleOrNull?.toLong() }
}
