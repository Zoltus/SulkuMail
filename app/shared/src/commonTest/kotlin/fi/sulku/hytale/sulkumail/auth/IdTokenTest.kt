package fi.sulku.hytale.sulkumail.auth

import fi.sulku.hytale.sulkumail.data.model.User
import fi.sulku.hytale.sulkumail.data.model.UserId
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals

class IdTokenTest {
    private fun token(claims: String) =
        "header." + Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(claims.encodeToByteArray()) + ".signature"

    @Test
    fun googleToken() {
        val user = userFromIdToken(
            MailProvider.GOOGLE,
            token("""{"sub":"123","email":"a@gmail.com","name":"Alice","picture":"https://p","iss":"google"}"""),
        )
        assertEquals(User(UserId("GOOGLE:123"), MailProvider.GOOGLE, "a@gmail.com", "Alice", "https://p"), user)
    }

    @Test
    fun microsoftPersonalTokenUsesOidAndPreferredUsername() {
        val user = userFromIdToken(
            MailProvider.OUTLOOK,
            token("""{"sub":"pairwise","oid":"abc","preferred_username":"b@outlook.com"}"""),
        )
        assertEquals(User(UserId("OUTLOOK:abc"), MailProvider.OUTLOOK, "b@outlook.com", "b@outlook.com"), user)
    }
}
