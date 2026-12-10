package fi.sulku.hytale.sulkumail

import android.app.Application
import fi.sulku.hytale.sulkumail.di.initKoin

class SulkuMailApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        initKoin(this)
    }
}
