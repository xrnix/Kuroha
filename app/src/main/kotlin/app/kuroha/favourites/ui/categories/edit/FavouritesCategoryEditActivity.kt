package app.kuroha.favourites.ui.categories.edit

import android.os.Bundle
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dagger.hilt.android.AndroidEntryPoint
import app.kuroha.R
import app.kuroha.core.model.FavouriteCategory
import app.kuroha.core.ui.BaseComposeActivity
import app.kuroha.core.util.ext.getDisplayMessage
import app.kuroha.core.util.ext.getSerializableCompat
import app.kuroha.core.util.ext.observe
import app.kuroha.core.util.ext.observeEvent
import app.kuroha.list.domain.ListSortOrder

@AndroidEntryPoint
class FavouritesCategoryEditActivity : BaseComposeActivity() {

	private val viewModel by viewModels<FavouritesCategoryEditViewModel>()

	private val name = mutableStateOf("")
	private val sortOrder = mutableStateOf(ListSortOrder.NEWEST)
	private val enabledSortChips = mutableStateOf<Set<String>>(emptySet())
	private val isTrackerEnabled = mutableStateOf(true)
	private val isShelfEnabled = mutableStateOf(true)
	private val error = mutableStateOf<String?>(null)
	private val isEditMode = mutableStateOf(false)

	private var isSeeded = false
	private var baseline = FormState()

	@OptIn(ExperimentalMaterial3Api::class)
	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		if (savedInstanceState == null) {
			val initialChips = viewModel.initialSortChips
			enabledSortChips.value = initialChips
			baseline = baseline.copy(enabledSortChips = initialChips)
		}
		viewModel.onSaved.observeEvent(this) { finishAfterTransition() }
		viewModel.category.observe(this, ::onCategoryChanged)
		viewModel.onError.observeEvent(this) { e ->
			error.value = e.getDisplayMessage(resources)
		}

		setComposeContent {
			val isLoading by viewModel.isLoading.collectAsState()
			val isTrackerSectionVisible by viewModel.isTrackerEnabled.collectAsState()
			val canSave = name.value.isNotBlank() && !isLoading && currentFormState() != baseline

			Scaffold(
				topBar = {
					TopAppBar(
						title = {
							Text(stringResource(if (isEditMode.value) R.string.edit_category else R.string.create_category))
						},
						navigationIcon = {
							IconButton(onClick = { finishAfterTransition() }) {
								Icon(
									painter = painterResource(R.drawable.ic_close),
									contentDescription = stringResource(R.string.close),
								)
							}
						},
						actions = {
							TextButton(
								enabled = canSave,
								onClick = {
									viewModel.save(
										title = name.value.trim(),
										sortOrder = sortOrder.value,
										isTrackerEnabled = isTrackerEnabled.value,
										isVisibleOnShelf = isShelfEnabled.value,
										enabledSortChips = enabledSortChips.value,
									)
								},
							) {
								Text(stringResource(R.string.save))
							}
						},
					)
				},
			) { padding ->
				Box(
					modifier = Modifier
						.fillMaxSize()
						.padding(padding),
				) {
					FavouritesCategoryEditScreen(
						name = name.value,
						onNameChange = { name.value = it },
						enabledSortChips = enabledSortChips.value,
						onToggleSortChip = { chipName ->
							val next = enabledSortChips.value.toMutableSet()
							if (!next.add(chipName)) {
								next.remove(chipName)
							}
							enabledSortChips.value = next
						},
						isTrackerSectionVisible = isTrackerSectionVisible,
						isTrackerEnabled = isTrackerEnabled.value,
						onTrackerChange = { isTrackerEnabled.value = it },
						isShelfEnabled = isShelfEnabled.value,
						onShelfChange = { isShelfEnabled.value = it },
						error = error.value,
						enabled = !isLoading,
						bottomInset = 0.dp,
					)
				}
			}
		}
	}

	override fun onSaveInstanceState(outState: Bundle) {
		super.onSaveInstanceState(outState)
		outState.putString(KEY_NAME, name.value)
		outState.putSerializable(KEY_SORT_ORDER, sortOrder.value)
		outState.putBoolean(KEY_TRACKER, isTrackerEnabled.value)
		outState.putBoolean(KEY_SHELF, isShelfEnabled.value)
	}

	override fun onRestoreInstanceState(savedInstanceState: Bundle) {
		super.onRestoreInstanceState(savedInstanceState)
		name.value = savedInstanceState.getString(KEY_NAME).orEmpty()
		savedInstanceState.getSerializableCompat<ListSortOrder>(KEY_SORT_ORDER)?.let {
			sortOrder.value = it
		}
		isTrackerEnabled.value = savedInstanceState.getBoolean(KEY_TRACKER, true)
		isShelfEnabled.value = savedInstanceState.getBoolean(KEY_SHELF, true)
		isSeeded = true
	}

	private fun onCategoryChanged(category: FavouriteCategory?) {
		isEditMode.value = category != null
		if (category == null) {
			return
		}
		baseline = FormState(
			name = category.title,
			sortOrder = category.order,
			isTrackerEnabled = category.isTrackingEnabled,
			isShelfEnabled = category.isVisibleInLibrary,
			enabledSortChips = viewModel.initialSortChips,
		)
		if (!isSeeded) {
			isSeeded = true
			name.value = baseline.name
			sortOrder.value = baseline.sortOrder
			isTrackerEnabled.value = baseline.isTrackerEnabled
			isShelfEnabled.value = baseline.isShelfEnabled
			enabledSortChips.value = baseline.enabledSortChips
		}
	}

	private fun currentFormState() = FormState(
		name = name.value.trim(),
		sortOrder = sortOrder.value,
		isTrackerEnabled = isTrackerEnabled.value,
		isShelfEnabled = isShelfEnabled.value,
		enabledSortChips = enabledSortChips.value,
	)

	private data class FormState(
		val name: String = "",
		val sortOrder: ListSortOrder = ListSortOrder.NEWEST,
		val isTrackerEnabled: Boolean = true,
		val isShelfEnabled: Boolean = true,
		val enabledSortChips: Set<String> = emptySet(),
	)

	companion object {
		const val NO_ID = -1L
		private const val KEY_SORT_ORDER = "sort"
		private const val KEY_NAME = "name"
		private const val KEY_TRACKER = "tracker"
		private const val KEY_SHELF = "shelf"
	}
}
