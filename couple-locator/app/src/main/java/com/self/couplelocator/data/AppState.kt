package com.self.couplelocator.data

import kotlinx.coroutines.flow.MutableStateFlow

object AppState {
    val me = MutableStateFlow<Snapshot?>(null)
    val peer = MutableStateFlow<Snapshot?>(null)
    val running = MutableStateFlow(false)
    val status = MutableStateFlow("未启动")
    val lastSync = MutableStateFlow(0L)
}
