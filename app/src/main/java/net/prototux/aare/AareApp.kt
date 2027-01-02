package net.prototux.aare

import android.app.Application
import android.os.Build
import net.prototux.aare.devlog.DevLog
import net.prototux.aare.ui.theme.ThemeStore

class AareApp : Application() {
    override fun onCreate() {
        super.onCreate()
        instance = this
        // First, before anything writes a setting: it tells a new install from an update.
        Settings(this).settleDefaults()
        Settings(this).dashboard.settleOwnDashboards()
        DiagLog.init(this)
        // Before any screen: the theme in use may be one of the user's own.
        ThemeStore.start(this)
        // A recording is for one drive. The session switches it off at its end, but not if the app was
        // killed in the middle: without this, the next drive would be recorded without anyone asking.
        Settings(this).run { if (video.recordCarScreen) { video.recordCarScreen = false; DiagLog.add("car screen recording: still on from before AARE stopped, switched off") } }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && Settings(this).app.developerMode) DevLog.start(this)
    }

    companion object {
        lateinit var instance: AareApp
            private set
    }
}
