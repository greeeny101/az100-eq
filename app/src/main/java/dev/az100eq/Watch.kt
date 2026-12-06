package dev.az100eq

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import dev.az100eq.core.Firmware
import org.json.JSONObject

/** What the app remembers about the earbuds' firmware and their custom slots (for the post-update check). */
class FirmwareStore(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("firmware", Context.MODE_PRIVATE)

    data class Known(val version: String, val since: Long)
    data class SlotSnap(val agent: String?, val partner: String?)
    data class Snapshot(val version: String, val at: Long, val slots: Map<Int, SlotSnap>)
    data class NoticeRecord(val notice: Firmware.Notice, val title: String?, val text: String?, val at: Long)

    var known: Known?
        get() = prefs.getString("known", null)?.let { Known(it, prefs.getLong("knownSince", 0)) }
        set(v) { prefs.edit().putString("known", v?.version).putLong("knownSince", v?.since ?: 0).apply() }

    var snapshot: Snapshot?
        get() = prefs.getString("snapshot", null)?.let { s ->
            val j = JSONObject(s)
            val slots = j.getJSONObject("slots")
            Snapshot(j.getString("version"), j.getLong("at"), slots.keys().asSequence().associate { k ->
                val o = slots.getJSONObject(k)
                k.toInt() to SlotSnap(o.optString("agent").ifEmpty { null }, o.optString("partner").ifEmpty { null })
            })
        }
        set(v) {
            if (v == null) { prefs.edit().remove("snapshot").apply(); return }
            val slots = JSONObject()
            v.slots.forEach { (k, s) -> slots.put(k.toString(), JSONObject().put("agent", s.agent ?: "").put("partner", s.partner ?: "")) }
            prefs.edit().putString("snapshot", JSONObject().put("version", v.version).put("at", v.at).put("slots", slots).toString()).apply()
        }

    var lastNotice: NoticeRecord?
        get() = prefs.getString("notice", null)?.let { n ->
            runCatching { Firmware.Notice.valueOf(n) }.getOrNull()?.let {
                NoticeRecord(it, prefs.getString("noticeTitle", null), prefs.getString("noticeText", null), prefs.getLong("noticeAt", 0))
            }
        }
        set(v) {
            prefs.edit().putString("notice", v?.notice?.name).putString("noticeTitle", v?.title)
                .putString("noticeText", v?.text).putLong("noticeAt", v?.at ?: 0).apply()
        }
}

/**
 * Watches the Technics app's firmware notifications (needs notification access, granted by the user in Settings)
 * and posts a reminder to check the favourites after an update. Never touches the Technics app's notifications.
 */
class NoticeListener : NotificationListenerService() {
    override fun onListenerConnected() {
        Log.i(TAG, "notification listener connected")
        runCatching { activeNotifications }.getOrNull()?.forEach { handle(it, fresh = false) }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) = handle(sbn, fresh = true)

    private fun handle(sbn: StatusBarNotification, fresh: Boolean) {
        val notice = Firmware.classify(sbn.packageName, sbn.id, sbn.tag, allowTest = BuildConfig.DEBUG) ?: return
        val store = FirmwareStore(this)
        if (store.lastNotice?.at == sbn.postTime) return
        val ex = sbn.notification.extras
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val text = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: ex.getCharSequence(Notification.EXTRA_TEXT))?.toString()
        store.lastNotice = FirmwareStore.NoticeRecord(notice, title, text, sbn.postTime)
        Log.i(TAG, "Technics notice: $notice ($title / $text)")
        if (fresh) remind(this, notice)
    }

    companion object {
        private const val CHANNEL = "firmware"

        fun remind(ctx: Context, notice: Firmware.Notice) {
            val (title, text) = when (notice) {
                Firmware.Notice.ANNOUNCED, Firmware.Notice.DOWNLOADED -> "Earbud firmware update available" to
                    "Install it in the Technics app if you want it. Afterwards, open AZ100 EQ: it checks that your favourites survived."
                Firmware.Notice.COMPLETE -> "Earbud firmware updated" to
                    "Open AZ100 EQ and connect: it checks your three favourites against the new firmware."
                Firmware.Notice.UPDATING -> return
            }
            if (ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                Log.i(TAG, "reminder not shown: no notification permission"); return
            }
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Firmware reminders", NotificationManager.IMPORTANCE_DEFAULT))
            val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            nm.notify(1, Notification.Builder(ctx, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle(title).setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setContentIntent(open).setAutoCancel(true).build())
        }
    }
}
