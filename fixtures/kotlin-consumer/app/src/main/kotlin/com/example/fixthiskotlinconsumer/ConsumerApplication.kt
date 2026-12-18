package com.example.fixthiskotlinconsumer

import android.app.Application
import io.github.beyondwin.fixthis.compose.sidekick.FixThis

class ConsumerApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        FixThis.install(this)
    }
}
