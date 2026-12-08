package app.kuroha.favourites.ui.duplicates

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.viewModels
import coil3.ImageLoader
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.shape.MaterialShapeDrawable
import dagger.hilt.android.AndroidEntryPoint
import app.kuroha.R
import app.kuroha.core.model.getTitle
import app.kuroha.core.nav.AppRouter
import app.kuroha.core.nav.router
import app.kuroha.core.ui.sheet.BaseAdaptiveSheet
import app.kuroha.core.ui.sheet.ComposeSheetBinding
import app.kuroha.core.util.ext.getDisplayMessage
import app.kuroha.core.util.ext.observe
import app.kuroha.core.util.ext.observeEvent
import org.koitharu.kotatsu.parsers.model.Manga
import app.kuroha.settings.compose.KurohaTheme
import javax.inject.Inject
import com.google.android.material.R as materialR

@AndroidEntryPoint
class DuplicatesSheet : BaseAdaptiveSheet<ComposeSheetBinding>() {

	@Inject
	lateinit var coil: ImageLoader

	private val viewModel by viewModels<DuplicatesViewModel>()

	override fun onCreateViewBinding(inflater: LayoutInflater, container: ViewGroup?): ComposeSheetBinding {
		return ComposeSheetBinding.inflate(inflater, container, false)
	}

	override fun onViewBindingCreated(binding: ComposeSheetBinding, savedInstanceState: Bundle?) {
		super.onViewBindingCreated(binding, savedInstanceState)
		binding.composeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
		binding.composeView.setContent {
			KurohaTheme {
				val state by viewModel.state.collectAsState()
				if (state is DuplicatesState.Ask) {
					DuplicatesContent(
						state = state as DuplicatesState.Ask,
						imageLoader = coil,
						onSkip = viewModel::skip,
						onAddAnyway = viewModel::addAnyway,
						onPreview = { router.openDetails(it.manga) },
						onReplace = { viewModel.replaceWith(it.manga) },
						onDisableCheck = viewModel::disableDuplicateCheck,
						onMigrateProgressChanged = viewModel::setProgressMigrated,
					)
				}
			}
		}

		setContentVisible(false)
		viewModel.state.observe(viewLifecycleOwner, ::onStateChanged)
		viewModel.onFinished.observeEvent(viewLifecycleOwner, ::onFinished)
		viewModel.onMigrated.observeEvent(viewLifecycleOwner, ::onMigrated)
		viewModel.onError.observeEvent(viewLifecycleOwner) { e ->
			Toast.makeText(binding.root.context, e.getDisplayMessage(resources), Toast.LENGTH_LONG).show()
		}
	}

	override fun onStart() {
		super.onStart()
		setContentVisible(viewModel.state.value !is DuplicatesState.Checking)
		expandExpressively()
	}

	override fun onApplyWindowInsets(v: View, insets: WindowInsetsCompat): WindowInsetsCompat = insets

	private fun onStateChanged(state: DuplicatesState) {
		when (state) {
			is DuplicatesState.Checking -> setContentVisible(false)
			is DuplicatesState.Ask -> {
				isCancelable = !state.isMigrating
				setContentVisible(true)
			}
		}
	}

	private fun onFinished(manga: List<Manga>) {
		val router = activity?.router
		val accentColor = arguments?.let {
			if (it.containsKey(AppRouter.KEY_ACCENT_COLOR)) it.getInt(AppRouter.KEY_ACCENT_COLOR) else null
		}
		dismiss()
		if (manga.isNotEmpty()) {
			router?.showFavoriteCategoriesDialog(manga, accentColor)
		}
	}

	private fun onMigrated(result: MigrationResult) {
		val context = context ?: return
		Toast.makeText(
			context,
			getString(
				R.string.duplicates_replaced,
				result.title,
				result.fromSource.getTitle(context),
				result.toSource.getTitle(context),
			),
			Toast.LENGTH_LONG,
		).show()
	}

	private fun setContentVisible(isVisible: Boolean) {
		val alpha = if (isVisible) 1f else 0f
		viewBinding?.root?.alpha = alpha
		dialog?.findViewById<View>(materialR.id.design_bottom_sheet)?.alpha = alpha
		dialog?.findViewById<View>(materialR.id.m3_side_sheet)?.alpha = alpha
		dialog?.window?.setDimAmount(if (isVisible) DEFAULT_DIM else 0f)
	}

	private companion object {
		const val DEFAULT_DIM = 0.32f
	}
}

internal fun BaseAdaptiveSheet<*>.expandExpressively() {
	(dialog as? BottomSheetDialog)?.let { sheetDialog ->
		sheetDialog.behavior.skipCollapsed = true
		sheetDialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
		val sheetView = sheetDialog.findViewById<View>(materialR.id.design_bottom_sheet)
		(sheetView?.background as? MaterialShapeDrawable)?.let { background ->
			val corner = resources.getDimension(R.dimen.sheet_corner_expressive)
			background.shapeAppearanceModel = background.shapeAppearanceModel.toBuilder()
				.setTopLeftCornerSize(corner)
				.setTopRightCornerSize(corner)
				.build()
		}
	}
}
