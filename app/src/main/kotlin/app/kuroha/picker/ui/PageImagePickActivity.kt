package app.kuroha.picker.ui

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.core.content.FileProvider
import androidx.fragment.app.commit
import dagger.hilt.android.AndroidEntryPoint
import app.kuroha.BuildConfig
import app.kuroha.R
import app.kuroha.core.nav.AppRouter
import app.kuroha.core.ui.BaseComposeActivity
import app.kuroha.core.ui.compose.FragmentContainerHost
import app.kuroha.core.ui.compose.SupportActionBarHost
import app.kuroha.core.util.ext.getDisplayMessage
import app.kuroha.core.util.ext.observeEvent
import app.kuroha.picker.ui.manga.MangaPickerFragment
import app.kuroha.picker.ui.page.PagePickerFragment
import app.kuroha.reader.ui.PageSaveHelper
import app.kuroha.reader.ui.pager.ReaderPage
import org.koitharu.kotatsu.parsers.model.Manga
import java.io.File
import javax.inject.Inject

@AndroidEntryPoint
class PageImagePickActivity : BaseComposeActivity() {

	@Inject
	lateinit var pageSaveHelperFactory: PageSaveHelper.Factory

	private lateinit var pageSaveHelper: PageSaveHelper
	private val viewModel by viewModels<PageImagePickViewModel>()

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		pageSaveHelper = pageSaveHelperFactory.create(this)
		viewModel.onError.observeEvent(this) { e ->
			Toast.makeText(this, e.getDisplayMessage(resources), Toast.LENGTH_LONG).show()
		}
		viewModel.onFileReady.observeEvent(this, ::finishWithResult)

		getOrCreateFragmentContainer(R.id.container)
		setComposeContent {
			val isLoading by viewModel.isLoading.collectAsState()
			Scaffold(
				topBar = {
					SupportActionBarHost(
						activity = this,
						showHomeAsUp = true,
						showUpAsClose = false,
					)
				},
			) { padding ->
				Box(
					modifier = Modifier
						.fillMaxSize()
						.padding(padding),
				) {
					FragmentContainerHost(
						containerId = R.id.container,
						modifier = Modifier.fillMaxSize(),
					) {
						val fm = supportFragmentManager
						if (fm.findFragmentById(R.id.container) == null) {
							fm.commit {
								setReorderingAllowed(true)
								if (intent?.hasExtra(AppRouter.KEY_MANGA) == true) {
									replace(R.id.container, PagePickerFragment::class.java, intent.extras)
								} else {
									replace(R.id.container, MangaPickerFragment::class.java, null)
								}
							}
						}
					}
					if (isLoading) {
						CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
					}
				}
			}
		}
	}

	fun onMangaPicked(manga: Manga) {
		val args = Bundle(1)
		args.putLong(AppRouter.KEY_ID, manga.id)
		supportFragmentManager.commit {
			setReorderingAllowed(true)
			replace(R.id.container, PagePickerFragment::class.java, args)
			addToBackStack(null)
		}
	}

	fun onPagePicked(manga: Manga, page: ReaderPage) {
		val task = PageSaveHelper.Task(
			manga = manga,
			chapterId = page.chapterId,
			pageNumber = page.index + 1,
			page = page.toMangaPage(),
		)
		viewModel.savePageToTempFile(pageSaveHelper, task)
	}

	private fun finishWithResult(file: File) {
		val uri = FileProvider.getUriForFile(applicationContext, "${BuildConfig.APPLICATION_ID}.files", file)
		val result = Intent()
		result.setData(uri)
		result.setFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
		setResult(RESULT_OK, result)
		finish()
	}
}
