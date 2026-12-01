package com.mobi.app.data

import android.content.Context

object Session {
    private const val PREFS = "mobi_session"
    private const val KEY_TOKEN = "access_token"
    private const val KEY_EMAIL = "email"

    fun token(ctx: Context): String? =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_TOKEN, null)

    fun email(ctx: Context): String? =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_EMAIL, null)

    fun save(ctx: Context, token: String, email: String?) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_TOKEN, token)
            .putString(KEY_EMAIL, email)
            .apply()
    }

    fun clear(ctx: Context) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }

    fun loggedIn(ctx: Context): Boolean = !token(ctx).isNullOrEmpty()
}
