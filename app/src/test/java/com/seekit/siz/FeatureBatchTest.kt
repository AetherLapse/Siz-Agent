package com.seekit.siz

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class FeatureBatchTest {
    @Test fun wakePhraseUsesBundledPieces() {
        val vocabulary = File("src/main/assets/kws/tokens.txt").readLines().map { it.substringBefore(' ') }.toSet()
        for (phrase in listOf("Hey Nova", "Jarvis", "Hello Siz", "Computer")) {
            val pieces = WakePhrase.tokens(phrase, vocabulary).split(' ')
            assertTrue(pieces.all { it in vocabulary })
            assertEquals(phrase.uppercase(), pieces.joinToString("").replace('▁', ' ').trim())
        }
    }

    @Test fun customPrefixIsRemovedOnlyAtWordBoundaries() {
        assertEquals("open Maps", WakePhrase.strip("Hey Nova, open Maps", "Nova"))
        assertEquals("", WakePhrase.strip("hello nova", "Hello Nova"))
        assertNull(WakePhrase.strip("Novation", "Nova"))
        assertNull(WakePhrase.strip("Sis, hello", "Nova"))
        assertEquals("hello", WakePhrase.strip("Siz hello", "Sis"))
    }

    @Test fun keywordGrammarRejectsUnsafeOrUnsupportedPhrases() {
        for (phrase in listOf("", "A", "Hi #1", "hello world over here", "foo@bar")) {
            assertThrows(IllegalArgumentException::class.java) { WakePhrase.normalize(phrase) }
        }
    }

    @Test fun ocrAndDescriptionAreSeparate() {
        listOf("Read my screen", "scan this page", "read the text on this screen", "OCR", "extract text from this image").forEach {
            assertTrue(it, VoiceRequests.readScreen(it))
        }
        assertFalse(VoiceRequests.readScreen("read notifications"))
        assertFalse(VoiceRequests.readScreen("describe my screen"))
    }

    @Test fun installHasAnExplicitAppAndNoApkLink() {
        assertEquals("Telegram", VoiceRequests.installName("Please install Telegram from the Play Store"))
        assertEquals("New app", VoiceRequests.installName("download New app"))
        assertNull(VoiceRequests.installName("uninstall Telegram"))
        assertNull(VoiceRequests.installName("install https://example.com/a.apk"))
    }

    @Test fun localProfileHandlesBaseUrlsAndCompleteEndpoints() {
        for (url in listOf("http://127.0.0.1:11434", "http://localhost:8080", "http://192.168.1.24:11434", "https://10.2.3.4", "http://172.31.0.2")) {
            for (suffix in listOf("", "/", "/v1", "/v1/chat/completions")) {
                assertEquals("$url/v1/chat/completions", ModelEndpoint.localUrl(url + suffix))
            }
        }
    }

    @Test fun localProfileRejectsExternalOrAmbiguousAddresses() {
        listOf("http://example.com", "http://localhost@evil.example", "http://192.168.1.1.evil.com",
            "http://10.01.0.1", "http://172.32.0.1", "http://169.254.169.254", "file:///etc", "http://10.0.0.1?x=1").forEach {
            assertTrue(it, runCatching { ModelEndpoint.localUrl(it) }.isFailure)
        }
        assertThrows(IllegalArgumentException::class.java) { ModelEndpoint.cloudUrl("http://example.org") }
    }

    @Test fun recognizesYoutubeLinksWithoutSearching() {
        val id = "kJQP7kiw5Fk"
        listOf("https://youtu.be/$id?t=4", "https://www.youtube.com/watch?v=$id", "https://youtube.com/shorts/$id").forEach {
            assertEquals(id, YouTubeSearch.linkId(it))
        }
        assertNull(YouTubeSearch.linkId("https://example.org/watch?v=$id"))
        assertNull(YouTubeSearch.linkId("https://youtu.be/123"))
    }

    @Test fun selectsValidOfficialResultAndDecodesEntities() {
        val data = """{"items":[{"id":{"videoId":"bad"}},
          {"id":{"videoId":"12345678901"},"snippet":{"title":"Hello cover"}},
          {"id":{"videoId":"12345678902"},"snippet":{"title":"Hello &amp; friends official"}}]}"""
        assertEquals(YouTubeVideo("12345678902", "Hello & friends official"), YouTubeClient.parseSearchResponse(data, "hello"))
        assertEquals(DirectAction.Search("kittens", "youtube"), DirectCommandParser.parse("YouTube kittens"))
    }
}
