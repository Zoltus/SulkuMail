package fi.sulku.sulkumail.di

import fi.sulku.sulkumail.data.local.MailDao
import fi.sulku.sulkumail.data.local.SulkuMailDatabase
import fi.sulku.sulkumail.data.local.UserDao
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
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

    /** Shared by sign-in and the mail APIs. Failed requests throw (expectSuccess). */
    @Single
    fun httpClient(): HttpClient = platformHttpClient {
        expectSuccess = true
        install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
        // Lets slow requests (a local AI model) set a longer limit than the engine's default.
        install(HttpTimeout)
    }
}

internal expect fun platformHttpClient(configure: HttpClientConfig<*>.() -> Unit): HttpClient

@KoinApplication(modules = [AppModule::class])
object SulkuMailApp
