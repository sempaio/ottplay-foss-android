package com.hasanege.materialtv

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewModelScope
import com.hasanege.materialtv.data.M3uRepository
import com.hasanege.materialtv.model.AuthUserInfo
import com.hasanege.materialtv.network.CredentialsManager
import com.hasanege.materialtv.network.M81LoginRequest
import com.hasanege.materialtv.network.M81Panel
import com.hasanege.materialtv.network.RetrofitClient
import com.hasanege.materialtv.network.SessionManager
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import androidx.lifecycle.ViewModel
import retrofit2.HttpException

@HiltViewModel
class MainViewModel @Inject constructor(
    private val credentialsManager: CredentialsManager,
    private val application: Application
) : ViewModel() {
    // UI State
    var serverUrl by mutableStateOf("")
    var username by mutableStateOf("")
    var password by mutableStateOf("")
    
    var m3uUrl by mutableStateOf("")
    var isStarlinkLogin by mutableStateOf(true)
    var isM3uLogin by mutableStateOf(false)

    var isLoading by mutableStateOf(false)
        private set

    var error by mutableStateOf<String?>(null)
        private set

    fun setSessionNotice(message: String) {
        error = message
    }

    init {
        serverUrl = credentialsManager.getServerUrl() ?: ""
        username = credentialsManager.getUsername() ?: ""
        password = credentialsManager.getPassword() ?: ""
    }

    fun onLoginClick(onSuccess: () -> Unit) {
        when {
            isStarlinkLogin -> loginStarlink(onSuccess)
            isM3uLogin -> loginM3u(onSuccess)
            else -> loginXtream(onSuccess)
        }
    }

    private fun loginStarlink(onSuccess: () -> Unit) {
        val login = username.trim()
        if (login.isBlank() || password.isBlank()) {
            error = "Informe seu usuário e sua senha."
            return
        }

        viewModelScope.launch {
            isLoading = true
            error = null
            try {
                val deviceId = credentialsManager.getOrCreateDeviceId()
                val auth = RetrofitClient.getM81AuthApi().login(
                    M81LoginRequest(
                        login = login,
                        password = password,
                        deviceId = deviceId
                    )
                )
                val token = auth.sessionToken ?: auth.accessToken
                if (!auth.authorized || token.isNullOrBlank()) {
                    throw IllegalStateException("O painel não autorizou este acesso.")
                }

                credentialsManager.saveCredentials(M81Panel.BASE_URL, login, password)
                credentialsManager.saveAppSession(token, deviceId)
                SessionManager.initializeM81(
                    M81Panel.BASE_URL,
                    login,
                    password,
                    token,
                    deviceId
                )

                val response = SessionManager.getApiService().authenticate(login, password)
                val json = Json { ignoreUnknownKeys = true }
                val userInfoJson = (response as? JsonObject)?.get("user_info") as? JsonObject
                val authUserInfo = userInfoJson?.let {
                    json.decodeFromJsonElement(AuthUserInfo.serializer(), it)
                }

                if (authUserInfo?.auth == 1) {
                    SessionManager.userInfo = authUserInfo
                    com.hasanege.materialtv.sync.SyncScheduler.schedulePeriodicSync(
                        application,
                        login,
                        login,
                        password
                    )
                    onSuccess()
                } else {
                    SessionManager.clear()
                    credentialsManager.clearCredentials()
                    error = "Não foi possível carregar sua conta. Confira seus dados e tente novamente."
                }
            } catch (e: HttpException) {
                SessionManager.clear()
                credentialsManager.clearAppSession()
                error = when (e.code()) {
                    401 -> "Usuário ou senha incorretos."
                    403 -> "Sua conta está bloqueada ou vencida. Entre em contato com o atendimento."
                    429 -> "Muitas tentativas de acesso. Aguarde alguns minutos e tente novamente."
                    else -> "Não foi possível acessar o painel. Tente novamente."
                }
            } catch (e: java.net.UnknownHostException) {
                SessionManager.clear()
                error = "Não foi possível encontrar o painel. Verifique sua conexão com a internet."
            } catch (e: Exception) {
                SessionManager.clear()
                credentialsManager.clearAppSession()
                error = "Falha ao entrar no STARLINK IPTV. Verifique sua conexão e tente novamente."
                android.util.Log.e("MainViewModel", "Falha na autenticação STARLINK: ${e.javaClass.simpleName}")
            } finally {
                isLoading = false
            }
        }
    }

    private fun loginM3u(onSuccess: () -> Unit) {
        android.util.Log.d("MainViewModel", "=== M3U Login Started ===")
        android.util.Log.d("MainViewModel", "M3U URL: [REDACTED]")
        
        if (m3uUrl.isBlank()) {
            error = "Informe a URL da lista M3U."
            android.util.Log.e("MainViewModel", "M3U URL is blank")
            return
        }

        // Basic URL validation
        if (!m3uUrl.startsWith("http://") && !m3uUrl.startsWith("https://")) {
            error = "A URL precisa começar com http:// ou https://."
            android.util.Log.e("MainViewModel", "Formato de URL inválido.: ${com.hasanege.materialtv.utils.StringUtils.sanitizeUrl(m3uUrl)}")
            return
        }

        viewModelScope.launch {
            isLoading = true
            error = null
            try {
                android.util.Log.d("MainViewModel", "Fetching M3U playlist...")
                // Fetch and parse the playlist
                M3uRepository.fetchPlaylist(m3uUrl, application)
                
                android.util.Log.d("MainViewModel", "Playlist fetched, size: ${M3uRepository.getPlaylistSize()}")
                
                // Verify playlist is not empty
                if (M3uRepository.getPlaylistSize() == 0) {
                    val errorMsg = "A lista está vazia ou em um formato inválido."
                    error = errorMsg
                    android.util.Log.e("MainViewModel", errorMsg)
                    return@launch
                }
                
                // Save M3U URL for auto-login
                android.util.Log.d("MainViewModel", "Saving M3U URL to credentials...")
                credentialsManager.saveM3uUrl(m3uUrl)
                
                // Initialize session and navigate
                android.util.Log.d("MainViewModel", "Initializing SessionManager with M3U...")
                SessionManager.initializeM3u(m3uUrl)
                
                android.util.Log.d("MainViewModel", "=== M3U Login Successful ===")
                onSuccess()
            } catch (e: java.net.UnknownHostException) {
                val errorMsg = "Não foi possível acessar o servidor. Verifique sua conexão com a internet."
                error = errorMsg
                android.util.Log.e("MainViewModel", errorMsg)
            } catch (e: java.net.MalformedURLException) {
                val errorMsg = "Formato de endereço inválido."
                error = errorMsg
                android.util.Log.e("MainViewModel", errorMsg)
            } catch (e: java.io.IOException) {
                val errorMsg = "Erro de conexão. Verifique sua internet e tente novamente."
                error = errorMsg
                android.util.Log.e("MainViewModel", errorMsg)
            } catch (e: Exception) {
                val errorMsg = "Não foi possível carregar a lista. Confira o endereço e tente novamente."
                error = errorMsg
                android.util.Log.e("MainViewModel", "=== M3U Login Failed ===")
                android.util.Log.e("MainViewModel", "Exception type: ${e.javaClass.name}")
            } finally {
                isLoading = false
                android.util.Log.d("MainViewModel", "M3U login process completed. isLoading=false")
            }
        }
    }

    private fun loginXtream(onSuccess: () -> Unit) {
        if (serverUrl.isBlank() || username.isBlank() || password.isBlank()) {
            error = "Preencha todos os campos."
            return
        }
        val finalUrl = if (serverUrl.startsWith("http://") || serverUrl.startsWith("https://")) {
            serverUrl
        } else {
            "http://$serverUrl"
        }
        authenticateXtream(finalUrl, username, password, onSuccess)
    }

    fun authenticateXtream(server: String, user: String, pass: String, onLoginSuccess: () -> Unit) {
        viewModelScope.launch {
            isLoading = true
            try {
                credentialsManager.clearAppSession()
                SessionManager.initialize(server, username, password)
                val apiService = SessionManager.getApiService()
                val response = apiService.authenticate(user, pass)
                val json = Json { ignoreUnknownKeys = true }

                if (response is JsonObject && "user_info" in response) {
                    val userInfoJson = response["user_info"]
                    if (userInfoJson is JsonObject) {
                        val authUserInfo = json.decodeFromJsonElement(AuthUserInfo.serializer(), userInfoJson)

                        if (authUserInfo.auth == 1) {
                            credentialsManager.saveCredentials(server, user, pass)
                            SessionManager.serverUrl = server
                            SessionManager.username = user
                            SessionManager.password = pass
                            SessionManager.userInfo = authUserInfo

                            com.hasanege.materialtv.sync.SyncScheduler.schedulePeriodicSync(application, user, user, pass)

                            onLoginSuccess()
                        } else {
                            error = "Usuário ou senha incorretos, ou conta inativa."
                            SessionManager.clear()
                            credentialsManager.clearCredentials()
                        }
                    } else {
                        error = "Não foi possível interpretar os dados da conta enviados pelo servidor."
                        SessionManager.clear()
                        credentialsManager.clearCredentials()
                    }
                } else {
                    error = "O servidor enviou uma resposta inesperada durante o login."
                    SessionManager.clear()
                    credentialsManager.clearCredentials()
                }
            } catch (e: Exception) {
                error = "Não foi possível entrar. Verifique seus dados e tente novamente."
                SessionManager.clear()
            } finally {
                isLoading = false
            }
        }
    }
}
