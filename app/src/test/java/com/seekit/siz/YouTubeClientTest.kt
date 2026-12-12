package com.seekit.siz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class YouTubeClientTest {
    @Test fun parsesTopVideoIdAndTitle() {
        val response = """
            {"items":[{"id":{"videoId":"kJQP7kiw5Fk"},"snippet":{"title":"Luis Fonsi - Despacito"}}]}
        """.trimIndent()

        assertEquals(
            YouTubeVideo("kJQP7kiw5Fk", "Luis Fonsi - Despacito"),
            YouTubeClient.parseSearchResponse(response, "Despacito"),
        )
    }

    @Test fun rejectsAnEmptyResultSet() {
        assertThrows(IllegalStateException::class.java) {
            YouTubeClient.parseSearchResponse("{\"items\":[]}", "Missing")
        }
    }

    @Test fun rejectsInvalidVideoIds() {
        val response = """
            {"items":[{"id":{"videoId":"not valid!"},"snippet":{"title":"Bad"}}]}
        """.trimIndent()
        assertThrows(IllegalArgumentException::class.java) {
            YouTubeClient.parseSearchResponse(response, "Bad")
        }
    }
}
