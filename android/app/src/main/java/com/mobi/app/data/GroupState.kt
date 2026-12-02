package com.mobi.app.data

import android.content.Context

/** Tracks groups the user has requested to join. groupChatRank only reports is_joined (member or
 *  not); it has no pending/requested flag, so a join that needs owner approval would otherwise
 *  fall back to showing "Join" again. We record those ids locally and show "Requested" for them.
 *
 *  Caveat: this only knows about requests made from this app. A pending request made in the real
 *  MangaToon app is not reflected here until the owner approves it (then is_joined becomes true). */
object GroupState {
    private const val PREFS = "mobi_groups"
    private const val KEY_REQUESTED = "requested"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun requested(ctx: Context): Set<String> =
        prefs(ctx).getStringSet(KEY_REQUESTED, emptySet())?.toSet() ?: emptySet()

    fun isRequested(ctx: Context, id: String): Boolean = requested(ctx).contains(id)

    fun addRequested(ctx: Context, id: String) {
        val set = requested(ctx).toMutableSet()
        set.add(id)
        prefs(ctx).edit().putStringSet(KEY_REQUESTED, set).apply()
    }

    /** Clear a request once the user is a confirmed member (is_joined true). */
    fun clearRequested(ctx: Context, id: String) {
        val set = requested(ctx).toMutableSet()
        if (set.remove(id)) prefs(ctx).edit().putStringSet(KEY_REQUESTED, set).apply()
    }
}
