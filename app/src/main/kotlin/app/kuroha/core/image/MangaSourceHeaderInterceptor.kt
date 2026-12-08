package app.kuroha.core.image

import coil3.intercept.Interceptor
import coil3.network.httpHeaders
import coil3.request.ImageResult
import app.kuroha.core.model.unwrap
import app.kuroha.core.network.CommonHeaders
import app.kuroha.core.network.webview.WebViewExecutor
import app.kuroha.core.util.ext.mangaSourceKey
import javax.inject.Provider

class MangaSourceHeaderInterceptor(
	@Suppress("UNUSED_PARAMETER")
	private val webViewExecutor: Provider<WebViewExecutor>? = null,
) : Interceptor {

	override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
		val mangaSource = chain.request.extras[mangaSourceKey]?.unwrap() ?: return chain.proceed()
		val request = chain.request
		val newHeaders = request.httpHeaders.newBuilder()
			.set(CommonHeaders.MANGA_SOURCE, mangaSource.name)
			.build()
		val newRequest = request.newBuilder()
			.httpHeaders(newHeaders)
			.build()
		return chain.withRequest(newRequest).proceed()
	}
}
