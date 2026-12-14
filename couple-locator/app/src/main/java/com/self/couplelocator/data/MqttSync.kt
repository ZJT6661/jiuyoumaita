package com.self.couplelocator.data

import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken
import org.eclipse.paho.client.mqttv3.MqttCallbackExtended
import org.eclipse.paho.client.mqttv3.MqttClient
import org.eclipse.paho.client.mqttv3.MqttConnectOptions
import org.eclipse.paho.client.mqttv3.MqttMessage
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence
import java.security.MessageDigest
import java.util.UUID

class MqttSync(
    private val brokerUrl: String,
    pairCode: String,
    role: String
) {

    private val clientId = "couple-" + UUID.randomUUID().toString().replace("-", "").take(12)
    private var client: MqttClient? = null

    private val topic = buildTopic(pairCode, role)
    private val peerTopic = buildTopic(pairCode, if (role == "A") "B" else "A")

    fun connect(onMessage: (String) -> Unit, onState: (String) -> Unit): Boolean {
        if (client?.isConnected == true) return true
        return try {
            val options = MqttConnectOptions().apply {
                isAutomaticReconnect = true
                isCleanSession = true
                connectionTimeout = 10
                keepAliveInterval = 30
            }
            val newClient = MqttClient(brokerUrl, clientId, MemoryPersistence())
            newClient.setCallback(object : MqttCallbackExtended {
                override fun connectComplete(reconnect: Boolean, serverURI: String?) {
                    onState(if (reconnect) "已重连" else "已连接")
                    runCatching { newClient.subscribe(peerTopic, 1) }
                }

                override fun messageArrived(topic: String?, message: MqttMessage?) {
                    val payload = message?.payload ?: return
                    onMessage(String(payload, Charsets.UTF_8))
                }

                override fun connectionLost(cause: Throwable?) {
                    onState("已断开，重连中")
                }

                override fun deliveryComplete(token: IMqttDeliveryToken?) = Unit
            })
            newClient.connect(options)
            client = newClient
            runCatching { newClient.subscribe(peerTopic, 1) }
            onState("已连接")
            true
        } catch (e: Exception) {
            onState("连接失败：${e.message}")
            false
        }
    }

    fun publish(payload: String): Boolean = try {
        val current = client
        if (current == null || !current.isConnected) {
            false
        } else {
            val message = MqttMessage(payload.toByteArray(Charsets.UTF_8)).apply { qos = 1 }
            current.publish(topic, message)
            true
        }
    } catch (e: Exception) {
        false
    }

    fun close() {
        runCatching { client?.disconnect() }
        runCatching { client?.close() }
        client = null
    }

    companion object {
        private fun buildTopic(pairCode: String, role: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(pairCode.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
                .take(16)
            return "coupleloc/$digest/${role.lowercase()}"
        }
    }
}
