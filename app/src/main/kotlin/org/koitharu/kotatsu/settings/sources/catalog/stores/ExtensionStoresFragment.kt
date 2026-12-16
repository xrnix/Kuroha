package org.koitharu.kotatsu.settings.sources.catalog.stores

import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.view.MenuProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.nav.router
import org.koitharu.kotatsu.core.ui.dialog.DialogCornerAction
import org.koitharu.kotatsu.core.ui.dialog.ExpressiveDialogCard
import org.koitharu.kotatsu.core.ui.dialog.showComposeDialog
import org.koitharu.kotatsu.core.ui.dialog.showConfirmDialog
import org.koitharu.kotatsu.core.util.ext.copyToClipboard
import org.koitharu.kotatsu.core.util.ext.roundTopCorners
import org.koitharu.kotatsu.databinding.FragmentExtensionStoresBinding
import org.koitharu.kotatsu.settings.SettingsActivity
import org.koitharu.kotatsu.settings.sources.catalog.ExtensionStoreState
import org.koitharu.kotatsu.settings.sources.catalog.isNovelStore

@AndroidEntryPoint
class ExtensionStoresFragment : Fragment(), ExtensionStoresAdapter.Listener {

	private val viewModel by viewModels<ExtensionStoresViewModel>()
	private var viewBinding: FragmentExtensionStoresBinding? = null
	private lateinit var adapter: ExtensionStoresAdapter
	private lateinit var reorderHelper: ItemTouchHelper

	override fun onCreateView(
		inflater: LayoutInflater,
		container: ViewGroup?,
		savedInstanceState: Bundle?,
	): View {
		val binding = FragmentExtensionStoresBinding.inflate(inflater, container, false)
		viewBinding = binding
		return binding.root
	}

	override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
		super.onViewCreated(view, savedInstanceState)
		val binding = requireNotNull(viewBinding)
		adapter = ExtensionStoresAdapter(this)
		binding.recyclerView.roundTopCorners(
			radius = resources.getDimension(R.dimen.tile_corner),
			extraInset = resources.getDimensionPixelOffset(R.dimen.tile_margin_horizontal),
		)
		binding.recyclerView.adapter = adapter
		reorderHelper = ItemTouchHelper(ReorderCallback()).also {
			it.attachToRecyclerView(binding.recyclerView)
		}
		binding.fabAdd.setOnClickListener { showStoreDialog(null) }

		ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
			val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
			val baseVert = resources.getDimensionPixelOffset(R.dimen.margin_small)
			binding.recyclerView.updatePadding(bottom = bars.bottom + baseVert + resources.getDimensionPixelOffset(R.dimen.margin_normal) * 4)
			binding.fabAdd.updateLayoutParams<CoordinatorLayout.LayoutParams> {
				bottomMargin = bars.bottom + resources.getDimensionPixelOffset(R.dimen.margin_normal)
			}
			insets
		}

		requireActivity().addMenuProvider(
			object : MenuProvider {
				override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) {
					menuInflater.inflate(R.menu.opt_extension_stores, menu)
				}

				override fun onMenuItemSelected(menuItem: MenuItem): Boolean {
					if (menuItem.itemId == R.id.action_refresh) {
						viewLifecycleOwner.lifecycleScope.launch { viewModel.retry() }
						return true
					}
					return false
				}
			},
			viewLifecycleOwner,
			Lifecycle.State.RESUMED,
		)

		val onlyNovels = arguments?.getBoolean(ARG_ONLY_NOVELS, false) == true
		viewLifecycleOwner.lifecycleScope.launch {
			viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
				viewModel.stores.collect { list ->
					adapter.submitList(list.filter { it.isNovelStore() == onlyNovels })
				}
			}
		}
	}

	override fun onResume() {
		super.onResume()
		val onlyNovels = arguments?.getBoolean(ARG_ONLY_NOVELS, false) == true
		val title = if (onlyNovels) "Novel repositories" else getString(R.string.extension_stores)
		(activity as? SettingsActivity)?.setSectionTitle(title) ?: activity?.setTitle(title)
	}

	override fun onDestroyView() {
		viewBinding = null
		super.onDestroyView()
	}

	override fun onEdit(item: ExtensionStoreState) = showStoreDialog(item)

	override fun onCopy(item: ExtensionStoreState) {
		requireContext().copyToClipboard(getString(R.string.store_index_url), item.store.indexUrl)
	}

	override fun onRetry() {
		viewLifecycleOwner.lifecycleScope.launch { viewModel.retry() }
	}

	override fun onOpenLink(url: String) {
		if (!router.openExternalBrowser(url)) {
			Toast.makeText(requireContext(), R.string.operation_not_supported, Toast.LENGTH_SHORT).show()
		}
	}

	override fun onRemove(item: ExtensionStoreState) = confirmRemove(item)

	override fun onDrag(holder: RecyclerView.ViewHolder): Boolean {
		reorderHelper.startDrag(holder)
		return true
	}

	private fun showStoreDialog(existing: ExtensionStoreState?, initialUrl: String? = null) {
		val ctx = requireContext()
		showComposeDialog(ctx) { dismiss ->
			var url by remember { mutableStateOf(initialUrl ?: existing?.store?.indexUrl.orEmpty()) }
			var error by remember { mutableStateOf<String?>(null) }
			var isBusy by remember { mutableStateOf(false) }
			val submit: () -> Unit = {
				val value = url.trim()
				if (!value.startsWith("https://")) {
					error = getString(R.string.invalid_url)
				} else if (existing == null && viewModel.containsStoreUrl(value)) {
					error = getString(R.string.store_already_added)
				} else if (!isBusy) {
					isBusy = true
					viewLifecycleOwner.lifecycleScope.launch {
						val result = if (existing == null) {
							viewModel.addStore(value)
						} else {
							viewModel.editStore(existing.store.id, value)
						}
						result.fold(
							onSuccess = { dismiss() },
							onFailure = {
								error = it.message ?: getString(R.string.extensions_repo_load_error)
								isBusy = false
							},
						)
					}
				}
			}
			ExpressiveDialogCard(
				icon = painterResource(R.drawable.ic_storefront),
				title = stringResource(if (existing == null) R.string.add_store else R.string.edit_store),
				message = stringResource(R.string.add_repo_message),
				cornerAction = DialogCornerAction(
					icon = painterResource(R.drawable.ic_check),
					label = stringResource(android.R.string.ok),
					enabled = !isBusy,
					onClick = submit,
				),
			) {
				OutlinedTextField(
					value = url,
					onValueChange = {
						url = it
						error = null
					},
					placeholder = {
						Text(
							text = stringResource(R.string.add_repo_hint),
							maxLines = 1,
							overflow = TextOverflow.Ellipsis,
							modifier = Modifier.padding(start = 2.dp),
						)
					},
					isError = error != null,
					supportingText = error?.let { { Text(it) } },
					singleLine = true,
					keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
					keyboardActions = KeyboardActions(onDone = { submit() }),
					shape = RoundedCornerShape(16.dp),
					modifier = Modifier.fillMaxWidth(),
				)
			}
		}
	}

	private fun confirmRemove(item: ExtensionStoreState) {
		showConfirmDialog(
			context = requireContext(),
			icon = R.drawable.ic_delete,
			title = getString(R.string.remove_store),
			message = getString(R.string.remove_store_warning),
			confirmLabel = getString(R.string.remove),
			destructive = true,
		) {
			viewModel.removeStore(item.store.id)
		}
	}

	private inner class ReorderCallback : ItemTouchHelper.SimpleCallback(
		ItemTouchHelper.UP or ItemTouchHelper.DOWN,
		0,
	) {
		override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) = Unit

		override fun onMove(
			recyclerView: RecyclerView,
			viewHolder: RecyclerView.ViewHolder,
			target: RecyclerView.ViewHolder,
		): Boolean {
			val from = viewHolder.bindingAdapterPosition
			val to = target.bindingAdapterPosition
			return adapter.move(from, to)
		}

		override fun isLongPressDragEnabled(): Boolean = false

		override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
			super.clearView(recyclerView, viewHolder)
			val target = viewHolder.bindingAdapterPosition
			val item = adapter.itemAt(target) ?: return
			val original = viewModel.stores.value.indexOfFirst { it.store.id == item.store.id }
			if (original >= 0 && original != target) viewModel.moveStore(original, target)
		}
	}

	companion object {
		const val ARG_ONLY_NOVELS = "only_novels"
	}
}
