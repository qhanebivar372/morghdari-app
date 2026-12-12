package ir.morghdari.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Telephony

// دریافت پاسخ دستگاه؛ حتی وقتی اپ بسته یا صفحه خاموش است اجرا می‌شود.
// فقط پیامک‌های شماره‌ی دستگاه ذخیره می‌شوند و همه‌ی آن‌ها در صفحه‌ی خانه دیده می‌شوند.
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val prefs = ctx.getSharedPreferences("app", Context.MODE_PRIVATE)
        val dev = Util.last10(prefs.getString("device", "") ?: "")
        if (dev.length < 7) return
        val msgs = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        val from = msgs.firstOrNull()?.originatingAddress ?: return
        if (Util.last10(from) != dev) return
        val body = msgs.joinToString("") { it.messageBody ?: "" }.trim()
        val e = prefs.edit()
        val bad = body.startsWith("Invalid", true) || body.startsWith("Wrong", true) || body.startsWith("Error", true) || body.contains("not allowed", true)
        if (bad) {
            e.apply()
            Util.rejectPending(prefs)
        } else if (body.startsWith("T:")) {
            e.remove("pending")
        } else {
            e.apply()
            Util.confirmPending(prefs)
        }
        if (body.startsWith("T:")) e.putString("status", body).putString("status_time", Util.now()).putLong("status_ms", System.currentTimeMillis())
        if (body.startsWith("HEAT:")) e.putString("cfg", body)
        if (body.startsWith("FT:")) e.putString("cfg2", body)
        if (body.startsWith("ADM:")) e.putString("users", body)
        val log = (prefs.getString("log", "") ?: "").split("\n").filter { it.isNotBlank() }.toMutableList()
        log.add(0, Util.now() + "  ←  " + body.replace("\n", " "))
        e.putString("log", log.take(15).joinToString("\n")).apply()
        // صندوق پیام‌های صفحه‌ی خانه: همه‌ی پاسخ‌ها و هشدارها
        Util.addInbox(prefs, body)
        if (Util.isAlert(body)) notifyAlert(ctx, body)
        ctx.sendBroadcast(Intent(Util.ACTION_UPDATE).setPackage(ctx.packageName))
    }

    // اعلان سیستمی برای هشدارها (دمای غیرعادی، خطای سنسور، ریست) تا اپ بسته هم باشد دیده شود
    private fun notifyAlert(ctx: Context, text: String) {
        try {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(NotificationChannel("alerts", "هشدار مرغداری", NotificationManager.IMPORTANCE_HIGH))
            }
            val open = Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            val pi = PendingIntent.getActivity(ctx, 0, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(ctx, "alerts") else @Suppress("DEPRECATION") Notification.Builder(ctx)
            b.setSmallIcon(android.R.drawable.stat_sys_warning)
                .setContentTitle("🐔 هشدار مرغداری")
                .setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setContentIntent(pi)
                .setAutoCancel(true)
            nm.notify((System.currentTimeMillis() % 100000).toInt(), b.build())
        } catch (_: Throwable) {
            // اجازه‌ی اعلان داده نشده؛ پیام همچنان در صفحه‌ی خانه ذخیره است
        }
    }
}
