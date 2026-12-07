package app.kuroha.browser

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.isVisible
import androidx.viewbinding.ViewBinding
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.progressindicator.LinearProgressIndicator
import dagger.hilt.android.AndroidEntryPoint
import app.kuroha.R
import app.kuroha.core.model.MangaSource
import app.kuroha.core.nav.AppRouter
import app.kuroha.core.network.CommonHeaders
import app.kuroha.core.network.proxy.ProxyProvider
import app.kuroha.core.parser.MangaRepository
import app.kuroha.core.parser.ParserMangaRepository
import app.kuroha.core.ui.BaseComposeActivity
import app.kuroha.core.util.ext.configureForParser
import org.koitharu.kotatsu.parsers.util.nullIfEmpty
import javax.inject.Inject

class BrowserHostBinding(
	val rootView: LinearLayout,
	val appbar: AppBarLayout,
	val toolbar: MaterialToolbar,
	val progressBar: LinearProgressIndicator,
	val webView: WebView,
) : ViewBinding {
	override fun getRoot(): View = rootView
}

@AndroidEntryPoint
abstract class BaseBrowserActivity : BaseComposeActivity(), BrowserCallback {

	@Inject
	lateinit var proxyProvider: ProxyProvider

	@Inject
	lateinit var mangaRepositoryFactory: MangaRepository.Factory

	private var _binding: BrowserHostBinding? = null
	protected val viewBinding: BrowserHostBinding
		get() = checkNotNull(_binding)

	private lateinit var onBackPressedCallback: WebViewBackPressedCallback

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		val binding = try {
			val root = LinearLayout(this).apply {
				orientation = LinearLayout.VERTICAL
				layoutParams = ViewGroup.LayoutParams(
					ViewGroup.LayoutParams.MATCH_PARENT,
					ViewGroup.LayoutParams.MATCH_PARENT,
				)
			}
			val toolbar = MaterialToolbar(this).apply {
				id = R.id.toolbar
				layoutParams = AppBarLayout.LayoutParams(
					ViewGroup.LayoutParams.MATCH_PARENT,
					ViewGroup.LayoutParams.WRAP_CONTENT,
				)
			}
			val appbar = AppBarLayout(this).apply {
				id = R.id.appbar
				layoutParams = LinearLayout.LayoutParams(
					ViewGroup.LayoutParams.MATCH_PARENT,
					ViewGroup.LayoutParams.WRAP_CONTENT,
				)
				addView(toolbar)
			}
			val progressBar = LinearProgressIndicator(this).apply {
				isIndeterminate = true
				isVisible = false
				layoutParams = LinearLayout.LayoutParams(
					ViewGroup.LayoutParams.MATCH_PARENT,
					ViewGroup.LayoutParams.WRAP_CONTENT,
				)
			}
			val webView = WebView(this).apply {
				layoutParams = LinearLayout.LayoutParams(
					ViewGroup.LayoutParams.MATCH_PARENT,
					0,
					1f,
				)
			}
			root.addView(appbar)
			root.addView(progressBar)
			root.addView(webView)
			BrowserHostBinding(root, appbar, toolbar, progressBar, webView)
		} catch (e: Exception) {
			finish()
			return
		}
		_binding = binding
		setSupportActionBar(binding.toolbar)

		setComposeContent {
			AndroidView(
				factory = { binding.rootView },
				modifier = Modifier
					.fillMaxSize()
					.statusBarsPadding()
					.navigationBarsPadding()
					.imePadding(),
			)
		}

		binding.webView.webChromeClient = ProgressChromeClient(binding.progressBar)
		onBackPressedCallback = WebViewBackPressedCallback(binding.webView)
		onBackPressedDispatcher.addCallback(onBackPressedCallback)

		val mangaSource = MangaSource(intent?.getStringExtra(AppRouter.KEY_SOURCE))
		val repository = mangaRepositoryFactory.create(mangaSource) as? ParserMangaRepository
		val userAgent = intent?.getStringExtra(AppRouter.KEY_USER_AGENT)?.nullIfEmpty()
			?: repository?.getRequestHeaders()?.get(CommonHeaders.USER_AGENT)
		binding.webView.configureForParser(userAgent)

		onCreate2(savedInstanceState, mangaSource, repository)
	}

	protected fun setDisplayHomeAsUp(isEnabled: Boolean, showUpAsClose: Boolean) {
		supportActionBar?.run {
			setDisplayHomeAsUpEnabled(isEnabled)
			if (showUpAsClose) {
				setHomeAsUpIndicator(R.drawable.ic_close)
			}
		}
	}

	protected abstract fun onCreate2(
		savedInstanceState: Bundle?,
		source: MangaSource,
		repository: ParserMangaRepository?,
	)

	override fun onPause() {
		_binding?.webView?.onPause()
		super.onPause()
	}

	override fun onResume() {
		super.onResume()
		_binding?.webView?.onResume()
	}

	override fun onDestroy() {
		super.onDestroy()
		_binding?.webView?.apply {
			stopLoading()
			destroy()
		}
		_binding = null
	}

	override fun onLoadingStateChanged(isLoading: Boolean) {
		_binding?.progressBar?.isVisible = isLoading
	}

	override fun onTitleChanged(title: CharSequence, subtitle: CharSequence?) {
		this.title = title
		supportActionBar?.subtitle = subtitle
	}

	override fun onHistoryChanged() {
		onBackPressedCallback.onHistoryChanged()
	}
}
