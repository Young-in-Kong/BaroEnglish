package com.example.baroenglish
import org.junit.Assert.*
import org.junit.Test
class AudioCatalogTest {
    private val hash = "a".repeat(64)
    private fun json(full: String = "/audio/$hash.mp3") = """{"schemaVersion":1,"tracks":{"abcdefghijk":{"title":"I walk.","full":"$full","english":"/audio/$hash.mp3"}}}"""
    @Test fun acceptsOnlyOwnAudioPaths() { assertEquals("I walk.", AudioCatalog.parse(json()).single().title) }
    @Test fun rejectsExternalAndTraversalPaths() {
        for (path in listOf("https://youtube.com/watch?v=abcdefghijk", "/audio/../secret.mp3", "/audio/not-a-hash.mp3")) {
            try { AudioCatalog.parse(json(path)); fail(path) } catch (_: IllegalArgumentException) {}
        }
    }
    @Test fun invalidSchemaDoesNotReplaceCache() {
        try { AudioCatalog.parse(json().replace("schemaVersion\":1", "schemaVersion\":2")); fail() } catch (_: IllegalArgumentException) {}
    }
}
