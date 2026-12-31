package com.lowkey.music.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Fires immediately after Android replaces Lowkey with a newer APK so the downloaded
 * ~21 MB update installer in cache/updates/ is freed even before the user reopens the app.
 */
class PackageReplacedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent?.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val appContext = context.applicationContext
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                AppStorageCleaner.onAppVersionChanged(appContext, force = true)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
