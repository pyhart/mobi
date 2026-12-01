package com.mobi.app.grab

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.mobi.app.data.Session

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        if (!Session.loggedIn(context)) return
        val svc = Intent(context, GrabberService::class.java).apply {
            action = GrabberService.ACTION_START
            putExtra(GrabberService.EXTRA_STRATEGY, Session.strategy(context))
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(svc)
        } else {
            context.startService(svc)
        }
    }
}
