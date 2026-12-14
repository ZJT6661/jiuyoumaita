package com.self.couplelocator.data

import android.content.Context

data class Config(
    val broker: String = "tcp://broker.emqx.io:1883",
    val pairCode: String = "",
    val myName: String = "我",
    val peerName: String = "TA",
    val role: String = "A",
    val sharing: Boolean = false
) {
    val ready: Boolean
        get() = broker.isNotBlank() && pairCode.length >= 8

    val salt: String
        get() = "couple-locator"
}

class ConfigStore(context: Context) {

    private val sp = context.applicationContext
        .getSharedPreferences("couple_cfg", Context.MODE_PRIVATE)

    fun load(): Config = Config(
        broker = sp.getString("broker", "tcp://broker.emqx.io:1883")
            ?: "tcp://broker.emqx.io:1883",
        pairCode = sp.getString("pairCode", "") ?: "",
        myName = sp.getString("myName", "我") ?: "我",
        peerName = sp.getString("peerName", "TA") ?: "TA",
        role = sp.getString("role", "A") ?: "A",
        sharing = sp.getBoolean("sharing", false)
    )

    fun save(config: Config) {
        sp.edit()
            .putString("broker", config.broker)
            .putString("pairCode", config.pairCode)
            .putString("myName", config.myName)
            .putString("peerName", config.peerName)
            .putString("role", config.role)
            .putBoolean("sharing", config.sharing)
            .apply()
    }

    fun setSharing(value: Boolean) {
        sp.edit().putBoolean("sharing", value).apply()
    }
}
