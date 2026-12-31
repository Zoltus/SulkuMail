package fi.sulku.sulkumail

import androidx.compose.ui.window.ComposeUIViewController
import eu.anifantakis.lib.ksafe.KSafe
import fi.sulku.sulkumail.data.dataDirectory
import fi.sulku.sulkumail.di.initKoin
import org.koin.dsl.module

fun MainViewController() = ComposeUIViewController(configure = { initIosKoin() }) { App() }

internal fun initIosKoin() = initKoin {
    modules(module { single { KSafe(fileName = "settings", directory = dataDirectory) } })
}
