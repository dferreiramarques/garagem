package io.monco.garagem

import android.app.Application
import io.monco.garagem.data.Store
import io.monco.garagem.rules.CheckWorker
import io.monco.garagem.rules.Notifier

class GaragemApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        Notifier.createChannels(this)
        CheckWorker.schedule(this)
    }
}
