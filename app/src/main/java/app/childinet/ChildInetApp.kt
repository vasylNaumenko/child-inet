package app.childinet

import android.app.Application
import app.childinet.control.AlarmScheduler
import app.childinet.control.InternetController
import app.childinet.control.Notifier
import app.childinet.control.RouterProvider
import app.childinet.data.Storage

class ChildInetApp : Application() {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        graph = AppGraph(this)
        graph.notifier.createChannels()
    }
}

/** Все синглтоны приложения в одном месте — без DI-фреймворка. */
class AppGraph(app: Application) {
    val storage = Storage(app)
    val routers = RouterProvider(storage)
    val notifier = Notifier(app)
    val alarms = AlarmScheduler(app)
    val controller = InternetController(app, storage, routers, alarms, notifier)
}
