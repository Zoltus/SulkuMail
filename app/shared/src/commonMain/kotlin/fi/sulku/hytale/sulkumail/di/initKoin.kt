package fi.sulku.hytale.sulkumail.di

import org.koin.dsl.KoinAppDeclaration
import org.koin.mp.KoinPlatform
import org.koin.plugin.module.dsl.startKoin

fun initKoin(config: KoinAppDeclaration? = null) {
    if (KoinPlatform.getKoinOrNull() == null) {
        startKoin<SulkuMailApp> {
            modules(databaseModule())
            config?.invoke(this)
        }
    }
}
