package org.koitharu.kotatsu.reader.ui

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.os.BatteryManager
import android.os.Build
import android.util.AttributeSet
import android.view.RoundedCorner
import android.view.View
import android.view.WindowInsets
import androidx.annotation.AttrRes
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.content.withStyledAttributes
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.util.ext.getThemeColorStateList
import org.koitharu.kotatsu.core.util.ext.isNightMode
import org.koitharu.kotatsu.core.util.ext.measureDimension
import org.koitharu.kotatsu.core.util.ext.printStackTraceDebug
import org.koitharu.kotatsu.parsers.util.format
import org.koitharu.kotatsu.reader.ui.pager.ReaderUiState
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import com.google.android.material.R as materialR

private const val ALPHA_TEXT = 200
private const val ALPHA_BG = 180

class ReaderInfoBarView @JvmOverloads constructor(
	context: Context,
	attrs: AttributeSet? = null,
	@AttrRes defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

	private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
	private val textBounds = Rect()
	private val timeFormat = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
	private val systemStateReceiver = SystemStateReceiver()
	private var insetLeft: Int = 0
	private var insetRight: Int = 0
	private var insetTop: Int = 0
	private val insetLeftFallback: Int
	private val insetRightFallback: Int
	private val insetTopFallback: Int
	private val insetCornerFallback = getSystemUiDimensionOffset("rounded_corner_content_padding")
	private var colorText =
		(context.getThemeColorStateList(materialR.attr.colorOnSurface)
			?: ColorStateList.valueOf(Color.BLACK)).withAlpha(ALPHA_TEXT)
	private var colorBackground =
		(context.getThemeColorStateList(materialR.attr.colorSurface)
			?: ColorStateList.valueOf(Color.WHITE)).withAlpha(ALPHA_BG)
	private val batteryPaint = Paint(Paint.ANTI_ALIAS_FLAG)
	private val batteryBodyRect = RectF()
	private val batteryFillRect = RectF()
	private val batteryNubRect = RectF()
	private val boltPath = Path()

	private var currentTextColor: Int = Color.TRANSPARENT
	private var currentBackgroundColor: Int = Color.TRANSPARENT
	private var currentOutlineColor: Int = Color.TRANSPARENT
	private var timeText = timeFormat.format(LocalTime.now())
	private var batteryText = ""
	private var batteryLevel: Int = -1
	private var isBatteryCharging = false
	private var etaText: String = ""
	private var text: String = ""
	private var prevTextHeight: Int = 0

	private val innerHeight
		get() = height - paddingTop - paddingBottom - insetTop

	private val innerWidth
		get() = width - paddingLeft - paddingRight - insetLeft - insetRight

	var drawBackground: Boolean = false
		set(value) {
			field = value
			invalidate()
		}

	var isTimeVisible: Boolean = true
		set(value) {
			field = value
			invalidate()
		}

	init {
		context.withStyledAttributes(attrs, R.styleable.ReaderInfoBarView, defStyleAttr) {
			paint.strokeWidth = getDimension(R.styleable.ReaderInfoBarView_android_strokeWidth, 2f)
			paint.textSize = getDimension(R.styleable.ReaderInfoBarView_android_textSize, 16f)
		}
		runCatching {
			ResourcesCompat.getFont(context, R.font.google_sans_medium)
		}.getOrNull()?.let { paint.typeface = it }
		val insetStart = getSystemUiDimensionOffset("status_bar_padding_start").coerceAtLeast(0)
		val insetEnd = getSystemUiDimensionOffset("status_bar_padding_end").coerceAtLeast(0)
		val isRtl = layoutDirection == LAYOUT_DIRECTION_RTL
		insetLeftFallback = if (isRtl) insetEnd else insetStart
		insetRightFallback = if (isRtl) insetStart else insetEnd
		insetTopFallback = minOf(insetLeftFallback, insetRightFallback)
	}

	override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
		val desiredWidth = suggestedMinimumWidth + paddingLeft + paddingRight + insetLeft + insetRight
		val desiredHeight = maxOf(
			computeTextHeight().also { prevTextHeight = it },
			suggestedMinimumHeight,
		) + paddingTop + paddingBottom + insetTop
		setMeasuredDimension(
			measureDimension(desiredWidth, widthMeasureSpec),
			measureDimension(desiredHeight, heightMeasureSpec),
		)
	}

	override fun onDraw(canvas: Canvas) {
		super.onDraw(canvas)
		if (drawBackground) {
			canvas.drawColor(currentBackgroundColor)
		}
		computeTextHeight()
		val h = innerHeight.toFloat()
		val ty = h / 2f + textBounds.height() / 2f - textBounds.bottom
		paint.textAlign = Paint.Align.LEFT
		paint.color = currentTextColor
		paint.style = Paint.Style.FILL
		if (drawBackground) {
			canvas.drawText(text, (paddingLeft + insetLeft).toFloat(), paddingTop + insetTop + ty, paint)
		} else {
			canvas.drawTextOutline(text, (paddingLeft + insetLeft).toFloat(), paddingTop + insetTop + ty)
		}
		if (isTimeVisible) {
			paint.textAlign = Paint.Align.RIGHT
			var endX = (width - paddingRight - insetRight).toFloat()
			if (drawBackground) {
				canvas.drawText(timeText, endX, paddingTop + insetTop + ty, paint)
			} else {
				canvas.drawTextOutline(timeText, endX, paddingTop + insetTop + ty)
			}
			paint.getTextBounds(timeText, 0, timeText.length, textBounds)
			endX -= textBounds.width()
			endX -= h * 0.6f
			if (batteryText.isNotEmpty() && batteryLevel >= 0) {
				if (drawBackground) {
					canvas.drawText(batteryText, endX, paddingTop + insetTop + ty, paint)
				} else {
					canvas.drawTextOutline(batteryText, endX, paddingTop + insetTop + ty)
				}
				paint.getTextBounds(batteryText, 0, batteryText.length, textBounds)
				endX -= textBounds.width()
				endX -= h * 0.28f
				val glyphWidth = drawHorizontalBattery(
					canvas = canvas,
					rightX = endX,
					centerY = paddingTop + insetTop + h / 2f,
					glyphHeight = (h * 0.80f).coerceAtLeast(10f),
				)
				endX -= glyphWidth
				endX -= h * 0.6f
			}
			if (etaText.isNotEmpty()) {
				if (drawBackground) {
					canvas.drawText(etaText, endX, paddingTop + insetTop + ty, paint)
				} else {
					canvas.drawTextOutline(etaText, endX, paddingTop + insetTop + ty)
				}
			}
		} else if (etaText.isNotEmpty()) {
			paint.textAlign = Paint.Align.RIGHT
			val endX = (width - paddingRight - insetRight).toFloat()
			if (drawBackground) {
				canvas.drawText(etaText, endX, paddingTop + insetTop + ty, paint)
			} else {
				canvas.drawTextOutline(etaText, endX, paddingTop + insetTop + ty)
			}
		}
	}

	override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
		super.onSizeChanged(w, h, oldw, oldh)
		updateCutoutInsets(ViewCompat.getRootWindowInsets(this))
	}

	override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
		updateCutoutInsets(WindowInsetsCompat.toWindowInsetsCompat(insets))
		return super.onApplyWindowInsets(insets)
	}

	override fun onAttachedToWindow() {
		super.onAttachedToWindow()
		ContextCompat.registerReceiver(
			context,
			systemStateReceiver,
			IntentFilter().apply {
				addAction(Intent.ACTION_TIME_TICK)
				addAction(Intent.ACTION_BATTERY_CHANGED)
			},
			ContextCompat.RECEIVER_EXPORTED,
		)
		updateCutoutInsets(ViewCompat.getRootWindowInsets(this))
	}

	override fun onDetachedFromWindow() {
		super.onDetachedFromWindow()
		context.unregisterReceiver(systemStateReceiver)
	}

	override fun drawableStateChanged() {
		currentTextColor = colorText.getColorForState(drawableState, colorText.defaultColor)
		currentBackgroundColor = colorBackground.getColorForState(drawableState, colorBackground.defaultColor)
		currentOutlineColor = ColorUtils.setAlphaComponent(currentBackgroundColor, Color.alpha(currentTextColor))
		super.drawableStateChanged()
	}

	fun applyColorScheme(isBlackOnWhite: Boolean) {
		val isDarkTheme = resources.isNightMode
		colorText = (context.getThemeColorStateList(
			if (isBlackOnWhite != isDarkTheme) materialR.attr.colorOnSurface else materialR.attr.colorOnSurfaceInverse,
		) ?: ColorStateList.valueOf(if (isBlackOnWhite) Color.BLACK else Color.WHITE)).withAlpha(ALPHA_TEXT)
		colorBackground = (context.getThemeColorStateList(
			if (isBlackOnWhite != isDarkTheme) materialR.attr.colorSurface else materialR.attr.colorSurfaceInverse,
		) ?: ColorStateList.valueOf(if (isBlackOnWhite) Color.WHITE else Color.BLACK)).withAlpha(ALPHA_BG)
		drawableStateChanged()
	}

	@SuppressLint("StringFormatMatches")
	fun update(state: ReaderUiState?) {
		if (state != null) {
			val remainingPages = (state.totalPages - state.currentPage).coerceAtLeast(1)
			val estMinutes = kotlin.math.ceil(remainingPages / 4.0).toInt().coerceAtLeast(1)
			etaText = "${estMinutes}m"
			text = context.getString(
				R.string.reader_info_pattern,
				state.chapterNumber,
				state.chaptersTotal,
				state.currentPage + 1,
				state.totalPages,
			) + if (state.percent in 0f..1f) {
				"     " + context.getString(R.string.percent_string_pattern, (state.percent * 100).format())
			} else {
				""
			}
		} else {
			text = ""
			etaText = ""
		}
		val newHeight = computeTextHeight()
		if (newHeight != prevTextHeight) {
			prevTextHeight = newHeight
			requestLayout()
		}
		invalidate()
	}

	private fun computeTextHeight(): Int {
		val str = (text + etaText + batteryText + timeText).ifEmpty { "0" }
		paint.getTextBounds(str, 0, str.length, textBounds)
		return textBounds.height()
	}

	private fun updateCutoutInsets(insetsCompat: WindowInsetsCompat?) {
		insetLeft = insetLeftFallback
		insetRight = insetRightFallback
		insetTop = insetTopFallback
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && insetsCompat != null) {
			val nativeInsets = insetsCompat.toWindowInsets()
			nativeInsets?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.let { corner ->
				insetLeft += corner.radius
			}
			nativeInsets?.getRoundedCorner(RoundedCorner.POSITION_TOP_RIGHT)?.let { corner ->
				insetRight += corner.radius
			}
		} else {
			insetLeft += insetCornerFallback
			insetRight += insetCornerFallback
		}
		insetsCompat?.displayCutout?.let { cutout ->
			for (rect in cutout.boundingRects) {
				if (rect.left <= paddingLeft) {
					insetLeft += rect.width()
				}
				if (rect.right >= width - paddingRight) {
					insetRight += rect.width()
				}
			}
		}
	}

	private fun Canvas.drawTextOutline(text: String, x: Float, y: Float) {
		paint.color = currentOutlineColor
		paint.style = Paint.Style.STROKE
		drawText(text, x, y, paint)
		paint.color = currentTextColor
		paint.style = Paint.Style.FILL
		drawText(text, x, y, paint)
	}

	private fun drawHorizontalBattery(
		canvas: Canvas,
		rightX: Float,
		centerY: Float,
		glyphHeight: Float,
	): Float {
		val bodyWidth = glyphHeight * 1.72f
		val nubGap = glyphHeight * 0.08f
		val nubWidth = glyphHeight * 0.16f
		val nubHeight = glyphHeight * 0.44f
		val totalWidth = bodyWidth + nubGap + nubWidth
		val stroke = (glyphHeight * 0.11f).coerceAtLeast(1.4f)
		val cornerR = glyphHeight * 0.28f

		val left = rightX - totalWidth
		val top = centerY - glyphHeight / 2f
		val bottom = centerY + glyphHeight / 2f
		batteryBodyRect.set(
			left + stroke / 2f,
			top + stroke / 2f,
			left + bodyWidth - stroke / 2f,
			bottom - stroke / 2f,
		)
		batteryNubRect.set(
			left + bodyWidth + nubGap,
			centerY - nubHeight / 2f,
			rightX,
			centerY + nubHeight / 2f,
		)

		if (!drawBackground) {
			batteryPaint.color = currentOutlineColor
			batteryPaint.style = Paint.Style.STROKE
			batteryPaint.strokeWidth = stroke + paint.strokeWidth * 1.2f
			canvas.drawRoundRect(batteryBodyRect, cornerR, cornerR, batteryPaint)
			batteryPaint.style = Paint.Style.FILL
			canvas.drawRoundRect(
				batteryNubRect.left - paint.strokeWidth * 0.4f,
				batteryNubRect.top - paint.strokeWidth * 0.4f,
				batteryNubRect.right + paint.strokeWidth * 0.4f,
				batteryNubRect.bottom + paint.strokeWidth * 0.4f,
				nubWidth,
				nubWidth,
				batteryPaint,
			)
		}

		// Outer capsule stroke
		batteryPaint.color = currentTextColor
		batteryPaint.style = Paint.Style.STROKE
		batteryPaint.strokeWidth = stroke
		canvas.drawRoundRect(batteryBodyRect, cornerR, cornerR, batteryPaint)

		// Positive terminal nub on right
		batteryPaint.style = Paint.Style.FILL
		canvas.drawRoundRect(batteryNubRect, nubWidth * 0.8f, nubWidth * 0.8f, batteryPaint)

		// Dynamic fill proportional to remaining battery percentage
		val fillFrac = batteryLevel.coerceIn(0, 100) / 100f
		val inset = stroke * 1.45f
		val innerLeft = left + inset
		val innerTop = top + inset
		val innerRightMax = left + bodyWidth - inset
		val innerBottom = bottom - inset
		val innerWidthMax = (innerRightMax - innerLeft).coerceAtLeast(0f)
		if (fillFrac > 0f && innerWidthMax > 0f) {
			val fillW = (innerWidthMax * fillFrac).coerceAtLeast((innerBottom - innerTop) * 0.35f).coerceAtMost(innerWidthMax)
			batteryFillRect.set(innerLeft, innerTop, innerLeft + fillW, innerBottom)
			val innerR = (cornerR - stroke * 0.7f).coerceAtLeast(1.5f)
			batteryPaint.color = currentTextColor
			batteryPaint.style = Paint.Style.FILL
			canvas.drawRoundRect(batteryFillRect, innerR, innerR, batteryPaint)
		}

		// Charging bolt glyph when plugged in
		if (isBatteryCharging) {
			val cx = left + bodyWidth / 2f
			val bh = glyphHeight * 0.56f
			val bw = glyphHeight * 0.34f
			boltPath.reset()
			boltPath.moveTo(cx + bw * 0.10f, centerY - bh * 0.50f)
			boltPath.lineTo(cx - bw * 0.45f, centerY + bh * 0.06f)
			boltPath.lineTo(cx - bw * 0.02f, centerY + bh * 0.06f)
			boltPath.lineTo(cx - bw * 0.14f, centerY + bh * 0.50f)
			boltPath.lineTo(cx + bw * 0.45f, centerY - bh * 0.06f)
			boltPath.lineTo(cx + bw * 0.02f, centerY - bh * 0.06f)
			boltPath.close()
			batteryPaint.color = currentOutlineColor
			batteryPaint.style = Paint.Style.STROKE
			batteryPaint.strokeWidth = stroke * 0.85f
			canvas.drawPath(boltPath, batteryPaint)
			batteryPaint.color = if (fillFrac > 0.5f) currentBackgroundColor else currentTextColor
			batteryPaint.style = Paint.Style.FILL
			canvas.drawPath(boltPath, batteryPaint)
		}

		return totalWidth
	}

	private inner class SystemStateReceiver : BroadcastReceiver() {

		override fun onReceive(context: Context, intent: Intent) {
			val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
			val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
			if (level != -1 && scale > 0) {
				val pct = (level * 100 / scale).coerceIn(0, 100)
				batteryLevel = pct
				batteryText = context.getString(R.string.percent_string_pattern, pct.toString())
			}
			val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
			isBatteryCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL

			timeText = timeFormat.format(LocalTime.now())
			if (isTimeVisible) {
				invalidate()
			}
		}
	}

	@SuppressLint("DiscouragedApi")
	private fun getSystemUiDimensionOffset(name: String, fallback: Int = 0): Int = runCatching {
		val manager = context.packageManager
		val resources = manager.getResourcesForApplication("com.android.systemui")
		val resId = resources.getIdentifier(name, "dimen", "com.android.systemui")
		resources.getDimensionPixelOffset(resId)
	}.onFailure {
		it.printStackTraceDebug()
	}.getOrDefault(fallback)
}
