package com.mobilemcphost.android

import android.app.Application
import com.mobilemcphost.android.di.AppContainer

class MobileMcpHostApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
