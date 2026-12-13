package fi.sulku.sulkumail.di

import fi.sulku.sulkumail.data.local.MailDao
import fi.sulku.sulkumail.data.local.SulkuMailDatabase
import fi.sulku.sulkumail.data.local.UserDao
import org.koin.core.annotation.ComponentScan
import org.koin.core.annotation.KoinApplication
import org.koin.core.annotation.Module
import org.koin.core.annotation.Provided
import org.koin.core.annotation.Single

@Module
@ComponentScan("fi.sulku.sulkumail")
class AppModule {
    @Single
    fun userDao(@Provided database: SulkuMailDatabase): UserDao = database.userDao()

    @Single
    fun mailDao(@Provided database: SulkuMailDatabase): MailDao = database.mailDao()
}

@KoinApplication(modules = [AppModule::class])
object SulkuMailApp
