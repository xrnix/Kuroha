package app.kuroha.reader.ui.erase

import android.animation.ValueAnimator
import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.FrameLayout
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import app.kuroha.R
import app.kuroha.core.util.ext.getThemeColor
import app.kuroha.core.util.ext.isAnimationsEnabled

/**
 * Walks the reader through the erase gesture on the page they are actually reading.
 *
 * Only says what to do next: the gesture itself is the real one, run by [EraseController] in practice mode, which
 * shows everything an erase shows without remembering anything. Touches go through to the page, except on the card.
 */
class EraseTutorialView @JvmOverloads constructor(
	context: Context,
	attrs: AttributeSet? = null,
) : FrameLayout(context, attrs), EraseController.PracticeListener {

	private enum class Step(@StringRes val title: Int, @StringRes val body: Int) {
		RUB(R.string.erase_tutorial_rub_title, R.string.erase_tutorial_rub_body),
		ADJUST(R.string.erase_tutorial_adjust_title, R.string.erase_tutorial_adjust_body),
		DONE(R.string.erase_tutorial_done_title, R.string.erase_tutorial_done_body),
	}

	/** Called with true if they went all the way through, false if they skipped it. */
	var onFinished: ((Boolean) -> Unit)? = null

	private val card: View
	private val title: TextView
	private val body: TextView
	private val note: View
	private val skip: View
	private val done: View
	private val demo: View
	private val demoHand: View
	private val demoStroke: View
	private var demoAnimator: ValueAnimator? = null

	init {
		val d = resources.displayMetrics.density
		fun dp(v: Int) = (v * d).toInt()
		fun attrRes(attr: Int): Int {
			val tv = android.util.TypedValue()
			context.theme.resolveAttribute(attr, tv, true)
			return tv.resourceId
		}
		val primaryColor = context.getThemeColor(androidx.appcompat.R.attr.colorPrimary)
		val surfaceHigh = context.getThemeColor(com.google.android.material.R.attr.colorSurfaceContainerHigh)

		demoStroke = View(context).apply {
			alpha = 0.45f
			background = androidx.core.content.ContextCompat.getDrawable(context, R.drawable.bg_card)
			backgroundTintList = android.content.res.ColorStateList.valueOf(primaryColor)
			layoutParams = LayoutParams(dp(152), dp(20), android.view.Gravity.CENTER_HORIZONTAL).apply {
				topMargin = dp(14)
			}
		}
		demoHand = android.widget.ImageView(context).apply {
			setImageResource(R.drawable.ic_erase_tutorial_hand)
			elevation = dp(2).toFloat()
			layoutParams = LayoutParams(dp(72), dp(72), android.view.Gravity.CENTER_HORIZONTAL)
		}
		demo = FrameLayout(context).apply {
			importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
			layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, android.view.Gravity.CENTER)
			addView(demoStroke)
			addView(demoHand)
		}

		title = TextView(context).apply {
			androidx.core.widget.TextViewCompat.setTextAppearance(this, attrRes(com.google.android.material.R.attr.textAppearanceTitleMedium))
			layoutParams = android.widget.LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
		}
		body = TextView(context).apply {
			androidx.core.widget.TextViewCompat.setTextAppearance(this, attrRes(com.google.android.material.R.attr.textAppearanceBodyMedium))
			layoutParams = android.widget.LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
				topMargin = dp(4)
			}
		}
		note = TextView(context).apply {
			setText(R.string.erase_tutorial_practice)
			androidx.core.widget.TextViewCompat.setTextAppearance(this, attrRes(com.google.android.material.R.attr.textAppearanceLabelMedium))
			setTextColor(primaryColor)
			layoutParams = android.widget.LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
				topMargin = dp(6)
			}
		}
		skip = com.google.android.material.button.MaterialButton(context, null, android.R.attr.borderlessButtonStyle).apply {
			setText(R.string.skip)
			layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, android.view.Gravity.END)
			setOnClickListener { finish(completed = false) }
		}
		done = com.google.android.material.button.MaterialButton(context, null, android.R.attr.borderlessButtonStyle).apply {
			setText(R.string.got_it)
			isVisible = false
			layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, android.view.Gravity.END)
			setOnClickListener { finish(completed = true) }
		}
		val buttonBar = FrameLayout(context).apply {
			layoutParams = android.widget.LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
				topMargin = dp(2)
			}
			addView(skip)
			addView(done)
		}
		card = android.widget.LinearLayout(context).apply {
			orientation = android.widget.LinearLayout.VERTICAL
			background = androidx.core.content.ContextCompat.getDrawable(context, R.drawable.bg_card)
			backgroundTintList = android.content.res.ColorStateList.valueOf(surfaceHigh)
			isClickable = true
			isFocusable = true
			elevation = dp(4).toFloat()
			setPadding(dp(16), dp(14), dp(16), dp(6))
			layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, android.view.Gravity.TOP).apply {
				marginStart = dp(12)
				marginEnd = dp(12)
				topMargin = dp(12)
			}
			addView(title)
			addView(body)
			addView(note)
			addView(buttonBar)
		}
		addView(demo)
		addView(card)
		ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
			val top = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()).top
			card.updateLayoutParams<LayoutParams> { topMargin = top + cardMargin }
			insets
		}
		isVisible = false
	}

	fun start() {
		isVisible = true
		show(Step.RUB)
		ViewCompat.requestApplyInsets(this)
	}

	fun stop() {
		stopDemo()
		isVisible = false
	}

	override fun onRubbing(isRubbing: Boolean) {
		if (isRubbing) {
			stopDemo()
			demo.isVisible = false
		} else if (isVisible) {
			show(Step.RUB)
		}
	}

	override fun onSelectionOffered() = show(Step.ADJUST)

	override fun onPracticeCancelled() {
		if (isVisible) {
			show(Step.RUB)
		}
	}

	override fun onPracticeErased() = show(Step.DONE)

	override fun onDetachedFromWindow() {
		stopDemo()
		super.onDetachedFromWindow()
	}

	private fun finish(completed: Boolean) {
		stop()
		onFinished?.invoke(completed)
	}

	private fun show(step: Step) {
		title.setText(step.title)
		body.setText(step.body)
		note.isVisible = step != Step.DONE
		skip.isVisible = step != Step.DONE
		done.isVisible = step == Step.DONE
		if (step == Step.RUB) {
			demo.isVisible = true
			startDemo()
		} else {
			stopDemo()
			demo.isVisible = false
		}
	}

	/** The same motion the gesture wants: short and quick from side to side. Still, if animations are off. */
	private fun startDemo() {
		if (demoAnimator != null || !context.isAnimationsEnabled) {
			return
		}
		val reach = DEMO_REACH_DP * resources.displayMetrics.density
		demoAnimator = ValueAnimator.ofFloat(-reach, reach).apply {
			duration = DEMO_STROKE_MS
			repeatCount = ValueAnimator.INFINITE
			repeatMode = ValueAnimator.REVERSE
			interpolator = AccelerateDecelerateInterpolator()
			addUpdateListener { demoHand.translationX = it.animatedValue as Float }
			start()
		}
		demoStroke.isVisible = true
	}

	private fun stopDemo() {
		demoAnimator?.cancel()
		demoAnimator = null
	}

	private val cardMargin: Int
		get() = (CARD_MARGIN_DP * resources.displayMetrics.density).toInt()

	private companion object {
		const val DEMO_REACH_DP = 44f
		const val DEMO_STROKE_MS = 420L
		const val CARD_MARGIN_DP = 12f
	}
}
