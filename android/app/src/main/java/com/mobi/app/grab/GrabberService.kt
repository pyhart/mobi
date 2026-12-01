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
import com.mobi.app.data.Session
import com.mobi.app.net.MtApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject

class GrabberService : Service() {

    companion object {
        const val ACTION_START = "com.mobi.app.grab.START"
        const val ACTION_STOP = "com.mobi.app.grab.STOP"
        const val EXTRA_STRATEGY = "strategy"
        private const val CHANNEL_ID = "mobi_grabber"
        private const val NOTIF_ID = 4201
        private const val TAG = "mobigrab"
        private const val TICK_MS = 1200L
        private const val GROUP_REFRESH_TICKS = 20
        private const val FRESH_SEC = 180L
    }

    @Volatile private var running = false
    @Volatile private var strategy = "instant"
    private var worker: Thread? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val handled = java.util.Collections.synchronizedSet(HashSet<String>())
    private val watching = java.util.Collections.synchronizedSet(HashSet<String>())
    private val minIds = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private var groupCache: List<Pair<String, String>> = emptyList()
    @Volatile private var grabbed = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopEverything()
            return START_NOT_STICKY
        }
        strategy = intent?.getStringExtra(EXTRA_STRATEGY) ?: Session.strategy(this)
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

    private fun loop() {
        var tick = 0
        while (running) {
            try {
                val token = Session.token(this)
                if (token.isNullOrEmpty()) {
                    GrabberStatus.setNote("Waiting for sign in")
                    updateNotification("Waiting for sign in")
                } else {
                    if (groupCache.isEmpty() || tick % GROUP_REFRESH_TICKS == 0) {
                        groupCache = groupList(token)
                        GrabberStatus.setGroups(groupCache.size)
                    }
                    val seen = scanAll(token, groupCache)
                    GrabberStatus.setNote("${groupCache.size} groups, grabbed $grabbed")
                    updateNotification("${groupCache.size} groups, grabbed $grabbed")
                    Log.d(TAG, "tick=$tick groups=${groupCache.size} grabbed=$grabbed boxesSeen=$seen watching=${watching.size}")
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

    private fun scanAll(token: String, groups: List<Pair<String, String>>): Int = runBlocking {
        var total = 0
        if (groups.isEmpty()) return@runBlocking 0
        val counts = groups.map { g ->
            async {
                if (!running) 0 else scanGroup(token, g.first)
            }
        }.awaitAll()
        for (c in counts) total += c
        total
    }

    private fun scanGroup(token: String, convId: String): Int {
        var seen = 0
        try {
            val msgs = MtApi.syncMessages(token, convId, minIds[convId] ?: 0L)
            var maxId = minIds[convId] ?: 0L
            val now = System.currentTimeMillis() / 1000
            for (i in 0 until msgs.length()) {
                val m = msgs.optJSONObject(i) ?: continue
                val mid = m.optLong("message_id", m.optLong("id", 0L))
                if (mid > maxId) maxId = mid
                val box = findBoxId(m) ?: continue
                seen++
                val created = m.optLong("created_at", m.optLong("createAt", now))
                if (now - created > FRESH_SEC) {
                    handled.add(box)
                    continue
                }
                handle(token, box, convId)
            }
            minIds[convId] = maxId
        } catch (e: Exception) {
            Log.w(TAG, "sync $convId: ${e.message}")
        }
        try {
            val trig = MtApi.boxTrigger(token, convId)
            if (trig.optString("status") == "success") {
                findBoxId(trig)?.let { seen++; handle(token, it, convId) }
            }
        } catch (e: Exception) {
        }
        return seen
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

    private fun groupList(token: String): List<Pair<String, String>> {
        val j = MtApi.groupChatList(token)
        val status = j.optString("status", "?")
        val out = ArrayList<Pair<String, String>>()
        val data = j.optJSONArray("data")
        if (data != null) {
            for (i in 0 until data.length()) {
                val sec = data.optJSONObject(i) ?: continue
                val list = sec.optJSONArray("list") ?: continue
                for (k in 0 until list.length()) {
                    val g = list.optJSONObject(k) ?: continue
                    val id = g.opt("conversation_id")?.toString() ?: continue
                    out.add(id to g.optString("name", ""))
                }
            }
        }
        Log.d(TAG, "groupList status=$status msg=${j.optString("message", "")} groups=${out.size}")
        if (out.isEmpty()) GrabberStatus.setNote("No groups (status=$status ${j.optString("message", "")})")
        return out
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
                    if ((k == "treasure_box_id" || k == "treasureBoxId") && v != null && v.toString().isNotEmpty() && v.toString() != "null" && v.toString() != "0") {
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
        GrabberStatus.setNote("Stopped")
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
