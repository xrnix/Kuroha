package app.kuroha.reader.ui.pager.doublepage

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.lifecycle.LifecycleOwner
import app.kuroha.core.exceptions.resolve.ExceptionResolver
import app.kuroha.core.os.NetworkState
import app.kuroha.databinding.ItemPageBinding
import app.kuroha.reader.domain.PageLoader
import app.kuroha.reader.ui.config.ReaderSettings
import app.kuroha.reader.ui.pager.BaseReaderAdapter

class DoublePagesAdapter(
	private val lifecycleOwner: LifecycleOwner,
	loader: PageLoader,
	readerSettingsProducer: ReaderSettings.Producer,
	networkState: NetworkState,
	exceptionResolver: ExceptionResolver,
) : BaseReaderAdapter<DoublePageHolder>(loader, readerSettingsProducer, networkState, exceptionResolver) {

	override fun onBindViewHolder(holder: DoublePageHolder, position: Int) {
		val item = getItem(position)
		if (item.index < 0) {
			holder.bindSpacer()
		} else {
			super.onBindViewHolder(holder, position)
		}
	}

	override fun onCreateViewHolder(
		parent: ViewGroup,
		loader: PageLoader,
		readerSettingsProducer: ReaderSettings.Producer,
		networkState: NetworkState,
		exceptionResolver: ExceptionResolver,
	) = DoublePageHolder(
		owner = lifecycleOwner,
		binding = ItemPageBinding.inflate(LayoutInflater.from(parent.context), parent, false),
		loader = loader,
		readerSettingsProducer = readerSettingsProducer,
		networkState = networkState,
		exceptionResolver = exceptionResolver,
	)
}
