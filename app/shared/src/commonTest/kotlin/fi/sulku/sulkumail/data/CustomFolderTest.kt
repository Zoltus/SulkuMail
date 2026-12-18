package fi.sulku.sulkumail.data

import fi.sulku.sulkumail.auth.MailProvider
import fi.sulku.sulkumail.data.model.CustomFolder
import fi.sulku.sulkumail.data.model.Folder
import fi.sulku.sulkumail.data.model.FolderSource
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.MailId
import fi.sulku.sulkumail.data.model.User
import fi.sulku.sulkumail.data.model.UserId
import fi.sulku.sulkumail.data.model.mergeMailLists
import kotlin.test.Test
import kotlin.test.assertEquals

class CustomFolderTest {
    private val alice = User(UserId("GOOGLE:alice"), MailProvider.GOOGLE, "alice@example.com", "Alice")
    private val bob = User(UserId("OUTLOOK:bob"), MailProvider.OUTLOOK, "bob@example.com", "Bob")

    private fun mail(user: User, id: String, time: Long, folder: Folder = Folder.INBOX) =
        Mail(user.id, MailId(id), "x@example.com", emptyList(), id, receivedAtEpochMillis = time, folder = folder)

    @Test
    fun everyAccountIncludesEachAccountAndSingleChoicesOnlyTheirOwn() {
        val folder = CustomFolder(
            "f", "Mine",
            everyAccount = setOf(Folder.INBOX),
            sources = setOf(FolderSource(bob.id, Folder.SENT)),
        )
        assertEquals(
            listOf(FolderSource(alice.id, Folder.INBOX), FolderSource(bob.id, Folder.INBOX), FolderSource(bob.id, Folder.SENT)),
            folder.sourcesIn(listOf(alice, bob)),
        )
    }

    @Test
    fun removedAccountsAreLeftOut() {
        val folder = CustomFolder("f", "Mine", sources = setOf(FolderSource(alice.id, Folder.INBOX), FolderSource(bob.id, Folder.INBOX)))
        assertEquals(listOf(FolderSource(bob.id, Folder.INBOX)), folder.sourcesIn(listOf(bob)))
    }

    @Test
    fun listsMergeNewestFirst() {
        val merged = mergeMailLists(listOf(listOf(mail(alice, "a2", 20), mail(alice, "a1", 5)), listOf(mail(bob, "b1", 10))))
        assertEquals(listOf("a2", "b1", "a1"), merged.map { it.id.value })
    }

    @Test
    fun aMailInTwoFoldersIsListedOnceButSameIdsInOtherAccountsAreKept() {
        val merged = mergeMailLists(
            listOf(
                listOf(mail(alice, "m", 10, Folder.INBOX)),
                listOf(mail(alice, "m", 10, Folder.SENT)),
                listOf(mail(bob, "m", 10)),
            )
        )
        assertEquals(listOf(alice.id, bob.id), merged.map { it.userId })
    }
}
