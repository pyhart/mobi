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
import androidx.core.app.NotificationCompat
import com.mobi.app.R
import com.mobi.app.data.Session
import com.mobi.app.net.MtApi
import org.json.JSONArray
import org.json.JSONObject

class GrabberService : Service() {

    companion object {
        const val ACTION_START = "com.mobi.app.grab.START"
        const val ACTION_STOP = "com.mobi.app.grab.STOP"
        const val EXTRA_STRATEGY = "strategy"
        private const val CHANNEL_ID = "mobi_grabber"
        private const val NOTIF_ID = 4201
        private const val TICK_MS = 1500L
        private const val FULL_SCAN_EVERY = 5
    }

    @Volatile private var running = false
    @Volatile private var strategy = "instant"
    private var worker: Thread? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private val handled = HashSet<String>()
    private val minIds = HashMap<String, Long>()
    private var grabbed = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopEverything()
            return START_NOT_STICKY
        }
        strategy = intent?.getStringExtra(EXTRA_STRATEGY) ?: "instant"
        startForegroundSafe(statusText("Starting"))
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

    private fun loop() {
        var scanN = 0
        while (running) {
            try {
                val token = Session.token(this)
                if (token.isNullOrEmpty()) {
                    updateNotification(statusText("Waiting for sign in"))
                } else {
                    val full = scanN % FULL_SCAN_EVERY == 0
                    scanTick(token, full)
                    updateNotification(statusText("Grabbed $grabbed"))
                }
            } catch (e: Exception) {
                updateNotification(statusText("Retrying"))
            }
            scanN++
            try {
                Thread.sleep(TICK_MS)
            } catch (e: InterruptedException) {
                break
            }
        }
    }

    private fun scanTick(token: String, full: Boolean) {
        val groups = groupList(token)
        GrabberStatus.setGroups(groups.size)
        for (g in groups) {
            if (!running) return
            val convId = g.first
            val trig = MtApi.boxTrigger(token, convId)
            if (trig.optString("status") == "success") {
                findBoxId(trig)?.let { if (it !in handled) watchBox(token, it, convId) }
            }
            if (full) {
                val msgs = MtApi.syncMessages(token, convId, minIds[convId] ?: 0L)
                var maxId = minIds[convId] ?: 0L
                for (i in 0 until msgs.length()) {
                    val m = msgs.optJSONObject(i) ?: continue
                    val mid = m.optLong("message_id", m.optLong("id", 0L))
                    if (mid > maxId) maxId = mid
                    findBoxId(m)?.let { if (it !in handled) watchBox(token, it, convId) }
                }
                minIds[convId] = maxId
            }
        }
    }

    private fun groupList(token: String): List<Pair<String, String>> {
        val j = MtApi.groupChatList(token)
        val out = ArrayList<Pair<String, String>>()
        val data = j.optJSONArray("data") ?: return out
        for (i in 0 until data.length()) {
            val sec = data.optJSONObject(i) ?: continue
            val list = sec.optJSONArray("list") ?: continue
            for (k in 0 until list.length()) {
                val g = list.optJSONObject(k) ?: continue
                val id = g.opt("conversation_id")?.toString() ?: continue
                out.add(id to g.optString("name", ""))
            }
        }
        return out
    }

    private fun watchBox(token: String, boxId: String, convId: String) {
        if (boxId in handled) return
        if (strategy == "instant") {
            grab(token, boxId, convId)
            return
        }
        val deadline = System.currentTimeMillis() + 45000
        GrabberStatus.setWatching(GrabberStatus.watching.value + 1)
        try {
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
                    Thread.sleep(1200)
                } catch (e: InterruptedException) {
                    return
                }
            }
            grab(token, boxId, convId)
        } finally {
            GrabberStatus.setWatching(maxOf(0, GrabberStatus.watching.value - 1))
        }
    }

    private fun grab(token: String, boxId: String, convId: String) {
        if (boxId in handled) return
        handled.add(boxId)
        val r = MtApi.boxOpen(token, boxId, convId)
        if (r.optString("status") == "success") {
            grabbed++
            GrabberStatus.incGrabbed()
            GrabberStatus.addLog("grabbed", "Box $boxId")
            try {
                MtApi.receiveRewards(token)
            } catch (e: Exception) {
            }
        } else {
            GrabberStatus.addLog("failed", "Box $boxId " + r.optString("message", ""))
        }
    }

    private fun findBoxId(node: Any?, seen: HashSet<Int> = HashSet()): String? {
        when (node) {
            is JSONObject -> {
                if (seen.contains(System.identityHashCode(node))) return null
                seen.add(System.identityHashCode(node))
                val keys = node.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = node.opt(k)
                    if (k == "treasure_box_id" && v != null && v.toString().isNotEmpty() && v.toString() != "null") {
                        return v.toString()
                    }
                    if (v is String && v.length > 1 && (v[0] == '{' || v[0] == '[')) {
                        val sub = try {
                            if (v[0] == '{') findBoxId(JSONObject(v), seen) else findBoxId(JSONArray(v), seen)
                        } catch (e: Exception) {
                            null
                        }
                        if (sub != null) return sub
                    }
                    val deep = findBoxId(v, seen)
                    if (deep != null) return deep
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    val sub = findBoxId(node.opt(i), seen)
                    if (sub != null) return sub
                }
            }
        }
        return null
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

    private fun statusText(state: String): String = "$state"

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
        GrabberStatus.setRunning(false)
        GrabberStatus.setWatching(0)
        worker?.interrupt()
        worker = null
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (e: Exception) {
        }
        wakeLock = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }
}
