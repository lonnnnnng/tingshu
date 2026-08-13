package com.tingshu.app

import android.app.Application
import com.tingshu.app.core.source.SourceRepository
import com.tingshu.app.core.source.WebViewMediaResolver

class App : Application() {
    lateinit var sourceRepository: SourceRepository
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        WebViewMediaResolver.initialize(this)
        sourceRepository = SourceRepository(this)
    }

    companion object {
        lateinit var instance: App
            private set
    }
}
