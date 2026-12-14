package com.self.couplelocator.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.self.couplelocator.data.AppState
import com.self.couplelocator.data.Config
import com.self.couplelocator.data.ConfigStore
import com.self.couplelocator.service.LocationService
import com.self.couplelocator.util.distanceMeters
import com.self.couplelocator.util.formatDistance
import com.self.couplelocator.util.timeAgo

private val HintColor = Color(0xFF7A6E72)

@Composable
fun CoupleApp() {
    val context = LocalContext.current
    val store = remember { ConfigStore(context) }
    var config by remember { mutableStateOf(store.load()) }
    var editing by remember { mutableStateOf(!config.ready) }

    LaunchedEffect(Unit) {
        if (config.sharing && config.ready) {
            runCatching { LocationService.start(context) }
        }
    }

    if (editing) {
        SetupScreen(
            initial = config,
            canCancel = config.ready,
            onCancel = { editing = false },
            onSave = { updated ->
                store.save(updated)
                config = updated
                editing = false
            }
        )
    } else {
        HomeScreen(
            config = config,
            onEdit = { editing = true },
            onStart = {
                store.setSharing(true)
                config = config.copy(sharing = true)
                LocationService.start(context)
            },
            onStop = {
                store.setSharing(false)
                config = config.copy(sharing = false)
                LocationService.stop(context)
            }
        )
    }
}

@Composable
private fun HomeScreen(
    config: Config,
    onEdit: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit
) {
    val context = LocalContext.current
    val me by AppState.me.collectAsState()
    val peer by AppState.peer.collectAsState()
    val running by AppState.running.collectAsState()
    val status by AppState.status.collectAsState()
    val lastSync by AppState.lastSync.collectAsState()

    var showBackgroundDialog by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            Toast.makeText(context, "需要定位权限才能共享位置", Toast.LENGTH_LONG).show()
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_BACKGROUND_LOCATION
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            showBackgroundDialog = true
        } else {
            onStart()
        }
    }

    if (showBackgroundDialog) {
        AlertDialog(
            onDismissRequest = { showBackgroundDialog = false },
            title = { Text("还需要「始终允许」定位") },
            text = {
                Text("锁屏后继续同步位置，需要在系统设置里把位置权限改成「始终允许」。暂时不改也可以，但锁屏后对方会看到你的位置停更。")
            },
            confirmButton = {
                TextButton(onClick = {
                    showBackgroundDialog = false
                    val intent = Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:${context.packageName}")
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                }) { Text("去设置") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showBackgroundDialog = false
                    onStart()
                }) { Text("只在前台运行") }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("同心定位", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text(
                    "只在你和 ${config.peerName} 之间同步，服务器只存密文",
                    fontSize = 12.sp,
                    color = HintColor
                )
            }
            TextButton(onClick = onEdit) { Text("设置") }
        }

        Spacer(Modifier.height(16.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp)
        ) {
            Column(Modifier.padding(20.dp)) {
                Text(
                    "${config.peerName} 的位置",
                    fontSize = 13.sp,
                    color = HintColor
                )
                Spacer(Modifier.height(8.dp))

                val peerSnapshot = peer
                if (peerSnapshot == null) {
                    Text("还没有收到对方的位置", fontSize = 18.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(6.dp))
                    Text("让对方也保存同样的配置并打开共享。", fontSize = 12.sp, color = HintColor)
                } else {
                    val lat = peerSnapshot.lat
                    val lng = peerSnapshot.lng
                    if (!peerSnapshot.sharing || lat == null || lng == null) {
                        Text("对方已暂停共享", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(6.dp))
                        Text("最后更新：${timeAgo(peerSnapshot.ts)}", fontSize = 12.sp, color = HintColor)
                    } else {
                        val mineLat = me?.lat
                        val mineLng = me?.lng
                        val distance = if (mineLat != null && mineLng != null) {
                            distanceMeters(mineLat, mineLng, lat, lng)
                        } else {
                            null
                        }
                        Text(
                            distance?.let { formatDistance(it) } ?: "—",
                            fontSize = 34.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text("直线距离", fontSize = 12.sp, color = HintColor)
                        Spacer(Modifier.height(10.dp))
                        val extras = buildString {
                            append("更新于 ${timeAgo(peerSnapshot.ts)}")
                            peerSnapshot.acc?.let { append(" · 精度 ${it.toInt()} m") }
                            peerSnapshot.battery?.let { append(" · 电量 $it%") }
                        }
                        Text(extras, fontSize = 12.sp, color = HintColor)
                        Spacer(Modifier.height(12.dp))
                        OutlinedButton(onClick = { openMap(context, lat, lng) }) {
                            Text("在地图中查看")
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp)
        ) {
            Column(Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("我的状态", fontSize = 13.sp, color = HintColor, modifier = Modifier.weight(1f))
                    Text(
                        if (running) "共享中" else "未开启",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (running) Color(0xFF2E9E5B) else HintColor
                    )
                }
                Spacer(Modifier.height(10.dp))
                val mine = me
                val mineText = if (mine != null && mine.lat != null) {
                    "定位精度 ${mine.acc?.toInt() ?: "-"} m · ${timeAgo(mine.ts)}"
                } else {
                    "尚未获取到定位"
                }
                Text(mineText, fontSize = 13.sp)
                Spacer(Modifier.height(4.dp))
                Text(status, fontSize = 13.sp, color = HintColor)
                Spacer(Modifier.height(4.dp))
                Text(
                    "最近同步：${timeAgo(lastSync)}",
                    fontSize = 12.sp,
                    color = HintColor
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Button(
                onClick = {
                    if (running) {
                        onStop()
                    } else {
                        val permissions = mutableListOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                        )
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        permissionLauncher.launch(permissions.toTypedArray())
                    }
                },
                modifier = Modifier.weight(1f)
            ) {
                Text(if (running) "停止共享" else "开始共享")
            }

            OutlinedButton(
                onClick = { LocationService.syncNow(context) },
                enabled = running,
                modifier = Modifier.weight(1f)
            ) {
                Text("立即同步")
            }
        }

        Spacer(Modifier.height(16.dp))

        Text(
            "提示：把应用加入电池优化白名单、允许自启动，锁屏后位置更新会更稳定。" +
                "同步间隔约 15 秒，取决于网络与 Gitee 接口响应。",
            fontSize = 11.sp,
            color = HintColor
        )
    }
}

@Composable
private fun SetupScreen(
    initial: Config,
    canCancel: Boolean,
    onCancel: () -> Unit,
    onSave: (Config) -> Unit
) {
    var config by remember { mutableStateOf(initial) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp)
    ) {
        Text("配对设置", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text(
            "两台手机填同一个 Gitee 私有仓库、同一口令和盐；角色一个选 A、一个选 B。" +
                "私密仓库里只保存加密后的位置，没有令牌的人无法读取。",
            fontSize = 12.sp,
            color = HintColor
        )

        Spacer(Modifier.height(16.dp))

        Text("我是", fontSize = 13.sp, color = HintColor)
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = config.role == "A",
                onClick = { config = config.copy(role = "A") },
                label = { Text("A") }
            )
            FilterChip(
                selected = config.role == "B",
                onClick = { config = config.copy(role = "B") },
                label = { Text("B") }
            )
        }

        Spacer(Modifier.height(10.dp))

        Field("我的名字", config.myName) { config = config.copy(myName = it) }
        Field("TA 的名字", config.peerName) { config = config.copy(peerName = it) }
        Field("Gitee 私人令牌", config.token, isPassword = true) {
            config = config.copy(token = it.trim())
        }
        Field("仓库所有者（用户名）", config.owner) {
            config = config.copy(owner = it.trim())
        }
        Field("仓库名称", config.repo) { config = config.copy(repo = it.trim()) }
        Field("共享口令（至少 6 位）", config.passphrase, isPassword = true) {
            config = config.copy(passphrase = it)
        }
        Field("盐（两端保持一致）", config.salt) {
            config = config.copy(salt = it.trim())
        }

        Spacer(Modifier.height(8.dp))

        Button(
            onClick = { onSave(config) },
            enabled = config.ready,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("保存")
        }

        if (canCancel) {
            TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) {
                Text("取消")
            }
        }

        Spacer(Modifier.height(16.dp))

        Text(
            "准备步骤：1. 在 Gitee 新建一个私有仓库；2. 在「设置 → 私人令牌」生成令牌，" +
                "勾选 projects 权限；3. 两台手机填写同一个仓库、口令和盐。",
            fontSize = 11.sp,
            color = HintColor
        )
    }
}

@Composable
private fun Field(
    label: String,
    value: String,
    isPassword: Boolean = false,
    onChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        visualTransformation = if (isPassword) {
            PasswordVisualTransformation()
        } else {
            VisualTransformation.None
        },
        modifier = Modifier.fillMaxWidth()
    )
    Spacer(Modifier.height(8.dp))
}

private fun openMap(context: Context, lat: Double, lng: Double) {
    val amap = Intent(
        Intent.ACTION_VIEW,
        Uri.parse("androidamap://viewMap?sourceApplication=couple&lat=$lat&lon=$lng&dev=0")
    ).setPackage("com.autonavi.minimap").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    try {
        context.startActivity(amap)
    } catch (e: Exception) {
        val geo = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("geo:$lat,$lng?q=$lat,$lng")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(geo)
        } catch (e2: Exception) {
            Toast.makeText(context, "没有找到可用的地图应用", Toast.LENGTH_SHORT).show()
        }
    }
}
