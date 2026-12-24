package com.seekit.siz

import java.net.HttpURLConnection
import java.net.URL
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs

/**
 * Live crypto prices via CoinGecko's keyless public API, so "bitcoin price" never depends on whether a
 * DuckDuckGo snippet happens to contain a figure. Detection, parsing and formatting are pure and unit-tested;
 * only [answerFor] touches the network, and any failure returns null so the caller falls back to web search.
 */
object CryptoClient {

    data class Coin(val id: String, val name: String, val symbol: String)
    data class Price(val inr: Double?, val usd: Double?, val inrChange24h: Double?, val usdChange24h: Double?)

    /** Spoken name/symbol -> CoinGecko id. Symbols are matched as whole words only. */
    private val coins: List<Pair<Coin, List<String>>> = listOf(
        Coin("bitcoin", "Bitcoin", "BTC") to listOf("bitcoin", "btc"),
        Coin("ethereum", "Ethereum", "ETH") to listOf("ethereum", "ether", "eth"),
        Coin("solana", "Solana", "SOL") to listOf("solana", "sol"),
        Coin("dogecoin", "Dogecoin", "DOGE") to listOf("dogecoin", "doge"),
        Coin("ripple", "XRP", "XRP") to listOf("ripple", "xrp"),
        Coin("cardano", "Cardano", "ADA") to listOf("cardano", "ada"),
        Coin("binancecoin", "BNB", "BNB") to listOf("binance coin", "bnb"),
        Coin("polygon-ecosystem-token", "Polygon", "POL") to listOf("polygon", "matic", "pol"),
        Coin("litecoin", "Litecoin", "LTC") to listOf("litecoin", "ltc"),
        Coin("tron", "Tron", "TRX") to listOf("tron", "trx"),
    )

    private val priceIntent = Regex(
        """\b(price|prices|cost|worth|how much|rate|trading|value|inr|rupees?|usd|dollars?)\b|₹|\$""",
        RegexOption.IGNORE_CASE,
    )
    private val deviceAction = Regex(
        """\b(open|launch|buy|sell|send|transfer|play|install|download)\b""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * The coin a price question is about, or null. Requires price intent: "bitcoin news" and
     * "open the bitcoin app" are not price questions and stay with search/planner.
     */
    fun detect(raw: String): Coin? {
        val text = raw.lowercase(Locale.ROOT)
        if (deviceAction.containsMatchIn(text)) return null
        if (!priceIntent.containsMatchIn(text)) return null
        return coins.firstOrNull { (_, aliases) ->
            aliases.any { alias -> Regex("""\b${Regex.escape(alias)}\b""").containsMatchIn(text) }
        }?.first
    }

    /** "inr", "usd", or null when the user did not name a currency (show both). */
    fun currency(raw: String): String? {
        val text = raw.lowercase(Locale.ROOT)
        return when {
            Regex("""\b(usd|dollars?)\b|\$""").containsMatchIn(text) -> "usd"
            Regex("""\b(inr|rupees?)\b|₹""").containsMatchIn(text) -> "inr"
            else -> null
        }
    }

    /**
     * Parses CoinGecko `simple/price` JSON for one coin, e.g.
     * `{"bitcoin":{"inr":8123456,"usd":97000.5,"inr_24h_change":-1.25,"usd_24h_change":-1.1}}`.
     * Regex-scoped to the coin's own object so a multi-coin payload cannot cross-read figures.
     */
    fun parse(json: String, coinId: String): Price? {
        val start = json.indexOf("\"$coinId\"")
        if (start < 0) return null
        val open = json.indexOf('{', start)
        if (open < 0) return null
        val close = json.indexOf('}', open)
        if (close < 0) return null
        val body = json.substring(open, close)
        fun number(key: String): Double? =
            Regex(""""$key"\s*:\s*(-?[0-9]+(?:\.[0-9]+)?(?:[eE][+-]?[0-9]+)?)""")
                .find(body)?.groupValues?.get(1)?.toDoubleOrNull()
        val price = Price(number("inr"), number("usd"), number("inr_24h_change"), number("usd_24h_change"))
        return price.takeIf { it.inr != null || it.usd != null }
    }

    /** Human answer, e.g. "Bitcoin is ₹81,23,456 ($97,001) right now, down 1.3% in 24 hours. (CoinGecko)". */
    fun format(coin: Coin, price: Price, currency: String? = null): String? {
        val inr = price.inr?.let { "₹" + grouped(it, Locale("en", "IN")) }
        val usd = price.usd?.let { "$" + grouped(it, Locale.US) }
        val main: String
        val change: Double?
        when (currency) {
            "usd" -> { main = usd ?: return null; change = price.usdChange24h }
            "inr" -> { main = inr ?: return null; change = price.inrChange24h }
            else -> {
                main = when {
                    inr != null && usd != null -> "$inr ($usd)"
                    inr != null -> inr
                    usd != null -> usd
                    else -> return null
                }
                change = price.inrChange24h ?: price.usdChange24h
            }
        }
        val movement = change?.takeIf { abs(it) >= 0.05 }?.let {
            ", ${if (it > 0) "up" else "down"} ${oneDecimal(abs(it))}% in 24 hours"
        } ?: ""
        return "${coin.name} is $main right now$movement. (CoinGecko)"
    }

    /**
     * Network fast path: a formatted live price, or null when the question is not a crypto price question
     * or CoinGecko is unreachable/rate-limited. Never throws; caller falls back to search.
     */
    fun answerFor(query: String): String? {
        val coin = detect(query) ?: return null
        val json = runCatching {
            val url = "https://api.coingecko.com/api/v3/simple/price?ids=${coin.id}" +
                "&vs_currencies=inr,usd&include_24hr_change=true"
            val connection = URL(url).openConnection() as HttpURLConnection
            try {
                connection.requestMethod = "GET"
                connection.connectTimeout = 5_000
                connection.readTimeout = 7_000
                connection.setRequestProperty("Accept", "application/json")
                connection.setRequestProperty("User-Agent", "Siz/0.9 (Android)")
                if (connection.responseCode !in 200..299) return@runCatching null
                connection.inputStream.bufferedReader().use { it.readText() }
            } finally {
                connection.disconnect()
            }
        }.getOrNull() ?: return null
        val price = parse(json, coin.id) ?: return null
        return format(coin, price, currency(query))
    }

    /** Whole units for large prices, paise/cents only when the figure is small enough for them to matter. */
    private fun grouped(value: Double, locale: Locale): String {
        val format = NumberFormat.getNumberInstance(locale)
        format.maximumFractionDigits = if (abs(value) >= 100) 0 else 2
        format.minimumFractionDigits = 0
        return format.format(value)
    }

    private fun oneDecimal(value: Double): String = String.format(Locale.US, "%.1f", value)
}
