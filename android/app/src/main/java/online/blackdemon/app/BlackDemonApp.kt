package online.blackdemon.app

import android.app.Application
import online.blackdemon.app.update.UpdateNotify
import online.blackdemon.app.update.UpdateWorker

class BlackDemonApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifier.init(this)
        UpdateNotify.init(this)
        UpdateWorker.schedule(this) // фоновая проверка обновлений
        online.blackdemon.app.update.SubWorker.schedule(this) // фоновое обновление подписки
    }
}
