package nhom3.chatbln.android.data.remote

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import nhom3.chatbln.android.data.local.SessionPreferences
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Response

class AuthInterceptor(
    private val sessionPreferences: SessionPreferences
) : Interceptor {

    private val _unauthorizedEvents = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val unauthorizedEvents: SharedFlow<String> = _unauthorizedEvents.asSharedFlow()

    override fun intercept(chain: Interceptor.Chain): Response {
        val originalRequest = chain.request()
        val server = sessionPreferences.currentBaseUrl
        val origin = server.toHttpUrlOrNull()
        val url = originalRequest.url
        if (origin == null || url.scheme != origin.scheme || url.host != origin.host || url.port != origin.port) {
            return chain.proceed(originalRequest)
        }
        val encodedPath = url.encodedPath

        val isPublicEndpoint = encodedPath.endsWith("/api/auth/login") ||
            encodedPath.endsWith("/api/auth/register") ||
            encodedPath.contains("/api/auth/forgot-password/") ||
            encodedPath.endsWith("/api/health")

        val token = sessionPreferences.currentToken
        val requestToProceed = if (!isPublicEndpoint && !token.isNullOrBlank()) {
            originalRequest.newBuilder()
                .header("Authorization", "Bearer $token")
                .build()
        } else {
            originalRequest
        }

        val response = chain.proceed(requestToProceed)
        if (server != sessionPreferences.currentBaseUrl || (!isPublicEndpoint && token != sessionPreferences.currentToken)) {
            response.close()
            throw java.io.IOException("Phiên đăng nhập đã thay đổi.")
        }
        if (response.code == 401 && token != null && !isPublicEndpoint && !encodedPath.endsWith("/api/auth/logout")) {
            _unauthorizedEvents.tryEmit(token)
        }
        return response
    }
}
