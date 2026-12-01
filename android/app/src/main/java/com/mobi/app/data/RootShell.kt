package com.mobi.app.data

import android.util.Log
import java.io.BufferedReader
import java.io.DataOutputStream

/**
 * A single long-lived root shell.
 *
 * The grabber reads MangaToon's database roughly once a second. If each read spawned its own
 * `su` process, the superuser manager (Magisk / MIUI) would pop a "granted root access" toast
 * every time. So we launch `su` once and feed every command into that one shell's stdin,
 * which means the grant prompt appears a single time per session. If the shell ever dies we
 * transparently relaunch it on the next command (one fresh prompt, then quiet again).
 */
object RootShell {
    private const val TAG = "mobiroot"

    private var proc: Process? = null
    private var stdin: DataOutputStream? = null
    private var stdout: BufferedReader? = null

    private fun alive(p: Process?): Boolean {
        if (p == null) return false
        return try {
            p.exitValue() // throws while still running
            false
        } catch (e: IllegalThreadStateException) {
            true
        }
    }

    @Synchronized
    private fun ensure(): Boolean {
        if (alive(proc)) return true
        closeLocked()
        return try {
            val p = Runtime.getRuntime().exec("su")
            proc = p
            stdin = DataOutputStream(p.outputStream)
            stdout = p.inputStream.bufferedReader()
            Log.d(TAG, "root shell started")
            true
        } catch (e: Exception) {
            Log.w(TAG, "root shell start failed: ${e.message}")
            closeLocked()
            false
        }
    }

    /**
     * Run one shell command in the persistent root shell and wait for it to finish.
     * Returns false if root is unavailable or the shell broke (it is then dropped and the
     * next call relaunches it). Command output is drained but not returned.
     */
    @Synchronized
    fun run(command: String): Boolean {
        if (!ensure()) return false
        val out = stdin ?: return false
        val reader = stdout ?: return false
        return try {
            val marker = "__mobi_done_${System.nanoTime()}__"
            out.write((command + "\n").toByteArray())
            out.write(("echo $marker $?\n").toByteArray())
            out.flush()
            while (true) {
                val line = reader.readLine() ?: run {
                    closeLocked(); return false
                }
                if (line.startsWith(marker)) break
            }
            true
        } catch (e: Exception) {
            Log.w(TAG, "root command failed: ${e.message}")
            closeLocked()
            false
        }
    }

    @Synchronized
    fun close() = closeLocked()

    private fun closeLocked() {
        try {
            stdin?.write("exit\n".toByteArray())
            stdin?.flush()
        } catch (e: Exception) {
        }
        try {
            proc?.destroy()
        } catch (e: Exception) {
        }
        proc = null
        stdin = null
        stdout = null
    }
}
