package fi.sulku.sulkumail.data

import fi.sulku.sulkumail.data.model.AiSettings
import fi.sulku.sulkumail.data.model.isUnencryptedServer
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AiSettingsTest {
    @Test
    fun warnsOnlyWhenMailWouldCrossANetworkUnencrypted() {
        listOf("http://192.168.1.5:11434/v1", " HTTP://ai.example.com/v1", "http://127.0.0.1.evil.com", "http://localhost.evil.com")
            .forEach { assertTrue(isUnencryptedServer(it), it) }
        listOf(AiSettings().baseUrl, "http://127.0.0.1:1234/v1", "http://[::1]:1234/v1", "https://api.openai.com/v1", "", "http")
            .forEach { assertFalse(isUnencryptedServer(it), it) }
    }
}
