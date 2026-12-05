package com.hasanege.materialtv.network

import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import com.hasanege.materialtv.utils.StringUtils
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit

object RetrofitClient {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    // Usa o TLS padrão do Android/OkHttp: certificados e hostname são sempre verificados.
    // A antiga configuração aceitava qualquer certificado e hostname, expondo as credenciais.
    val safeOkHttpClient: OkHttpClient by lazy {
        val sessionHeadersInterceptor = Interceptor { chain ->
            val request = chain.request()
            val configuredHost = SessionManager.serverUrl
                ?.let { runCatching { java.net.URI(it).host }.getOrNull() }
            val isConfiguredServer = !configuredHost.isNullOrBlank() &&
                request.url.host.equals(configuredHost, ignoreCase = true)
            val token = SessionManager.appSessionToken
            val deviceId = SessionManager.appDeviceId

            val builder = request.newBuilder()
            if (isConfiguredServer && !token.isNullOrBlank() && !deviceId.isNullOrBlank()) {
                builder.header("Authorization", "Bearer $token")
                builder.header("X-Device-ID", deviceId)
                builder.header("X-Starlink-App", "android")
            }
            chain.proceed(builder.build())
        }

        val headersInterceptor = Interceptor { chain ->
            val request = chain.request()
            val builder = request.newBuilder()
            if (request.header("User-Agent") == null) {
                builder.header(
                    "User-Agent",
                    "STARLINK-IPTV-Android"
                )
            }
            builder.header("x-requested-with", "com.starlink.iptv.android")
            chain.proceed(builder.build())
        }

        val loggingInterceptor = Interceptor { chain ->
            val request = chain.request()
            val safeUrl = StringUtils.sanitizeUrl(request.url.toString())
            android.util.Log.d("RetrofitClient", "Request: ${request.method} $safeUrl")
            val response = try {
                chain.proceed(request)
            } catch (e: Exception) {
                android.util.Log.e("RetrofitClient", "Request failed: $safeUrl | ${e.javaClass.simpleName}")
                throw e
            }
            android.util.Log.d("RetrofitClient", "Response: ${response.code} for $safeUrl")
            response
        }

        OkHttpClient.Builder()
            .addInterceptor(loggingInterceptor)
            .addInterceptor(headersInterceptor)
            .addInterceptor(sessionHeadersInterceptor)
            .build()
    }

    fun getClient(baseUrl: String): XtreamApiService {
        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(safeOkHttpClient)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(XtreamApiService::class.java)
    }

    fun getM81AuthApi(baseUrl: String = M81Panel.BASE_URL): M81AuthApi {
        // O endpoint de reprodução precisa devolver o redirecionamento sem segui-lo,
        // evitando enviar o token do painel ao servidor externo de mídia.
        val noRedirectClient = safeOkHttpClient.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(noRedirectClient)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(M81AuthApi::class.java)
    }

    fun getTmdbClient(): com.hasanege.materialtv.network.tmdb.TmdbApiService {
        return Retrofit.Builder()
            .baseUrl("https://api.themoviedb.org/3/")
            .client(safeOkHttpClient)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(com.hasanege.materialtv.network.tmdb.TmdbApiService::class.java)
    }

    fun getSkipDbClient(): com.hasanege.materialtv.network.skipdb.SkipDbApiService {
        return Retrofit.Builder()
            .baseUrl("https://api.skipdb.tv/")
            .client(safeOkHttpClient)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(com.hasanege.materialtv.network.skipdb.SkipDbApiService::class.java)
    }

    fun getOpenSubtitlesClient(): com.hasanege.materialtv.network.opensubtitles.OpenSubtitlesApiService {
        return Retrofit.Builder()
            .baseUrl("https://api.opensubtitles.com/")
            .client(safeOkHttpClient)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(com.hasanege.materialtv.network.opensubtitles.OpenSubtitlesApiService::class.java)
    }
}
