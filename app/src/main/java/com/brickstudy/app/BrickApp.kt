package com.brickstudy.app

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.brickstudy.app.ai.VisionProvider
import com.brickstudy.app.data.Prefs
import com.brickstudy.app.data.SessionStore
import com.brickstudy.app.focus.FocusController
import com.brickstudy.app.focus.FocusService
import com.brickstudy.app.review.ReviewReminder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class BrickApp : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        val prefs = Prefs(this)
        VisionProvider.baseUrl = prefs.aiBaseUrl
        VisionProvider.model = prefs.aiModel
        if (prefs.rememberApiKey && prefs.savedApiKey.isNotBlank()) {
            VisionProvider.token = prefs.savedApiKey
        }
        ReviewReminder.createChannel(this)
        FocusService.createChannel(this)
        runCatching { ReviewReminder.schedule(this) }
        // 崩溃、被杀、重启之后：有会话就续上，没会话却残留锁定就恢复
        appScope.launch { runCatching { FocusController.recoverIfNeeded(this@BrickApp) } }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                runCatching { ReviewReminder.schedule(app) }
                runCatching { FocusController.recoverIfNeeded(app) }
                if (SessionStore(app).active) runCatching { FocusController.openFocusScreen(app) }
            } finally {
                pending.finish()
            }
        }
    }
}
