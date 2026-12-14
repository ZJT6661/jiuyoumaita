package com.self.couplelocator.data

import android.content.Context

data class Config(
    val token: String = "",
    val owner: String = "",
    val repo: String = "",
    val passphrase: String = "",
    val salt: String = "couple-locator",
    val myName: String = "我",
    val peerName: String = "TA",
    val role: String = "A",
    val sharing: Boolean = false
) {
    val ready: Boolean
        get() = token.isNotBlank() && owner.isNotBlank() && repo.isNotBlank() && passphrase.length >= 6

    val myPath: String
        get() = "loc/${role.lowercase()}.json"

    val peerPath: String
        get() = "loc/${if (role == "A") "b" else "a"}.json"
}

class ConfigStore(context: Context) {

    private val sp = context.applicationContext
        .getSharedPreferences("couple_cfg", Context.MODE_PRIVATE)

    fun load(): Config = Config(
        token = sp.getString("token", "") ?: "",
        owner = sp.getString("owner", "") ?: "",
        repo = sp.getString("repo", "") ?: "",
        passphrase = sp.getString("passphrase", "") ?: "",
        salt = sp.getString("salt", "couple-locator") ?: "couple-locator",
        myName = sp.getString("myName", "我") ?: "我",
        peerName = sp.getString("peerName", "TA") ?: "TA",
        role = sp.getString("role", "A") ?: "A",
        sharing = sp.getBoolean("sharing", false)
    )

    fun save(config: Config) {
        sp.edit()
            .putString("token", config.token)
            .putString("owner", config.owner)
            .putString("repo", config.repo)
            .putString("passphrase", config.passphrase)
            .putString("salt", config.salt)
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
