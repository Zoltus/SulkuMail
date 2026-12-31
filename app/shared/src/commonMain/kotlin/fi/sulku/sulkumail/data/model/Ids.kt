package fi.sulku.sulkumail.data.model

import kotlinx.serialization.Serializable
import kotlin.jvm.JvmInline

/** A local account's ID: `<PROVIDER>:<provider account ID>`, e.g. `GOOGLE:1234`. */
@Serializable
@JvmInline
value class UserId(val value: String)

/** A message's ID from its provider. Unique only within one account. */
@Serializable
@JvmInline
value class MailId(val value: String)

/** One mail among all accounts. */
data class MailKey(val userId: UserId, val id: MailId)
