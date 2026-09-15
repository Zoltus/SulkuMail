package fi.sulku.hytale.sulkumail

import fi.sulku.hytale.sulkumail.screens.manage_accounts.Account
import org.koin.core.annotation.Single

interface AccountRepository {
    fun getUsers(): List<Account>
}

@Single
class AccountRepositoryImpl : AccountRepository {
    override fun getUsers(): List<Account> {
        return emptyList()
    }
}