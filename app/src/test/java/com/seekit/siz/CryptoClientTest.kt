package com.seekit.siz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CryptoClientTest {

    @Test fun detectsPriceQuestions() {
        assertEquals("bitcoin", CryptoClient.detect("what is the bitcoin price today")?.id)
        assertEquals("bitcoin", CryptoClient.detect("how much is BTC in rupees")?.id)
        assertEquals("ethereum", CryptoClient.detect("ethereum price in dollars")?.id)
        assertEquals("solana", CryptoClient.detect("sol rate")?.id)
    }

    @Test fun nonPriceMentionsStayWithSearchOrPlanner() {
        assertNull(CryptoClient.detect("bitcoin news today"))
        assertNull(CryptoClient.detect("open the bitcoin app"))
        assertNull(CryptoClient.detect("buy bitcoin"))
        assertNull(CryptoClient.detect("what is the price of Realme P4 Power"))
        // Symbol must be a whole word, not a substring of another word.
        assertNull(CryptoClient.detect("solution price"))
    }

    @Test fun currencyDetection() {
        assertEquals("usd", CryptoClient.currency("bitcoin price in dollars"))
        assertEquals("usd", CryptoClient.currency("btc price $"))
        assertEquals("inr", CryptoClient.currency("bitcoin price in INR"))
        assertNull(CryptoClient.currency("bitcoin price today"))
    }

    @Test fun parsesCoinGeckoPayload() {
        val json = """{"bitcoin":{"inr":8123456,"usd":97000.5,"inr_24h_change":-1.25,"usd_24h_change":-1.1}}"""
        val price = CryptoClient.parse(json, "bitcoin")
        assertEquals(8123456.0, price?.inr ?: -1.0, 0.001)
        assertEquals(97000.5, price?.usd ?: -1.0, 0.001)
        assertEquals(-1.25, price?.inrChange24h ?: 0.0, 0.001)
    }

    @Test fun parseIsScopedToTheCoinAndToleratesGarbage() {
        val json = """{"ethereum":{"inr":300000,"usd":3500},"bitcoin":{"inr":8123456,"usd":97000}}"""
        assertEquals(8123456.0, CryptoClient.parse(json, "bitcoin")?.inr ?: -1.0, 0.001)
        assertNull(CryptoClient.parse("not json", "bitcoin"))
        assertNull(CryptoClient.parse("""{"bitcoin":{}}""", "bitcoin"))
        assertNull(CryptoClient.parse("""{"ethereum":{"inr":1}}""", "bitcoin"))
    }

    @Test fun formatsBothCurrenciesByDefault() {
        val coin = CryptoClient.detect("bitcoin price")!!
        val text = CryptoClient.format(coin, CryptoClient.Price(8123456.0, 97000.5, -1.25, -1.1))
        assertTrue(text!!.contains("Bitcoin is ₹"))
        assertTrue(text.contains("($97,001)") || text.contains("($97,000)"))
        assertTrue(text.contains("down 1.3% in 24 hours"))
        assertTrue(text.contains("CoinGecko"))
    }

    @Test fun formatsSingleCurrencyWhenAsked() {
        val coin = CryptoClient.detect("bitcoin price in dollars")!!
        val text = CryptoClient.format(coin, CryptoClient.Price(8123456.0, 97000.5, 2.04, 2.0), "usd")
        assertTrue(text!!.contains("$97,"))
        assertTrue(!text.contains("₹"))
        assertTrue(text.contains("up 2.0% in 24 hours"))
        // Missing the requested currency is a miss, not a guess: caller falls back to search.
        assertNull(CryptoClient.format(coin, CryptoClient.Price(8123456.0, null, null, null), "usd"))
    }
}
