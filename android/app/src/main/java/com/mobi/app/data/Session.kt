package com.mobi.app.data

import android.content.Context

object Session {
    private const val PREFS = "mobi_session"
    private const val KEY_TOKEN = "access_token"
    private const val KEY_EMAIL = "email"
    private const val KEY_UID = "user_id"
    private const val KEY_STRATEGY = "grab_strategy"
    private const val KEY_GRABBER = "grabber_enabled"

    fun token(ctx: Context): String? =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_TOKEN, null)

    fun email(ctx: Context): String? =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_EMAIL, null)

    fun uid(ctx: Context): String =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_UID, "") ?: ""

    fun save(ctx: Context, token: String, email: String?, uid: String? = null) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_TOKEN, token)
            .putString(KEY_EMAIL, email)
            .putString(KEY_UID, uid ?: "")
            .apply()
    }

    fun saveUid(ctx: Context, uid: String) {
        if (uid.isEmpty()) return
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_UID, uid).apply()
    }

    fun clear(ctx: Context) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }

    fun loggedIn(ctx: Context): Boolean = !token(ctx).isNullOrEmpty()

    fun strategy(ctx: Context): String =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_STRATEGY, "instant") ?: "instant"

    fun saveStrategy(ctx: Context, strategy: String) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_STRATEGY, strategy).apply()
    }

    // Root (reading MangaToon's toon_im_db) is only used once the grabber is turned on.
    // Until then the app never spawns `su`, so no superuser prompt appears at startup.
    fun grabberEnabled(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_GRABBER, false)

    fun setGrabberEnabled(ctx: Context, on: Boolean) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_GRABBER, on).apply()
    }
}
