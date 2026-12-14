package com.self.couplelocator.data

import org.json.JSONObject

data class Snapshot(
    val name: String = "",
    val lat: Double? = null,
    val lng: Double? = null,
    val acc: Float? = null,
    val ts: Long = 0L,
    val battery: Int? = null,
    val sharing: Boolean = true
) {
    fun toJson(): String = JSONObject().apply {
        put("v", 1)
        put("n", name)
        put("lat", lat ?: JSONObject.NULL)
        put("lng", lng ?: JSONObject.NULL)
        put("acc", acc ?: JSONObject.NULL)
        put("ts", ts)
        put("bat", battery ?: JSONObject.NULL)
        put("on", sharing)
    }.toString()

    companion object {
        fun fromJson(raw: String): Snapshot? = try {
            val o = JSONObject(raw)
            Snapshot(
                name = o.optString("n", ""),
                lat = if (o.isNull("lat")) null else o.optDouble("lat"),
                lng = if (o.isNull("lng")) null else o.optDouble("lng"),
                acc = if (o.isNull("acc")) null else o.optDouble("acc").toFloat(),
                ts = o.optLong("ts", 0L),
                battery = if (o.isNull("bat")) null else o.optInt("bat"),
                sharing = o.optBoolean("on", true)
            )
        } catch (e: Exception) {
            null
        }
    }
}
