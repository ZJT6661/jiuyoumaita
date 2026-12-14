package com.self.couplelocator.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.self.couplelocator.data.ConfigStore

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val config = ConfigStore(context).load()
        if (config.sharing && config.ready) {
            runCatching { LocationService.start(context) }
        }
    }
}
