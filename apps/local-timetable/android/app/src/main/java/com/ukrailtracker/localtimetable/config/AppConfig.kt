package com.ukrailtracker.localtimetable.config

import com.ukrailtracker.localtimetable.BuildConfig

/**
 * Runtime config from BuildConfig / local.properties.
 * Empty Cognito domain or clientId ⇒ auth off (FE parity).
 */
data class AppConfig(
    val apiBaseUrl: String,
    val cognitoDomain: String,
    val cognitoClientId: String,
    val cognitoRedirectUri: String,
    val cognitoLogoutUri: String,
) {
    val authEnabled: Boolean
        get() = cognitoDomain.isNotBlank() && cognitoClientId.isNotBlank()

    companion object {
        fun fromBuildConfig(): AppConfig = AppConfig(
            apiBaseUrl = BuildConfig.API_BASE_URL,
            cognitoDomain = BuildConfig.COGNITO_DOMAIN,
            cognitoClientId = BuildConfig.COGNITO_CLIENT_ID,
            cognitoRedirectUri = BuildConfig.COGNITO_REDIRECT_URI,
            cognitoLogoutUri = BuildConfig.COGNITO_LOGOUT_URI,
        )
    }
}
