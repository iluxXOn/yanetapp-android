package ru.yainternet

import android.app.Application
import libXray.LibXray
import ru.yainternet.data.Store

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        LibXray.touch()
        Store.init(this)
    }
}
