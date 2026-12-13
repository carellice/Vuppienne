package dev.vuppienne

import android.app.Application

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Vpn.init(this)
    }
}
