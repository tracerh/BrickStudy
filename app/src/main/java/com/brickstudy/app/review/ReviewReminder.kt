package com.brickstudy.app.review

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.brickstudy.app.MainActivity
import com.brickstudy.app.R
import com.brickstudy.app.data.AppDatabase
import com.brickstudy.app.data.ImageStore
import com.brickstudy.app.data.Prefs
import com.brickstudy.app.data.imageNames
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.Calendar

object ReviewReminder {
    const val CHANNEL = "review"
    private const val REQ = 1001
    private const val NOTIFY_ID = 2001

    fun createChannel(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "错题复习提醒", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "按遗忘曲线推送当天要复习的错题"
            }
        )
    }

    /** 安排下一次提醒（每天固定时间） */
    fun schedule(ctx: Context) {
        val p = Prefs(ctx)
        val c = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, p.reminderHour)
            set(Calendar.MINUTE, p.reminderMinute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis() + 1000) add(Calendar.DAY_OF_YEAR, 1)
        }
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(
            ctx, REQ, Intent(ctx, ReviewReminderReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
        if (canExact) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, c.timeInMillis, pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, c.timeInMillis, pi)
        }
    }

    suspend fun notifyDue(ctx: Context) {
        val due = AppDatabase.get(ctx).mistakes().due(System.currentTimeMillis())
        if (due.isEmpty()) return
        val open = PendingIntent.getActivity(
            ctx, 0,
            Intent(ctx, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_ROUTE, "review")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val first = due.first()
        val subjects = due.groupingBy { it.subject }.eachCount()
            .entries.joinToString("、") { "${it.key}${it.value}题" }
        val builder = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("今天有 ${due.size} 道错题该复习了")
            .setContentText(subjects)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)

        // 把第一道题的照片直接推到通知里
        val bmp = first.imageNames().firstOrNull()?.let { ImageStore.thumbnail(ctx, it) }
        if (bmp != null) {
            builder.setLargeIcon(bmp)
            builder.setStyle(
                NotificationCompat.BigPictureStyle()
                    .bigPicture(bmp)
                    .setSummaryText("${first.subject} · ${first.reasonType}，先想想再点开")
            )
        }
        runCatching { NotificationManagerCompat.from(ctx).notify(NOTIFY_ID, builder.build()) }
    }
}

class ReviewReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val pending = goAsync()
        val app = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                ReviewReminder.notifyDue(app)
                ReviewReminder.schedule(app)
            } finally {
                pending.finish()
            }
        }
    }
}
