package app.waynephone

import android.app.Application
import app.waynephone.data.ActivityLog

class WayneApp : Application() {
    override fun onCreate() {
        super.onCreate()
        ActivityLog.start(this)
    }
}
