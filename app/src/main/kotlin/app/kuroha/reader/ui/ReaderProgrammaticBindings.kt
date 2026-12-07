package app.kuroha.reader.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Build
import android.text.TextUtils
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.view.setPadding
import androidx.core.widget.TextViewCompat
import androidx.fragment.app.FragmentContainerView
import androidx.recyclerview.widget.RecyclerView
import androidx.viewbinding.ViewBinding
import androidx.viewpager2.widget.ViewPager2
import app.kuroha.R
import app.kuroha.core.ui.widgets.ZoomControl
import app.kuroha.core.util.ext.getThemeColor
import app.kuroha.image.ui.CoverImageView
import app.kuroha.reader.ui.pager.doublepage.DoublePageLayoutManager
import app.kuroha.reader.ui.pager.doublepage.DoublePageScalingFrame
import app.kuroha.reader.ui.pager.webtoon.WebtoonFrameLayout
import app.kuroha.reader.ui.pager.webtoon.WebtoonImageView
import app.kuroha.reader.ui.pager.webtoon.WebtoonLayoutManager
import app.kuroha.reader.ui.pager.webtoon.WebtoonRecyclerView
import app.kuroha.reader.ui.pager.webtoon.WebtoonScalingFrame
import com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.floatingtoolbar.FloatingToolbarLayout
import com.google.android.material.loadingindicator.LoadingIndicator
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.progressindicator.CircularProgressIndicator
import com.google.android.material.slider.LabelFormatter
import com.google.android.material.slider.Slider
import com.google.android.material.R as materialR

private fun Context.dp(value: Int): Int =
	TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

private fun Context.attrResId(attr: Int): Int {
	val tv = TypedValue()
	theme.resolveAttribute(attr, tv, true)
	return tv.resourceId
}

class PageInfoBinding private constructor(
	private val rootView: View,
	val layoutProgress: LinearLayout,
	val progressBar: CircularProgressIndicator,
	val textViewStatus: TextView,
	val layoutError: LinearLayout,
	val textViewError: TextView,
	val buttonRetry: Button,
	val buttonErrorDetails: Button,
) : ViewBinding {

	override fun getRoot(): View = rootView

	companion object {
		private val TAG_KEY = R.id.tag_page_info_binding

		fun attachTo(parent: FrameLayout): PageInfoBinding {
			val context = parent.context
			val screenPadding = context.resources.getDimensionPixelOffset(R.dimen.screen_padding)

			val progressBar = CircularProgressIndicator(context).apply {
				isIndeterminate = true
				isVisible = false
				layoutParams = LinearLayout.LayoutParams(
					ViewGroup.LayoutParams.WRAP_CONTENT,
					ViewGroup.LayoutParams.WRAP_CONTENT,
				).apply {
					bottomMargin = context.dp(8)
				}
			}

			val textViewStatus = TextView(context).apply {
				gravity = Gravity.CENTER
				setPadding(context.dp(4))
				background = ContextCompat.getDrawable(context, R.drawable.bg_rounded_transparency)
				TextViewCompat.setTextAppearance(this, context.attrResId(materialR.attr.textAppearanceBodyLarge))
				layoutParams = LinearLayout.LayoutParams(
					ViewGroup.LayoutParams.WRAP_CONTENT,
					ViewGroup.LayoutParams.WRAP_CONTENT,
				).apply {
					gravity = Gravity.CENTER
				}
			}

			val layoutProgress = LinearLayout(context).apply {
				orientation = LinearLayout.VERTICAL
				gravity = Gravity.CENTER_HORIZONTAL
				isVisible = false
				layoutParams = FrameLayout.LayoutParams(
					ViewGroup.LayoutParams.WRAP_CONTENT,
					ViewGroup.LayoutParams.WRAP_CONTENT,
					Gravity.CENTER,
				)
				addView(progressBar)
				addView(textViewStatus)
			}

			val textViewError = TextView(context).apply {
				gravity = Gravity.CENTER_HORIZONTAL
				textAlignment = View.TEXT_ALIGNMENT_CENTER
				compoundDrawablePadding = context.dp(12)
				TextViewCompat.setTextAppearance(this, context.attrResId(materialR.attr.textAppearanceBodyMedium))
				setCompoundDrawablesRelativeWithIntrinsicBounds(0, R.drawable.ic_error_large, 0, 0)
				layoutParams = LinearLayout.LayoutParams(
					ViewGroup.LayoutParams.WRAP_CONTENT,
					ViewGroup.LayoutParams.WRAP_CONTENT,
				)
			}

			val buttonRetry = MaterialButton(context, null, materialR.attr.materialButtonTonalStyle).apply {
				setText(R.string.try_again)
				layoutParams = LinearLayout.LayoutParams(
					ViewGroup.LayoutParams.WRAP_CONTENT,
					ViewGroup.LayoutParams.WRAP_CONTENT,
				).apply {
					topMargin = context.dp(16)
				}
			}

			val buttonErrorDetails = MaterialButton(context, null, android.R.attr.borderlessButtonStyle).apply {
				setText(R.string.details)
				layoutParams = LinearLayout.LayoutParams(
					ViewGroup.LayoutParams.WRAP_CONTENT,
					ViewGroup.LayoutParams.WRAP_CONTENT,
				)
			}

			val layoutError = LinearLayout(context).apply {
				orientation = LinearLayout.VERTICAL
				gravity = Gravity.CENTER_HORIZONTAL
				background = ContextCompat.getDrawable(context, R.drawable.bg_card)
				setPadding(screenPadding)
				isVisible = false
				layoutParams = FrameLayout.LayoutParams(
					ViewGroup.LayoutParams.WRAP_CONTENT,
					ViewGroup.LayoutParams.WRAP_CONTENT,
					Gravity.CENTER,
				).apply {
					marginStart = context.dp(56)
					marginEnd = context.dp(56)
				}
				addView(textViewError)
				addView(buttonRetry)
				addView(buttonErrorDetails)
			}

			parent.addView(layoutProgress)
			parent.addView(layoutError)

			return PageInfoBinding(
				rootView = parent,
				layoutProgress = layoutProgress,
				progressBar = progressBar,
				textViewStatus = textViewStatus,
				layoutError = layoutError,
				textViewError = textViewError,
				buttonRetry = buttonRetry,
				buttonErrorDetails = buttonErrorDetails,
			).also { parent.setTag(TAG_KEY, it) }
		}

		fun bind(root: View): PageInfoBinding {
			return checkNotNull(root.getTag(TAG_KEY) as? PageInfoBinding) {
				"PageInfoBinding not attached to $root"
			}
		}
	}
}

class PageItemBinding private constructor(
	private val rootView: FrameLayout,
	val ssiv: SubsamplingScaleImageView,
	val textViewNumber: TextView,
	val pageInfo: PageInfoBinding,
) : ViewBinding {

	override fun getRoot(): FrameLayout = rootView

	companion object {
		fun inflate(context: Context): PageItemBinding {
			val root = FrameLayout(context).apply {
				layoutParams = ViewGroup.LayoutParams(
					ViewGroup.LayoutParams.MATCH_PARENT,
					ViewGroup.LayoutParams.MATCH_PARENT,
				)
			}
			val ssiv = SubsamplingScaleImageView(context).apply {
				id = R.id.ssiv
				layoutParams = FrameLayout.LayoutParams(
					ViewGroup.LayoutParams.MATCH_PARENT,
					ViewGroup.LayoutParams.MATCH_PARENT,
				)
				isFocusable = true
				if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
					defaultFocusHighlightEnabled = false
				}
			}
			val marginSmall = context.resources.getDimensionPixelOffset(R.dimen.margin_small)
			val textViewNumber = TextView(context).apply {
				isSingleLine = true
				TextViewCompat.setTextAppearance(this, context.attrResId(materialR.attr.textAppearanceBodyMedium))
				setTextColor(context.getThemeColor(android.R.attr.textColorTertiary))
				layoutParams = FrameLayout.LayoutParams(
					ViewGroup.LayoutParams.WRAP_CONTENT,
					ViewGroup.LayoutParams.WRAP_CONTENT,
					Gravity.END or Gravity.BOTTOM,
				).apply {
					setMargins(marginSmall, marginSmall, marginSmall, marginSmall)
				}
			}
			root.addView(ssiv)
			root.addView(textViewNumber)
			val pageInfo = PageInfoBinding.attachTo(root)
			return PageItemBinding(root, ssiv, textViewNumber, pageInfo)
		}
	}
}

class WebtoonPageItemBinding private constructor(
	private val rootView: WebtoonFrameLayout,
	val ssiv: WebtoonImageView,
	val pageInfo: PageInfoBinding,
) : ViewBinding {

	override fun getRoot(): WebtoonFrameLayout = rootView

	companion object {
		fun inflate(context: Context): WebtoonPageItemBinding {
			val root = WebtoonFrameLayout(context).apply {
				layoutParams = ViewGroup.LayoutParams(
					ViewGroup.LayoutParams.MATCH_PARENT,
					ViewGroup.LayoutParams.WRAP_CONTENT,
				)
				if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
					defaultFocusHighlightEnabled = false
				}
			}
			val ssiv = WebtoonImageView(context).apply {
				id = R.id.ssiv
				layoutParams = FrameLayout.LayoutParams(
					ViewGroup.LayoutParams.MATCH_PARENT,
					ViewGroup.LayoutParams.WRAP_CONTENT,
				)
				minimumHeight = context.dp(1)
				if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
					defaultFocusHighlightEnabled = false
				}
				isPanEnabled = false
				isQuickScaleEnabled = false
				isZoomEnabled = false
			}
			root.addView(ssiv)
			val pageInfo = PageInfoBinding.attachTo(root)
			return WebtoonPageItemBinding(root, ssiv, pageInfo)
		}
	}
}

class ReaderPagerBinding private constructor(
	val pager: ViewPager2,
) : ViewBinding {

	override fun getRoot(): ViewPager2 = pager

	companion object {
		fun inflate(context: Context): ReaderPagerBinding {
			val pager = ViewPager2(context).apply {
				layoutParams = ViewGroup.LayoutParams(
					ViewGroup.LayoutParams.MATCH_PARENT,
					ViewGroup.LayoutParams.MATCH_PARENT,
				)
				if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
					defaultFocusHighlightEnabled = false
				}
			}
			return ReaderPagerBinding(pager)
		}
	}
}

class ReaderWebtoonBinding private constructor(
	val frame: WebtoonScalingFrame,
	val recyclerView: WebtoonRecyclerView,
	val feedbackTop: TextView,
	val feedbackBottom: TextView,
) : ViewBinding {

	override fun getRoot(): WebtoonScalingFrame = frame

	companion object {
		fun inflate(context: Context): ReaderWebtoonBinding {
			val screenPadding = context.resources.getDimensionPixelOffset(R.dimen.screen_padding)
			val marginNormal = context.resources.getDimensionPixelOffset(R.dimen.margin_normal)
			val marginSmall = context.resources.getDimensionPixelOffset(R.dimen.margin_small)
			val darkContext = ContextThemeWrapper(context, materialR.style.ThemeOverlay_Material3_Dark)

			val frame = WebtoonScalingFrame(context).apply {
				layoutParams = ViewGroup.LayoutParams(
					ViewGroup.LayoutParams.MATCH_PARENT,
					ViewGroup.LayoutParams.MATCH_PARENT,
				)
				isFocusable = true
				if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
					defaultFocusHighlightEnabled = false
				}
			}
			val recyclerView = WebtoonRecyclerView(context).apply {
				layoutParams = FrameLayout.LayoutParams(
					ViewGroup.LayoutParams.MATCH_PARENT,
					ViewGroup.LayoutParams.MATCH_PARENT,
				)
				layoutManager = WebtoonLayoutManager(context)
				if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
					defaultFocusHighlightEnabled = false
				}
			}
			fun createFeedback(textRes: Int, gravity: Int): TextView = TextView(darkContext).apply {
				setText(textRes)
				this.gravity = Gravity.CENTER
				alpha = 0f
				background = ContextCompat.getDrawable(darkContext, R.drawable.bg_reader_indicator)
				setPadding(marginNormal, marginSmall, marginNormal, marginSmall)
				TextViewCompat.setTextAppearance(this, darkContext.attrResId(materialR.attr.textAppearanceBodyLarge))
				layoutParams = FrameLayout.LayoutParams(
					ViewGroup.LayoutParams.WRAP_CONTENT,
					ViewGroup.LayoutParams.WRAP_CONTENT,
					gravity,
				).apply {
					setMargins(screenPadding, screenPadding, screenPadding, screenPadding)
				}
			}
			val feedbackTop = createFeedback(R.string.pull_to_prev_chapter, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
			val feedbackBottom = createFeedback(R.string.pull_to_next_chapter, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
			frame.addView(recyclerView)
			frame.addView(feedbackTop)
			frame.addView(feedbackBottom)
			return ReaderWebtoonBinding(frame, recyclerView, feedbackTop, feedbackBottom)
		}
	}
}

class ReaderDoubleBinding private constructor(
	val frame: DoublePageScalingFrame,
	val recyclerView: RecyclerView,
) : ViewBinding {

	override fun getRoot(): DoublePageScalingFrame = frame

	companion object {
		fun inflate(context: Context): ReaderDoubleBinding {
			val frame = DoublePageScalingFrame(context).apply {
				layoutParams = ViewGroup.LayoutParams(
					ViewGroup.LayoutParams.MATCH_PARENT,
					ViewGroup.LayoutParams.MATCH_PARENT,
				)
				isFocusable = true
				if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
					defaultFocusHighlightEnabled = false
				}
			}
			val recyclerView = RecyclerView(context).apply {
				layoutParams = FrameLayout.LayoutParams(
					ViewGroup.LayoutParams.MATCH_PARENT,
					ViewGroup.LayoutParams.MATCH_PARENT,
				)
				layoutManager = DoublePageLayoutManager(context, null, 0, 0)
				if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
					defaultFocusHighlightEnabled = false
				}
			}
			frame.addView(recyclerView)
			return ReaderDoubleBinding(frame, recyclerView)
		}
	}
}

class PageScrubPreviewBinding private constructor(
	private val rootView: FrameLayout,
	val imageViewThumb: CoverImageView,
	val textViewNumber: TextView,
) : ViewBinding {

	override fun getRoot(): FrameLayout = rootView

	companion object {
		fun inflate(context: Context): PageScrubPreviewBinding {
			val root = FrameLayout(context).apply {
				clipChildren = false
				clipToPadding = false
				setPadding(context.dp(8))
				layoutParams = ViewGroup.LayoutParams(
					ViewGroup.LayoutParams.WRAP_CONTENT,
					ViewGroup.LayoutParams.WRAP_CONTENT,
				)
			}
			val cardWidth = context.resources.getDimensionPixelSize(R.dimen.reader_scrub_preview_width)
			val cardHeight = context.resources.getDimensionPixelSize(R.dimen.reader_scrub_preview_height)
			val card = MaterialCardView(context, null, materialR.attr.materialCardViewFilledStyle).apply {
				layoutParams = FrameLayout.LayoutParams(cardWidth, cardHeight)
				setCardBackgroundColor(context.getThemeColor(materialR.attr.colorSurfaceContainerHigh))
				radius = context.dp(16).toFloat()
				cardElevation = context.dp(6).toFloat()
				strokeColor = context.getThemeColor(materialR.attr.colorOutline)
				strokeWidth = context.dp(2)
			}
			val imageViewThumb = CoverImageView(context).apply {
				layoutParams = FrameLayout.LayoutParams(
					ViewGroup.LayoutParams.MATCH_PARENT,
					ViewGroup.LayoutParams.MATCH_PARENT,
				)
				scaleType = ImageView.ScaleType.CENTER_CROP
				trimImage = true
			}
			val indicatorSize = context.resources.getDimensionPixelSize(R.dimen.card_indicator_size)
			val indicatorOffset = context.resources.getDimensionPixelOffset(R.dimen.card_indicator_offset)
			val textViewNumber = TextView(context).apply {
				layoutParams = FrameLayout.LayoutParams(indicatorSize, indicatorSize, Gravity.BOTTOM or Gravity.END).apply {
					setMargins(indicatorOffset, indicatorOffset, indicatorOffset, indicatorOffset)
				}
				background = ContextCompat.getDrawable(context, R.drawable.bg_badge_accent)
				ellipsize = null
				gravity = Gravity.CENTER
				isSingleLine = true
				textAlignment = View.TEXT_ALIGNMENT_CENTER
				setTextColor(context.getThemeColor(materialR.attr.colorOnTertiary))
				setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
			}
			card.addView(imageViewThumb)
			card.addView(textViewNumber)
			root.addView(card)
			return PageScrubPreviewBinding(root, imageViewThumb, textViewNumber)
		}
	}
}

class ReaderActionsBinding private constructor(
	private val rootView: ViewGroup,
	val buttonPrev: MaterialButton,
	val slider: Slider,
	val buttonNext: MaterialButton,
	val buttonSave: MaterialButton,
	val buttonTimer: MaterialButton,
	val buttonScreenRotation: MaterialButton,
	val buttonBookmark: MaterialButton,
	val buttonPagesThumbs: MaterialButton,
	val buttonComments: MaterialButton,
	val buttonOptions: MaterialButton,
) : ViewBinding {

	override fun getRoot(): View = rootView

	companion object {
		fun inflate(context: Context, parent: LinearLayout): ReaderActionsBinding {
			parent.gravity = Gravity.CENTER_VERTICAL
			val btnContext = ContextThemeWrapper(context, R.style.Widget_Kotatsu_ReaderFloatingToolbar_IconButton)
			val size48 = context.dp(48)

			fun makeIconButton(iconRes: Int, descRes: Int, marginEndPx: Int = 0): MaterialButton {
				val wrapper = FrameLayout(context).apply {
					layoutParams = LinearLayout.LayoutParams(
						ViewGroup.LayoutParams.WRAP_CONTENT,
						ViewGroup.LayoutParams.WRAP_CONTENT,
					).apply {
						marginEnd = marginEndPx
					}
				}
				val btn = MaterialButton(btnContext, null, materialR.attr.materialIconButtonStyle).apply {
					layoutParams = FrameLayout.LayoutParams(size48, size48, Gravity.CENTER)
					contentDescription = context.getString(descRes)
					setIconResource(iconRes)
					iconTint = ContextCompat.getColorStateList(context, R.color.reader_toolbar_icon)
					backgroundTintList = ColorStateList.valueOf(android.graphics.Color.TRANSPARENT)
					iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
					iconPadding = 0
					minWidth = 0
					minimumWidth = 0
					minHeight = 0
					minimumHeight = 0
					insetLeft = 0
					insetRight = 0
					insetTop = 0
					insetBottom = 0
					setPadding(0, 0, 0, 0)
				}
				wrapper.addView(btn)
				parent.addView(wrapper)
				return btn
			}

			val prevMargin = context.resources.getDimensionPixelOffset(R.dimen.reader_actions_options_margin_end)
			val buttonPrev = makeIconButton(R.drawable.ic_prev, R.string.prev_chapter, prevMargin).apply { id = R.id.button_prev }

			val slider = Slider(context).apply {
				layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
				stepSize = 1f
				valueFrom = 0f
				labelBehavior = LabelFormatter.LABEL_FLOATING
			}
			parent.addView(slider)

			val buttonNext = makeIconButton(R.drawable.ic_action_skip, R.string.next_chapter).apply { id = R.id.button_next }
			val buttonSave = makeIconButton(R.drawable.ic_save, R.string.save_page)
			val buttonTimer = makeIconButton(R.drawable.ic_timer, R.string.automatic_scroll)
			val buttonScreenRotation = makeIconButton(R.drawable.ic_screen_rotation, R.string.screen_orientation)
			val buttonBookmark = makeIconButton(R.drawable.ic_bookmark, R.string.bookmark_add)
			val buttonPagesThumbs = makeIconButton(R.drawable.ic_grid, R.string.pages)
			val buttonComments = makeIconButton(R.drawable.ic_comment, R.string.community_comments)
			val buttonOptions = makeIconButton(R.drawable.ic_more_vert, R.string.options)

			return ReaderActionsBinding(
				rootView = parent,
				buttonPrev = buttonPrev,
				slider = slider,
				buttonNext = buttonNext,
				buttonSave = buttonSave,
				buttonTimer = buttonTimer,
				buttonScreenRotation = buttonScreenRotation,
				buttonBookmark = buttonBookmark,
				buttonPagesThumbs = buttonPagesThumbs,
				buttonComments = buttonComments,
				buttonOptions = buttonOptions,
			)
		}
	}
}

class ScrollTimerBinding private constructor(
	private val rootView: ViewGroup,
	val switchScrollTimer: MaterialSwitch,
	val sliderTimer: Slider,
	val buttonFab: MaterialSwitch,
	val buttonClose: MaterialButton,
	val textViewValue: TextView,
	val textViewDescription: TextView,
) : ViewBinding {

	override fun getRoot(): View = rootView

	companion object {
		fun inflate(context: Context, parent: LinearLayout): ScrollTimerBinding {
			parent.orientation = LinearLayout.VERTICAL

			val header = LinearLayout(context).apply {
				orientation = LinearLayout.HORIZONTAL
				gravity = Gravity.CENTER_VERTICAL
				minimumHeight = context.dp(56)
				setPadding(context.dp(20), 0, context.dp(12), 0)
				layoutParams = LinearLayout.LayoutParams(
					ViewGroup.LayoutParams.MATCH_PARENT,
					ViewGroup.LayoutParams.WRAP_CONTENT,
				)
			}

			val icon = ImageView(context).apply {
				layoutParams = LinearLayout.LayoutParams(context.dp(20), context.dp(20))
				setImageResource(R.drawable.ic_timer)
				imageTintList = ColorStateList.valueOf(context.getThemeColor(androidx.appcompat.R.attr.colorPrimary))
			}

			val title = TextView(context).apply {
				layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
					marginStart = context.dp(12)
				}
				setText(R.string.automatic_scroll)
				TextViewCompat.setTextAppearance(this, context.attrResId(materialR.attr.textAppearanceTitleMedium))
			}

			val buttonClose = MaterialButton(context, null, materialR.attr.materialIconButtonFilledTonalStyle).apply {
				layoutParams = LinearLayout.LayoutParams(context.dp(40), context.dp(40))
				contentDescription = context.getString(R.string.close)
				insetTop = 0
				insetBottom = 0
				cornerRadius = context.dp(20)
				setIconResource(R.drawable.ic_close)
				iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
				iconPadding = 0
				iconSize = context.dp(20)
			}

			header.addView(icon)
			header.addView(title)
			header.addView(buttonClose)
			parent.addView(header)

			val sections = LinearLayout(context).apply {
				orientation = LinearLayout.VERTICAL
				background = ContextCompat.getDrawable(context, R.drawable.bg_reader_panel_item)
				layoutParams = LinearLayout.LayoutParams(
					ViewGroup.LayoutParams.MATCH_PARENT,
					ViewGroup.LayoutParams.WRAP_CONTENT,
				).apply {
					marginStart = context.dp(12)
					marginEnd = context.dp(12)
					bottomMargin = context.dp(12)
				}
			}

			val switchScrollTimer = MaterialSwitch(context).apply {
				layoutParams = LinearLayout.LayoutParams(
					ViewGroup.LayoutParams.MATCH_PARENT,
					ViewGroup.LayoutParams.WRAP_CONTENT,
				)
				minimumHeight = context.dp(56)
				setPadding(context.dp(16), 0, context.dp(16), 0)
				isSingleLine = true
				ellipsize = TextUtils.TruncateAt.END
				setText(R.string.enable)
				TextViewCompat.setTextAppearance(this, context.attrResId(materialR.attr.textAppearanceTitleSmall))
				thumbIconDrawable = ContextCompat.getDrawable(context, R.drawable.sel_m3e_switch_thumb)
			}

			val speedContainer = LinearLayout(context).apply {
				orientation = LinearLayout.VERTICAL
				setPadding(context.dp(16), 0, context.dp(16), context.dp(4))
				layoutParams = LinearLayout.LayoutParams(
					ViewGroup.LayoutParams.MATCH_PARENT,
					ViewGroup.LayoutParams.WRAP_CONTENT,
				)
			}

			val speedHeader = LinearLayout(context).apply {
				orientation = LinearLayout.HORIZONTAL
				layoutParams = LinearLayout.LayoutParams(
					ViewGroup.LayoutParams.MATCH_PARENT,
					ViewGroup.LayoutParams.WRAP_CONTENT,
				)
			}
			val labelTimer = TextView(context).apply {
				layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
				setText(R.string.speed)
				TextViewCompat.setTextAppearance(this, context.attrResId(materialR.attr.textAppearanceTitleSmall))
			}
			val textViewValue = TextView(context).apply {
				layoutParams = LinearLayout.LayoutParams(
					ViewGroup.LayoutParams.WRAP_CONTENT,
					ViewGroup.LayoutParams.WRAP_CONTENT,
				)
				TextViewCompat.setTextAppearance(this, context.attrResId(materialR.attr.textAppearanceTitleSmall))
				setTextColor(context.getThemeColor(androidx.appcompat.R.attr.colorPrimary))
			}
			speedHeader.addView(labelTimer)
			speedHeader.addView(textViewValue)

			val sliderTimer = Slider(context).apply {
				layoutParams = LinearLayout.LayoutParams(
					ViewGroup.LayoutParams.MATCH_PARENT,
					ViewGroup.LayoutParams.WRAP_CONTENT,
				).apply {
					topMargin = context.dp(4)
				}
				contentDescription = context.getString(R.string.speed)
				valueFrom = 0.01f
				valueTo = 1.0f
				labelBehavior = LabelFormatter.LABEL_GONE
			}

			val textViewDescription = TextView(context).apply {
				layoutParams = LinearLayout.LayoutParams(
					ViewGroup.LayoutParams.MATCH_PARENT,
					ViewGroup.LayoutParams.WRAP_CONTENT,
				)
				TextViewCompat.setTextAppearance(this, context.attrResId(materialR.attr.textAppearanceBodySmall))
				setTextColor(context.getThemeColor(android.R.attr.textColorSecondary))
			}

			speedContainer.addView(speedHeader)
			speedContainer.addView(sliderTimer)
			speedContainer.addView(textViewDescription)

			val buttonFab = MaterialSwitch(context).apply {
				layoutParams = LinearLayout.LayoutParams(
					ViewGroup.LayoutParams.MATCH_PARENT,
					ViewGroup.LayoutParams.WRAP_CONTENT,
				)
				minimumHeight = context.dp(56)
				setPadding(context.dp(16), 0, context.dp(16), 0)
				isSingleLine = true
				ellipsize = TextUtils.TruncateAt.END
				setText(R.string.show_floating_control_button)
				TextViewCompat.setTextAppearance(this, context.attrResId(materialR.attr.textAppearanceTitleSmall))
				thumbIconDrawable = ContextCompat.getDrawable(context, R.drawable.sel_m3e_switch_thumb)
			}

			sections.addView(switchScrollTimer)
			sections.addView(speedContainer)
			sections.addView(buttonFab)
			parent.addView(sections)

			return ScrollTimerBinding(
				rootView = parent,
				switchScrollTimer = switchScrollTimer,
				sliderTimer = sliderTimer,
				buttonFab = buttonFab,
				buttonClose = buttonClose,
				textViewValue = textViewValue,
				textViewDescription = textViewDescription,
			)
		}
	}
}

class ReaderActivityBinding private constructor(
	private val rootView: CoordinatorLayout,
	val container: FragmentContainerView,
	val buttonTimerFab: MaterialButton,
	val zoomControl: ZoomControl,
	val infoBar: ReaderInfoBarView,
	val timerControl: ScrollTimerControlView,
	val appbarTop: AppBarLayout,
	val toolbar: MaterialToolbar,
	val textViewReaderTitle: TextView,
	val textViewReaderSubtitle: TextView,
	val toolbarDocked: FloatingToolbarLayout,
	val actionsView: ReaderActionsView,
	val toastView: ReaderToastView,
	val layoutLoading: LinearLayout,
	val progressBar: LoadingIndicator,
	val textViewLoading: TextView,
) : ViewBinding {

	override fun getRoot(): CoordinatorLayout = rootView

	companion object {
		fun inflate(inflater: LayoutInflater): ReaderActivityBinding {
			val context = inflater.context
			val screenPadding = context.resources.getDimensionPixelOffset(R.dimen.screen_padding)
			val marginSmall = context.resources.getDimensionPixelOffset(R.dimen.margin_small)
			val isWideLandscape = context.resources.configuration.screenWidthDp >= 600 &&
				context.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE

			val root = CoordinatorLayout(context).apply {
				layoutParams = ViewGroup.LayoutParams(
					ViewGroup.LayoutParams.MATCH_PARENT,
					ViewGroup.LayoutParams.MATCH_PARENT,
				)
			}

			val container = FragmentContainerView(context).apply {
				id = R.id.container
				layoutParams = CoordinatorLayout.LayoutParams(
					ViewGroup.LayoutParams.MATCH_PARENT,
					ViewGroup.LayoutParams.MATCH_PARENT,
				)
			}

			val buttonTimerFab = MaterialButton(context, null, materialR.attr.materialIconButtonOutlinedStyle).apply {
				setIconResource(R.drawable.ic_timelapse)
				isVisible = false
				layoutParams = CoordinatorLayout.LayoutParams(
					ViewGroup.LayoutParams.WRAP_CONTENT,
					ViewGroup.LayoutParams.WRAP_CONTENT,
				).apply {
					gravity = Gravity.BOTTOM or Gravity.END
					val m = context.dp(16)
					setMargins(m, m, m, m)
					insetEdge = Gravity.BOTTOM
				}
			}

			val zoomControl = ZoomControl(context).apply {
				isVisible = false
				layoutParams = CoordinatorLayout.LayoutParams(
					ViewGroup.LayoutParams.WRAP_CONTENT,
					ViewGroup.LayoutParams.WRAP_CONTENT,
				).apply {
					gravity = Gravity.BOTTOM or Gravity.END
					val m = context.dp(16)
					setMargins(m, m, m, m)
					dodgeInsetEdges = Gravity.BOTTOM
				}
			}

			val infoBar = ReaderInfoBarView(context).apply {
				setPadding(context.dp(6))
				setTextSizeSp(12f)
				isVisible = false
				layoutParams = CoordinatorLayout.LayoutParams(
					ViewGroup.LayoutParams.MATCH_PARENT,
					ViewGroup.LayoutParams.WRAP_CONTENT,
				).apply {
					gravity = Gravity.TOP
				}
			}

			val timerControl = ScrollTimerControlView(context).apply {
				background = ContextCompat.getDrawable(context, R.drawable.bg_reader_panel)
				elevation = context.dp(4).toFloat()
				isVisible = false
				layoutParams = CoordinatorLayout.LayoutParams(
					if (isWideLandscape) context.dp(340) else ViewGroup.LayoutParams.MATCH_PARENT,
					ViewGroup.LayoutParams.WRAP_CONTENT,
				).apply {
					gravity = if (isWideLandscape) Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL else Gravity.BOTTOM
					setMargins(screenPadding, screenPadding, screenPadding, screenPadding)
				}
			}

			val surfaceContainerColor = context.getThemeColor(materialR.attr.colorSurfaceContainer)
			val appbarTop = AppBarLayout(context).apply {
				layoutParams = CoordinatorLayout.LayoutParams(
					ViewGroup.LayoutParams.MATCH_PARENT,
					ViewGroup.LayoutParams.WRAP_CONTENT,
				)
				backgroundTintList = ColorStateList.valueOf(surfaceContainerColor)
				elevation = 0f
				isLiftOnScroll = false
				setStatusBarForegroundColor(surfaceContainerColor)
			}

			val toolbar = MaterialToolbar(context).apply {
				id = R.id.toolbar
				layoutParams = AppBarLayout.LayoutParams(
					ViewGroup.LayoutParams.MATCH_PARENT,
					ViewGroup.LayoutParams.WRAP_CONTENT,
				)
				val actionBarSize = TypedValue().let { tv ->
					if (context.theme.resolveAttribute(android.R.attr.actionBarSize, tv, true)) {
						TypedValue.complexToDimensionPixelSize(tv.data, context.resources.displayMetrics)
					} else {
						context.dp(56)
					}
				}
				minimumHeight = actionBarSize
				contentInsetStartWithNavigation = 0
				contentInsetEndWithActions = context.resources.getDimensionPixelOffset(R.dimen.reader_toolbar_actions_end_inset)
				popupTheme = R.style.ThemeOverlay_Kotatsu
			}

			val titleBox = LinearLayout(context).apply {
				orientation = LinearLayout.VERTICAL
				layoutParams = androidx.appcompat.widget.Toolbar.LayoutParams(
					ViewGroup.LayoutParams.MATCH_PARENT,
					ViewGroup.LayoutParams.WRAP_CONTENT,
					Gravity.CENTER_VERTICAL,
				)
			}

			val textViewReaderTitle = TextView(context).apply {
				layoutParams = LinearLayout.LayoutParams(
					ViewGroup.LayoutParams.MATCH_PARENT,
					ViewGroup.LayoutParams.WRAP_CONTENT,
				)
				ellipsize = TextUtils.TruncateAt.END
				includeFontPadding = false
				maxLines = 1
				TextViewCompat.setTextAppearance(this, context.attrResId(materialR.attr.textAppearanceTitleMedium))
				setTextColor(context.getThemeColor(materialR.attr.colorOnSurface))
				setTypeface(typeface, Typeface.BOLD)
			}

			val textViewReaderSubtitle = TextView(context).apply {
				layoutParams = LinearLayout.LayoutParams(
					ViewGroup.LayoutParams.MATCH_PARENT,
					ViewGroup.LayoutParams.WRAP_CONTENT,
				).apply {
					topMargin = context.dp(3)
				}
				ellipsize = TextUtils.TruncateAt.END
				includeFontPadding = false
				maxLines = 1
				TextViewCompat.setTextAppearance(this, context.attrResId(materialR.attr.textAppearanceBodySmall))
				setTextColor(context.getThemeColor(materialR.attr.colorOnSurfaceVariant))
			}

			titleBox.addView(textViewReaderTitle)
			titleBox.addView(textViewReaderSubtitle)
			toolbar.addView(titleBox)
			appbarTop.addView(toolbar)

			val floatingToolbarContext = ContextThemeWrapper(context, R.style.Widget_Kotatsu_ReaderFloatingToolbar)
			val toolbarDocked = FloatingToolbarLayout(floatingToolbarContext).apply {
				background = android.graphics.drawable.GradientDrawable().apply {
					shape = android.graphics.drawable.GradientDrawable.RECTANGLE
					cornerRadius = context.dp(32).toFloat()
					setColor(surfaceContainerColor)
				}
				elevation = context.dp(6).toFloat()
				clipToOutline = true
				layoutParams = CoordinatorLayout.LayoutParams(
					ViewGroup.LayoutParams.WRAP_CONTENT,
					ViewGroup.LayoutParams.WRAP_CONTENT,
				).apply {
					gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
					marginStart = screenPadding
					marginEnd = screenPadding
					bottomMargin = screenPadding
					insetEdge = Gravity.BOTTOM
				}
			}

			val padVert = context.resources.getDimensionPixelOffset(R.dimen.reader_docked_toolbar_padding_vertical)
			val actionsView = ReaderActionsView(context).apply {
				layoutParams = FrameLayout.LayoutParams(
					ViewGroup.LayoutParams.MATCH_PARENT,
					ViewGroup.LayoutParams.WRAP_CONTENT,
				)
				setPadding(marginSmall, padVert, marginSmall, padVert)
			}
			toolbarDocked.addView(actionsView)

			val darkContext = ContextThemeWrapper(context, materialR.style.ThemeOverlay_Material3_Dark)
			val toastView = ReaderToastView(darkContext).apply {
				background = ContextCompat.getDrawable(darkContext, R.drawable.bg_reader_indicator)
				compoundDrawablePadding = context.dp(6)
				elevation = context.dp(16).toFloat()
				isSingleLine = true
				TextViewCompat.setTextAppearance(this, darkContext.attrResId(materialR.attr.textAppearanceBodySmall))
				isVisible = false
				layoutParams = CoordinatorLayout.LayoutParams(
					ViewGroup.LayoutParams.WRAP_CONTENT,
					ViewGroup.LayoutParams.WRAP_CONTENT,
				).apply {
					gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
					bottomMargin = context.dp(20)
					dodgeInsetEdges = Gravity.BOTTOM
				}
			}

			val progressBar = LoadingIndicator(context).apply {
				layoutParams = LinearLayout.LayoutParams(
					ViewGroup.LayoutParams.WRAP_CONTENT,
					ViewGroup.LayoutParams.WRAP_CONTENT,
				)
			}

			val textViewLoading = TextView(context).apply {
				setText(R.string.loading_)
				TextViewCompat.setTextAppearance(this, context.attrResId(materialR.attr.textAppearanceTitleMedium))
				layoutParams = LinearLayout.LayoutParams(
					ViewGroup.LayoutParams.WRAP_CONTENT,
					ViewGroup.LayoutParams.WRAP_CONTENT,
				).apply {
					topMargin = context.dp(10)
				}
			}

			val layoutLoading = LinearLayout(context).apply {
				orientation = LinearLayout.VERTICAL
				gravity = Gravity.CENTER_HORIZONTAL
				background = ContextCompat.getDrawable(context, R.drawable.bg_card)
				outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
				backgroundTintList = ColorStateList.valueOf(surfaceContainerColor)
				setPadding(screenPadding)
				layoutParams = CoordinatorLayout.LayoutParams(
					ViewGroup.LayoutParams.WRAP_CONTENT,
					ViewGroup.LayoutParams.WRAP_CONTENT,
				).apply {
					gravity = Gravity.CENTER
				}
				addView(progressBar)
				addView(textViewLoading)
			}

			root.addView(container)
			root.addView(buttonTimerFab)
			root.addView(zoomControl)
			root.addView(infoBar)
			root.addView(timerControl)
			root.addView(appbarTop)
			root.addView(toolbarDocked)
			root.addView(toastView)
			root.addView(layoutLoading)

			return ReaderActivityBinding(
				rootView = root,
				container = container,
				buttonTimerFab = buttonTimerFab,
				zoomControl = zoomControl,
				infoBar = infoBar,
				timerControl = timerControl,
				appbarTop = appbarTop,
				toolbar = toolbar,
				textViewReaderTitle = textViewReaderTitle,
				textViewReaderSubtitle = textViewReaderSubtitle,
				toolbarDocked = toolbarDocked,
				actionsView = actionsView,
				toastView = toastView,
				layoutLoading = layoutLoading,
				progressBar = progressBar,
				textViewLoading = textViewLoading,
			)
		}
	}
}
