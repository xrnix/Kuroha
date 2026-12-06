package app.kuroha.explore.ui.adapter

import android.view.View
import app.kuroha.list.ui.adapter.ListHeaderClickListener
import app.kuroha.list.ui.adapter.ListStateHolderListener

interface ExploreListEventListener : ListStateHolderListener, View.OnClickListener, ListHeaderClickListener
