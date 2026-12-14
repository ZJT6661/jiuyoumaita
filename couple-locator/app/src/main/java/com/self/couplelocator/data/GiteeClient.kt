package com.self.couplelocator.data

import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

class GiteeClient(
    private val token: String,
    private val owner: String,
    private val repo: String
) {

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build()

    data class Remote(val content: String, val sha: String)

    fun fetch(path: String): Remote? {
        val url = "https://gitee.com/api/v5/repos/$owner/$repo/contents/$path?access_token=$token"
        val request = Request.Builder().url(url).get().build()
        http.newCall(request).execute().use { response ->
            if (response.code == 404) {
                return null
            }
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IOException("读取失败 HTTP ${response.code} ${body.take(120)}")
            }
            val trimmed = body.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("[")) {
                // 文件不存在或路径是目录时，Gitee 会返回 [] 或空内容
                return null
            }
            val json = JSONObject(trimmed)
            val content = json.optString("content")
                .replace("\n", "")
                .replace("\r", "")
            return Remote(content, json.optString("sha"))
        }
    }

    fun upload(path: String, encryptedBase64: String, sha: String?, message: String) {
        val url = "https://gitee.com/api/v5/repos/$owner/$repo/contents/$path"
        val form = FormBody.Builder()
            .add("access_token", token)
            .add("content", encryptedBase64)
            .add("message", message)
            .apply { sha?.let { add("sha", it) } }
            .build()
        val request = Request.Builder().url(url).post(form).build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("上传失败 HTTP ${response.code}")
            }
        }
    }
}
