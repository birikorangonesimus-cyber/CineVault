package com.onel.bazooka.network

import android.net.Uri

/**
 * Holds the SMB credentials for the current browsing session and injects them
 * into smb:// URLs, which is how libVLC authenticates.
 *
 * TODO: store the password in EncryptedSharedPreferences / Keystore, and stop
 * passing authed URLs through navigation routes (use a session id instead).
 */
object SmbAuth {
    var user: String = ""
    var password: String = ""

    /** smb://host/share -> smb://user:pass@host/share (guest access if user is blank). */
    fun authed(url: String): String {
        if (user.isBlank() || !url.startsWith("smb://", ignoreCase = true)) return url
        val rest = url.substring("smb://".length).substringAfter('@') // drop any creds already present
        val cred = if (password.isBlank()) Uri.encode(user) else "${Uri.encode(user)}:${Uri.encode(password)}"
        return "smb://$cred@$rest"
    }

    /** Never show passwords in the UI. */
    fun stripped(url: String): String =
        if (url.startsWith("smb://", true)) "smb://" + url.substring(6).substringAfter('@') else url
}
