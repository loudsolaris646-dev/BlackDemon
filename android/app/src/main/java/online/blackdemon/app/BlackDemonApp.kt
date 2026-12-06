package online.blackdemon.app

import android.app.Application
import online.blackdemon.app.update.UpdateNotify
import online.blackdemon.app.update.UpdateWorker

class BlackDemonApp : Application() {
    override fun onCreate() {
        super.onCreate()
        online.blackdemon.app.core.LocalProxy.init(this)
        Notifier.init(this)
        UpdateNotify.init(this)
        online.blackdemon.app.vpn.VpnStatusBus.appCtx = applicationContext // виджет рабочего стола
        UpdateWorker.schedule(this) // фоновая проверка обновлений
        online.blackdemon.app.update.SubWorker.schedule(this) // фоновое обновление подписки
    }
}
