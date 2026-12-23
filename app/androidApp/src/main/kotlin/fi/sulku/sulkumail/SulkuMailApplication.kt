package fi.sulku.sulkumail

import android.app.Application
import fi.sulku.sulkumail.di.initKoin

class SulkuMailApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        initKoin(this)
        startMailCheck(this)
    }
}
