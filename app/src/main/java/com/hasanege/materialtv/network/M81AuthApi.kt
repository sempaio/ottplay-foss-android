package com.hasanege.materialtv.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.POST

object M81Panel {
    const val BASE_URL = "https://panel.taila5c5c2.ts.net/"
}

@Serializable
data class M81LoginRequest(
    val login: String,
    val password: String,
    @SerialName("device_id") val deviceId: String
)

@Serializable
data class M81SessionRequest(
    @SerialName("session_token") val sessionToken: String,
    @SerialName("device_id") val deviceId: String
)

@Serializable
data class M81LoginResponse(
    val authorized: Boolean = false,
    @SerialName("access_token") val accessToken: String? = null,
    @SerialName("session_token") val sessionToken: String? = null,
    @SerialName("token_type") val tokenType: String? = null,
    @SerialName("client_name") val clientName: String? = null,
    val status: String? = null,
    @SerialName("expires_in_seconds") val expiresInSeconds: Long? = null
)

@Serializable
data class M81ValidateResponse(
    val authorized: Boolean = false,
    @SerialName("client_name") val clientName: String? = null,
    val status: String? = null
)

interface M81AuthApi {
    @POST("app/auth/login")
    suspend fun login(@Body request: M81LoginRequest): M81LoginResponse

    @POST("app/auth/validate")
    suspend fun validate(@Body request: M81SessionRequest): M81ValidateResponse

    @POST("app/auth/logout")
    suspend fun logout(@Body request: M81SessionRequest): Map<String, Boolean>

    @GET("app/playback/{kind}/{streamId}.{extension}")
    suspend fun resolvePlayback(
        @Path("kind") kind: String,
        @Path("streamId") streamId: Int,
        @Path("extension") extension: String
    ): Response<Unit>
}
