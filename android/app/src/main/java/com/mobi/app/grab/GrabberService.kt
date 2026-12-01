package com.mobi.app.grab

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import com.mobi.app.R
import com.mobi.app.data.RootDb
import com.mobi.app.data.Session
import com.mobi.app.net.MtApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject

class GrabberService : Service() {

    companion object {
        const val ACTION_START = "com.mobi.app.grab.START"
        const val ACTION_STOP = "com.mobi.app.grab.STOP"
        const val EXTRA_STRATEGY = "strategy"
        private const val CHANNEL_ID = "mobi_grabber"
        private const val NOTIF_ID = 4201
        private const val TAG = "mobigrab"
        private const val TICK_MS = 1000L
        private const val FRESH_SEC = 180L
    }

    @Volatile private var running = false
    @Volatile private var strategy = "instant"
    private var worker: Thread? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val handled = java.util.Collections.synchronizedSet(HashSet<String>())
    private val watching = java.util.Collections.synchronizedSet(HashSet<String>())
    // Cursor over MangaToon's toon_im_db type=7 messages; -1 until seeded on first read.
    @Volatile private var cursor: Long = -1L
    @Volatile private var grabbed = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopEverything()
            return START_NOT_STICKY
        }
        strategy = intent?.getStringExtra(EXTRA_STRATEGY) ?: Session.strategy(this)
        // Opting into the grabber is what authorizes root use; chats consult the DB only after this.
        Session.setGrabberEnabled(this, true)
        startForegroundSafe("Starting")
        acquireWakeLock()
        GrabberStatus.setRunning(true)
        if (!running) {
            running = true
            worker = Thread { loop() }.apply { isDaemon = true; start() }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        stopEverything()
        super.onDestroy()
    }

    // Live boxes are not reachable over REST (syncMessage is a ~20h cache) nor over the
    // WebSocket (it sends only empty "sync now" nudges to our client). The only live source
    // is MangaToon's own toon_im_db, which the app writes in real time as the primary device.
    // So each tick we read new type=7 rows out of that DB (via root) and grab them over REST.
    private fun loop() {
        var tick = 0
        while (running) {
            try {
                val token = Session.token(this)
                val myUid = Session.uid(this).toLongOrNull() ?: 0L
                if (token.isNullOrEmpty()) {
                    note("Waiting for sign in")
                } else if (cursor < 0L) {
                    val mx = RootDb.maxBoxMessageId(this)
                    if (mx == null) {
                        note("Needs root + MangaToon open")
                    } else {
                        cursor = mx
                        note("Watching for live boxes")
                        Log.d(TAG, "seeded cursor=$cursor")
                    }
                } else {
                    val boxes = RootDb.newBoxes(this, cursor, myUid)
                    if (boxes == null) {
                        note("Needs root + MangaToon open")
                    } else {
                        val now = System.currentTimeMillis() / 1000
                        var maxMid = cursor
                        var fresh = 0
                        for (b in boxes) {
                            if (b.messageId > maxMid) maxMid = b.messageId
                            if (now - b.createdAt > FRESH_SEC) {
                                handled.add(b.boxId)
                                continue
                            }
                            fresh++
                            handle(token, b.boxId, b.conversationId)
                        }
                        cursor = maxMid
                        note("Watching, grabbed $grabbed")
                        if (boxes.isNotEmpty()) {
                            Log.d(TAG, "tick=$tick new=${boxes.size} fresh=$fresh grabbed=$grabbed cursor=$cursor")
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "tick error: ${e.message}", e)
                GrabberStatus.setNote("Retrying: ${e.message}")
            }
            tick++
            try {
                Thread.sleep(TICK_MS)
            } catch (e: InterruptedException) {
                break
            }
        }
    }

    private fun note(text: String) {
        GrabberStatus.setNote(text)
        updateNotification(text)
    }

    private fun handle(token: String, boxId: String, convId: String) {
        if (boxId in handled || boxId in watching) return
        if (strategy == "last") {
            scope.launch { watchBox(token, boxId, convId) }
        } else {
            grab(token, boxId, convId)
        }
    }

    private fun watchBox(token: String, boxId: String, convId: String) {
        if (boxId in handled || boxId in watching) return
        watching.add(boxId)
        GrabberStatus.setWatching(watching.size)
        try {
            val deadline = System.currentTimeMillis() + 45000
            while (running && System.currentTimeMillis() < deadline) {
                val d = MtApi.boxDetail(token, boxId, 0).optJSONObject("data") ?: JSONObject()
                val total = d.optInt("total_count", 0)
                val opened = d.optInt("opened_count", 0)
                if (total > 0 && opened >= total) {
                    handled.add(boxId)
                    GrabberStatus.addLog("missed", "Box $boxId already full")
                    return
                }
                if (total > 0 && opened >= total - 1) {
                    grab(token, boxId, convId)
                    return
                }
                try {
                    Thread.sleep(1000)
                } catch (e: InterruptedException) {
                    return
                }
            }
            grab(token, boxId, convId)
        } finally {
            watching.remove(boxId)
            GrabberStatus.setWatching(watching.size)
        }
    }

    private fun grab(token: String, boxId: String, convId: String) {
        if (boxId in handled) return
        handled.add(boxId)
        try {
            val r = MtApi.boxOpen(token, boxId, convId)
            val ok = r.optString("status") == "success"
            Log.d(TAG, "grab box=$boxId ok=$ok msg=${r.optString("message", "")}")
            if (ok) {
                grabbed++
                GrabberStatus.incGrabbed()
                GrabberStatus.addLog("grabbed", "Box $boxId")
                try {
                    MtApi.receiveRewards(token)
                } catch (e: Exception) {
                }
            } else {
                GrabberStatus.addLog("failed", "Box $boxId ${r.optString("message", "")}")
            }
        } catch (e: Exception) {
            Log.w(TAG, "grab error $boxId: ${e.message}")
            GrabberStatus.addLog("error", "Box $boxId ${e.message}")
        }
    }

    private fun startForegroundSafe(text: String) {
        createChannel()
        val notif = buildNotification(text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    private fun updateNotification(text: String) {
        val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        mgr.notify(NOTIF_ID, buildNotification(text))
    }

    private fun buildNotification(text: String): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("mobi grabber")
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "Grabber", NotificationManager.IMPORTANCE_LOW)
            val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            mgr.createNotificationChannel(channel)
        }
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "mobi:grabber").apply {
            setReferenceCounted(false)
            acquire()
        }
    }

    private fun stopEverything() {
        running = false
        Session.setGrabberEnabled(this, false)
        GrabberStatus.setRunning(false)
        GrabberStatus.setWatching(0)
        GrabberStatus.setNote("Stopped")
        worker?.interrupt()
        worker = null
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (e: Exception) {
        }
        wakeLock = null
        com.mobi.app.data.RootShell.close()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }
}
