package io.github.agautheron.famstock.core

import kotlinx.serialization.Serializable
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Nextcloud Login Flow v2: the user logs in in a browser (2FA, SSO… all work),
 * the app polls until the server hands over an app password.
 * https://docs.nextcloud.com/server/latest/developer_manual/client_apis/LoginFlow/
 */
class LoginFlow(private val http: OkHttpClient) {
    @Serializable
    data class Poll(val token: String, val endpoint: String)

    @Serializable
    data class Start(val poll: Poll, val login: String)

    /** Starts a login; open [Start.login] in a browser, then call [poll] until it returns credentials. */
    fun start(server: String): Start {
        val url = normalizeServerUrl(server) + "/index.php/login/v2"
        val request = Request.Builder().url(url).post(ByteArray(0).toRequestBody()).build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw ApiException(response.code, "HTTP ${response.code}")
            return FamStockJson.decodeFromString(response.body.string())
        }
    }

    /** Credentials once the user granted access, null while still waiting. */
    fun poll(start: Start): Credentials? {
        val request = Request.Builder().url(start.poll.endpoint)
            .post(FormBody.Builder().add("token", start.poll.token).build())
            .build()
        http.newCall(request).execute().use { response ->
            if (response.code == 404) return null
            if (!response.isSuccessful) throw ApiException(response.code, "HTTP ${response.code}")
            return FamStockJson.decodeFromString(response.body.string())
        }
    }
}
