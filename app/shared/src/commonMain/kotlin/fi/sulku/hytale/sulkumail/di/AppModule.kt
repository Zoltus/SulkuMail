package fi.sulku.hytale.sulkumail.di

import org.koin.core.annotation.ComponentScan
import org.koin.core.annotation.KoinApplication
import org.koin.core.annotation.Module

@Module
@ComponentScan("fi.sulku.hytale.sulkumail")
class AppModule

@KoinApplication(modules = [AppModule::class])
object SulkuMailApp