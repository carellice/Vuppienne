package dev.vuppienne

import android.content.ContentProvider
import android.content.ContentValues
import android.database.MatrixCursor
import android.net.Uri

/**
 * content://dev.vuppienne.status: one row, column "internet", 1 while Surfshark or Proton VPN is on for the app that asks.
 * D Vision reads it for "Solo con VPN" (Tailscale alone does not count) and is told of every change.
 */
class StatusProvider : ContentProvider() {
    override fun onCreate() = true

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, sort: String?) =
        MatrixCursor(arrayOf("internet")).apply { addRow(arrayOf(if (Vpn.state.value.surfshark && Vpn.covers(callingPackage)) 1 else 0)) }

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
    override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0

    companion object {
        val URI: Uri = Uri.parse("content://dev.vuppienne.status")
    }
}
