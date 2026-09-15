package fi.sulku.hytale.sulkumail

import androidx.lifecycle.ViewModel
import fi.sulku.hytale.sulkumail.screens.manage_accounts.Account
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.koin.core.annotation.KoinViewModel

@KoinViewModel
class AccountsViewModel(private val accountRepo: AccountRepository) : ViewModel() {

    /*private val _selectedAccount = MutableStateFlow<Account?>(null)
    val selectedAccount: StateFlow<Account?> = _selectedAccount*/

    val selectedUser: StateFlow<Account?>
        field = MutableStateFlow(null)

    fun selectUser(account: Account) {
        println("selected account: $account")
        selectedUser.value = account
    }
}