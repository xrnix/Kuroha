package app.kuroha.download.ui.list

import androidx.lifecycle.LifecycleOwner
import app.kuroha.core.ui.BaseListAdapter
import app.kuroha.list.ui.adapter.ListItemType
import app.kuroha.list.ui.adapter.emptyStateListAD
import app.kuroha.list.ui.adapter.listHeaderAD
import app.kuroha.list.ui.adapter.loadingStateAD
import app.kuroha.list.ui.model.ListModel

class DownloadsAdapter(
	lifecycleOwner: LifecycleOwner,
	listener: DownloadItemListener,
) : BaseListAdapter<ListModel>() {

	init {
		addDelegate(ListItemType.DOWNLOAD, downloadItemAD(lifecycleOwner, listener))
		addDelegate(ListItemType.STATE_LOADING, loadingStateAD())
		addDelegate(ListItemType.STATE_EMPTY, emptyStateListAD(null))
		addDelegate(ListItemType.HEADER, listHeaderAD(null))
	}
}
