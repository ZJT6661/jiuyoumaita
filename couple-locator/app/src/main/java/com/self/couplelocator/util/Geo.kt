package com.self.couplelocator.util

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

fun distanceMeters(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
    val earthRadius = 6_371_000.0
    val dLat = Math.toRadians(lat2 - lat1)
    val dLng = Math.toRadians(lng2 - lng1)
    val a = sin(dLat / 2).pow(2) +
        cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLng / 2).pow(2)
    return 2 * earthRadius * asin(min(1.0, sqrt(a)))
}

fun formatDistance(meters: Double): String =
    if (meters < 1000) "${meters.toInt()} m" else String.format("%.1f km", meters / 1000)

fun timeAgo(ts: Long): String {
    if (ts <= 0L) return "—"
    val delta = System.currentTimeMillis() - ts
    if (delta < 0) return "刚刚"
    return when {
        delta < 60_000 -> "${delta / 1000} 秒前"
        delta < 3_600_000 -> "${delta / 60_000} 分钟前"
        delta < 86_400_000 -> "${delta / 3_600_000} 小时前"
        else -> "${delta / 86_400_000} 天前"
    }
}
