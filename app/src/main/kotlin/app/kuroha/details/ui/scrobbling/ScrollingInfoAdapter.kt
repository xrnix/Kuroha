package app.kuroha.details.ui.scrobbling

import app.kuroha.core.nav.AppRouter
import app.kuroha.core.ui.BaseListAdapter
import app.kuroha.list.ui.model.ListModel

class ScrollingInfoAdapter(
	router: AppRouter,
) : BaseListAdapter<ListModel>() {

	init {
		delegatesManager.addDelegate(scrobblingInfoAD(router))
	}
}
