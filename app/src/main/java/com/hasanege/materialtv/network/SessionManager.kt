package com.hasanege.materialtv.network

import com.hasanege.materialtv.model.AuthUserInfo

object SessionManager {
    enum class LoginType {
        XTREAM,
        M3U
    }

    var loginType: LoginType = LoginType.XTREAM

    // Xtream Specific
    var serverUrl: String? = null
    var username: String? = null
    var password: String? = null
    var userInfo: AuthUserInfo? = null

    // M3U Specific
    var m3uUrl: String? = null

    private var apiService: XtreamApiService? = null

    // Token temporário do painel M81, vinculado a esta instalação.
    var appSessionToken: String? = null
        private set
    var appDeviceId: String? = null
        private set

    fun initialize(baseUrl: String, user: String, pass: String) {
        loginType = LoginType.XTREAM
        appSessionToken = null
        appDeviceId = null
        val correctedBaseUrl = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"
        serverUrl = correctedBaseUrl
        username = user
        password = pass
        apiService = RetrofitClient.getClient(correctedBaseUrl)
    }

    fun initializeM81(baseUrl: String, user: String, pass: String, token: String, deviceId: String) {
        initialize(baseUrl, user, pass)
        appSessionToken = token
        appDeviceId = deviceId
    }

    fun initializeM3u(url: String) {
        loginType = LoginType.M3U
        appSessionToken = null
        appDeviceId = null
        m3uUrl = url
        // No API service needed for M3U
    }

    fun getApiService(): XtreamApiService {
        return apiService ?: throw IllegalStateException("SessionManager not initialized. Call initialize() first.")
    }

    fun isInitialized(): Boolean {
        return if (loginType == LoginType.XTREAM) {
            apiService != null
        } else {
            !m3uUrl.isNullOrBlank()
        }
    }

    fun buildStreamUrl(kind: String, id: Any?, extension: String): String {
        val base = (serverUrl ?: "").trimEnd('/')
        val user = username ?: ""
        val pass = password ?: ""
        val cleanExt = extension.trimStart('.').ifBlank { if (kind == "live") "ts" else "mp4" }
        return "$base/$kind/$user/$pass/$id.$cleanExt"
    }

    fun clear() {
        loginType = LoginType.XTREAM
        serverUrl = null
        username = null
        password = null
        userInfo = null
        apiService = null
        appSessionToken = null
        appDeviceId = null
        m3uUrl = null
    }
}
