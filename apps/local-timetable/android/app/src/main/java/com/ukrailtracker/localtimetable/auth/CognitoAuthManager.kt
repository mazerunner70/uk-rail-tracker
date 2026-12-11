package com.ukrailtracker.localtimetable.auth

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.util.Base64
import androidx.browser.customtabs.CustomTabsIntent
import com.ukrailtracker.localtimetable.config.AppConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Cognito Hosted UI (PKCE) — FE [cognitoAuth.ts] parity.
 * Bearer for API Gateway is the **ID token** (`aud` = app client id).
 */
class CognitoAuthManager(
    context: Context,
    private val config: AppConfig,
    private val http: OkHttpClient = OkHttpClient(),
) {
    private val appContext = context.applicationContext
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val mutex = Mutex()

    private val _authenticated = MutableStateFlow(readTokens() != null)
    val authenticated: StateFlow<Boolean> = _authenticated.asStateFlow()

    val authEnabled: Boolean get() = config.authEnabled

    fun beginSignIn() {
        require(config.authEnabled) { "Cognito not configured" }
        val verifier = b64Url(randomBytes(32))
        val challenge = b64Url(sha256(verifier))
        val state = b64Url(randomBytes(16))
        prefs.edit()
            .putString(KEY_VERIFIER, verifier)
            .putString(KEY_STATE, state)
            .apply()
        val url = Uri.parse("https://${config.cognitoDomain}/oauth2/authorize").buildUpon()
            .appendQueryParameter("client_id", config.cognitoClientId)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("scope", "openid email profile")
            .appendQueryParameter("redirect_uri", config.cognitoRedirectUri)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("state", state)
            .build()
        launchCustomTab(url)
    }

    /**
     * Completes the Hosted UI redirect if [intent] carries our callback.
     * @return true when tokens were stored from this intent
     */
    suspend fun completeRedirectIfPresent(intent: Intent?): Boolean {
        if (!config.authEnabled || intent == null) return false
        val uri = intent.data ?: return false
        if (!isCallbackUri(uri)) return false
        val err = uri.getQueryParameter("error")
        if (!err.isNullOrBlank()) {
            clearTokens()
            throw IllegalStateException("cognito: $err")
        }
        val code = uri.getQueryParameter("code") ?: return false
        val state = uri.getQueryParameter("state")
        val expectedState = prefs.getString(KEY_STATE, null)
        val verifier = prefs.getString(KEY_VERIFIER, null)
        if (verifier.isNullOrBlank() || expectedState.isNullOrBlank() || state != expectedState) {
            clearTokens()
            throw IllegalStateException("cognito: oauth state/verifier mismatch")
        }
        val tokens = exchangeCode(code, verifier)
        writeTokens(tokens)
        prefs.edit().remove(KEY_VERIFIER).remove(KEY_STATE).apply()
        _authenticated.value = true
        return true
    }

    fun signOutLocal() {
        clearTokens()
        _authenticated.value = false
    }

    fun signOutHostedUi() {
        clearTokens()
        _authenticated.value = false
        if (!config.authEnabled) return
        val url = Uri.parse("https://${config.cognitoDomain}/logout").buildUpon()
            .appendQueryParameter("client_id", config.cognitoClientId)
            .appendQueryParameter("logout_uri", config.cognitoLogoutUri)
            .build()
        launchCustomTab(url)
    }

    private fun launchCustomTab(url: Uri) {
        val intent = CustomTabsIntent.Builder().build().intent.apply {
            data = url
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        appContext.startActivity(intent)
    }

    /** ID token for API Gateway JWT authorizer (FE parity). */
    suspend fun getBearerToken(): String? = mutex.withLock {
        if (!config.authEnabled) return null
        var t = readTokens() ?: return null
        if (System.currentTimeMillis() < t.expiresAt) return t.idToken
        val refresh = t.refreshToken
        if (refresh.isNullOrBlank()) {
            clearTokens()
            _authenticated.value = false
            return null
        }
        return try {
            t = refreshTokens(refresh)
            writeTokens(t)
            _authenticated.value = true
            t.idToken
        } catch (_: Exception) {
            clearTokens()
            _authenticated.value = false
            null
        }
    }

    private fun isCallbackUri(uri: Uri): Boolean {
        val expected = Uri.parse(config.cognitoRedirectUri)
        return uri.scheme == expected.scheme &&
            uri.host == expected.host &&
            (uri.path ?: "/") == (expected.path ?: "/")
    }

    private suspend fun exchangeCode(code: String, verifier: String): CognitoTokens =
        withContext(Dispatchers.IO) {
            val body = FormBody.Builder()
                .add("grant_type", "authorization_code")
                .add("client_id", config.cognitoClientId)
                .add("code", code)
                .add("redirect_uri", config.cognitoRedirectUri)
                .add("code_verifier", verifier)
                .build()
            postToken(body)
        }

    private suspend fun refreshTokens(refreshToken: String): CognitoTokens =
        withContext(Dispatchers.IO) {
            val body = FormBody.Builder()
                .add("grant_type", "refresh_token")
                .add("client_id", config.cognitoClientId)
                .add("refresh_token", refreshToken)
                .build()
            postToken(body, refreshTokenFallback = refreshToken)
        }

    private fun postToken(body: FormBody, refreshTokenFallback: String? = null): CognitoTokens {
        val req = Request.Builder()
            .url("https://${config.cognitoDomain}/oauth2/token")
            .post(body)
            .header("Content-Type", "application/x-www-form-urlencoded")
            .build()
        http.newCall(req).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException("token exchange failed: ${response.code}")
            }
            val json = JSONObject(text)
            val expiresIn = json.optLong("expires_in", 3600L)
            val refresh = when {
                json.has("refresh_token") && !json.isNull("refresh_token") ->
                    json.getString("refresh_token").takeIf { it.isNotBlank() }
                else -> null
            } ?: refreshTokenFallback
            return CognitoTokens(
                accessToken = json.getString("access_token"),
                idToken = json.getString("id_token"),
                refreshToken = refresh,
                expiresAt = System.currentTimeMillis() +
                    (expiresIn - 60).coerceAtLeast(0) * 1000,
            )
        }
    }

    private fun readTokens(): CognitoTokens? {
        val id = prefs.getString(KEY_ID, null) ?: return null
        val access = prefs.getString(KEY_ACCESS, null) ?: return null
        val expiresAt = prefs.getLong(KEY_EXPIRES, 0L)
        if (id.isBlank() || access.isBlank() || expiresAt <= 0L) return null
        return CognitoTokens(
            accessToken = access,
            idToken = id,
            refreshToken = prefs.getString(KEY_REFRESH, null),
            expiresAt = expiresAt,
        )
    }

    private fun writeTokens(tokens: CognitoTokens) {
        prefs.edit()
            .putString(KEY_ACCESS, tokens.accessToken)
            .putString(KEY_ID, tokens.idToken)
            .putString(KEY_REFRESH, tokens.refreshToken)
            .putLong(KEY_EXPIRES, tokens.expiresAt)
            .apply()
    }

    private fun clearTokens() {
        prefs.edit()
            .remove(KEY_ACCESS)
            .remove(KEY_ID)
            .remove(KEY_REFRESH)
            .remove(KEY_EXPIRES)
            .remove(KEY_VERIFIER)
            .remove(KEY_STATE)
            .apply()
    }

    private data class CognitoTokens(
        val accessToken: String,
        val idToken: String,
        val refreshToken: String?,
        val expiresAt: Long,
    )

    companion object {
        private const val PREFS = "urt_lt_cognito"
        private const val KEY_ACCESS = "access_token"
        private const val KEY_ID = "id_token"
        private const val KEY_REFRESH = "refresh_token"
        private const val KEY_EXPIRES = "expires_at"
        private const val KEY_VERIFIER = "code_verifier"
        private const val KEY_STATE = "oauth_state"

        private fun randomBytes(n: Int): ByteArray {
            val out = ByteArray(n)
            SecureRandom().nextBytes(out)
            return out
        }

        private fun sha256(input: String): ByteArray =
            MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.US_ASCII))

        private fun b64Url(bytes: ByteArray): String =
            Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }
}
