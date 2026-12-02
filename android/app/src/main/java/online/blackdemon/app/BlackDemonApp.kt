package online.blackdemon.app

import android.app.Application

class BlackDemonApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifier.init(this)
    }
}
