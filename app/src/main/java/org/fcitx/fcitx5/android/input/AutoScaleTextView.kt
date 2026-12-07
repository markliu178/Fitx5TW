/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2023 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.input

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.util.AttributeSet
import android.view.Gravity
import android.widget.TextView
import androidx.core.graphics.withSave
import org.fcitx.fcitx5.android.input.font.FontProviders
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import android.graphics.Typeface
import android.text.Spanned
import android.text.TextPaint
import android.text.style.CharacterStyle

private inline fun forEachTextRun(
    text: CharSequence,
    paint: TextPaint,
    block: (plainText: String, start: Int, end: Int, runPaint: TextPaint) -> Unit,
) {
    val plainText = text.toString()
    val spanned = text as? Spanned
    if (spanned == null) {
        block(plainText, 0, plainText.length, paint)
        return
    }

    var start = 0
    while (start < plainText.length) {
        val end = spanned.nextSpanTransition(start, plainText.length, CharacterStyle::class.java)
        val runPaint = TextPaint(paint)
        spanned.getSpans(start, end, CharacterStyle::class.java).forEach {
            it.updateDrawState(runPaint)
        }
        block(plainText, start, end, runPaint)
        start = end
    }
}

@SuppressLint("AppCompatCustomView")
class AutoScaleTextView @JvmOverloads constructor(
    context: Context?,
    attributeSet: AttributeSet? = null
) : TextView(context, attributeSet) {

    enum class Mode {
        /**
         * do not scale or ellipse text, overflow when cannot fit width
         */
        None,

        /**
         * only scale in X axis, makes text looks "condensed" or "slim"
         */
        Horizontal,

        /**
         * scale both in X and Y axis, align center vertically
         */
        Proportional
    }

    var scaleMode = Mode.None

    /**
     * 是否按 `\n` 分行绘制。
     *
     * 默认关闭，保持按键等单行文字的全部既有行为不变。候选项注释可能带换行，
     * 打开后按行测量/绘制，宽取最长行、高为行高之和，再按 [scaleMode] 缩放。
     */
    var multiLineText: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            needsMeasureText = true
            needsCalculateTransform = true
            requestLayout()
            invalidate()
        }

    // Keep a cached copy of the source text so that drawTextWithSpans can read
    // CharacterStyle spans without re-allocating a String on every draw.
    private var text: CharSequence = ""
    private var plainText: String = ""

    private var needsMeasureText = true
    private val fontMetrics = Paint.FontMetrics()
    private val textBounds = Rect()

    private var needsCalculateTransform = true
    private var baselineX = 0.0f
    private var baselineY = 0.0f
    private var textScaleX = 1.0f
    private var textScaleY = 1.0f

    companion object {
        val fontTypefaceMap: MutableMap<String, Typeface?>
            get() = FontProviders.fontTypefaceMap

        /**
         * Measure the horizontal width using the same CharacterStyle runs as drawing.
         * Single-code-point text keeps the existing ink-bounds behavior; longer text uses
         * the sum of each run's advance so metric-affecting spans are accounted for.
         */
        internal fun measureTextWidth(text: CharSequence, paint: TextPaint): Int {
            val plainText = text.toString()
            if (Character.codePointCount(plainText, 0, plainText.length) == 1) {
                val bounds = Rect()
                forEachTextRun(text, paint) { runText, start, end, runPaint ->
                    runPaint.getTextBounds(runText, start, end, bounds)
                }
                return bounds.width()
            }

            // 多行时宽度取最长的一行；没有换行时与旧的整段求和完全一致。
            var widest = 0.0f
            var current = 0.0f
            forEachTextRun(text, paint) { runText, start, end, runPaint ->
                var segment = start
                for (i in start until end) {
                    if (runText[i] == '\n') {
                        current += runPaint.measureText(runText, segment, i)
                        if (current > widest) widest = current
                        current = 0.0f
                        segment = i + 1
                    }
                }
                current += runPaint.measureText(runText, segment, end)
            }
            if (current > widest) widest = current
            return ceil(widest).toInt()
        }
    }

    fun setFontTypeFace(key: String) {
        fontTypeFaceKey = key
        setTypeface(FontProviders.resolveTypeface(key, typeface))
    }

    /**
     * Internal property for BaseKeyboard to set font key without immediately applying font.
     * Font will be applied in batch by BaseKeyboard.reloadLayout().
     */
    internal var fontKey: String
        get() = fontTypeFaceKey
        set(value) { fontTypeFaceKey = value }

    private var fontTypeFaceKey: String = "font"

    init {
        // Defer font setup to parent view (BaseKeyboard.reloadLayout()) for better performance
        // Font will be set in batch when keyboard layout is loaded/reloaded
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
    }

    override fun setTextSize(unit: Int, size: Float) {
        super.setTextSize(unit, size)
        needsMeasureText = true
        needsCalculateTransform = true
    }

    override fun setTypeface(tf: Typeface?) {
        val previous = typeface
        super.setTypeface(tf)
        if (typeface !== previous) {
            // TextView's Layout does not own this view's measured bounds or transform.
            needsMeasureText = true
            needsCalculateTransform = true
            requestLayout()
            invalidate()
        }
    }

    override fun setText(charSequence: CharSequence?, bufferType: BufferType) {
        // setText can be called from the super constructor; guard against the
        // shadowed `text` field not yet being initialized by comparing safely.
        if (charSequence == null || charSequence != text) {
            needsMeasureText = true
            needsCalculateTransform = true
            text = charSequence ?: ""
            plainText = text.toString()
            requestLayout()
            invalidate()
        }
    }

    override fun getText(): CharSequence {
        return text
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val widthMode = MeasureSpec.getMode(widthMeasureSpec)
        val widthSize = MeasureSpec.getSize(widthMeasureSpec)
        val heightMode = MeasureSpec.getMode(heightMeasureSpec)
        val heightSize = MeasureSpec.getSize(heightMeasureSpec)
        val bounds = measureTextBounds()
        val width = bounds.width() + paddingLeft + paddingRight
        // 单码点时 textBounds 是字形墨迹。部分字体（尤其是自定义字体）的 fontMetrics
        // 下伸量小于实际墨迹，只按 metrics 定高会把 g、j 等下伸部裁掉，因此取两者的并集。
        val verticalTop =
            if (bounds.isEmpty) fontMetrics.top else min(fontMetrics.top, bounds.top.toFloat())
        val verticalBottom = if (bounds.isEmpty) fontMetrics.bottom
        else max(fontMetrics.bottom, bounds.bottom.toFloat())
        val height =
            ceil(verticalBottom - verticalTop + paddingTop + paddingBottom).toInt()
        val maxHeight = if (maxHeight >= 0) maxHeight else Int.MAX_VALUE
        val maxWidth = if (maxWidth >= 0) maxWidth else Int.MAX_VALUE
        setMeasuredDimension(
            measure(widthMode, widthSize, min(max(width, minimumWidth), maxWidth)),
            measure(heightMode, heightSize, min(max(height, minimumHeight), maxHeight))
        )
    }

    private fun measure(specMode: Int, specSize: Int, calculatedSize: Int): Int = when (specMode) {
        MeasureSpec.EXACTLY -> specSize
        MeasureSpec.AT_MOST -> min(calculatedSize, specSize)
        else -> calculatedSize
    }

    private fun measureTextBounds(): Rect {
        if (needsMeasureText) {
            val paint = paint
            paint.getFontMetrics(fontMetrics)
            val codePointCount = Character.codePointCount(plainText, 0, plainText.length)
            val lineCount = if (multiLineText) plainText.count { it == '\n' } + 1 else 1
            if (codePointCount == 1 && lineCount == 1) {
                // Keep actual ink bounds for one code point, applying any spans first.
                forEachTextRun(text, paint) { runText, start, end, runPaint ->
                    runPaint.getTextBounds(runText, start, end, textBounds)
                }
            } else {
                val lineHeight = paint.fontSpacing
                textBounds.set(
                    /* left = */ 0,
                    /* top = */ floor(fontMetrics.top).toInt(),
                    /* right = */ measureTextWidth(text, paint),
                    /* bottom = */ ceil(lineHeight * (lineCount - 1) + fontMetrics.bottom).toInt()
                )
            }
            needsMeasureText = false
        }
        return textBounds
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        if (needsCalculateTransform || changed) {
            calculateTransform(right - left, bottom - top)
            needsCalculateTransform = false
        }
    }

    private fun calculateTransform(viewWidth: Int, viewHeight: Int) {
        val contentWidth: Int = viewWidth - paddingLeft - paddingRight
        val contentHeight: Int = viewHeight - paddingTop - paddingBottom
        measureTextBounds()
        val textLeft: Float = textBounds.left.toFloat()
        val textWidth: Float = textBounds.width().toFloat()
        // 与 onMeasure 保持一致：把墨迹范围并入 metrics 范围，否则下伸部会落在
        // 视图边界之外被 canvas 裁掉。
        val textTop: Float =
            if (textBounds.isEmpty) fontMetrics.top else min(fontMetrics.top, textBounds.top.toFloat())
        val textBottom: Float =
            if (textBounds.isEmpty) fontMetrics.bottom
            else max(fontMetrics.bottom, textBounds.bottom.toFloat())
        val textHeight: Float = textBottom - textTop

        val widthScaleLimit = if (textWidth > 0f && contentWidth > 0) {
            contentWidth / textWidth
        } else {
            1.0f
        }
        val heightScaleLimit = if (textHeight > 0f && contentHeight > 0) {
            contentHeight / textHeight
        } else {
            1.0f
        }
        val shouldScaleByWidth = textWidth > contentWidth
        val shouldScaleByHeight = textHeight > contentHeight

        if (shouldScaleByWidth || (scaleMode == Mode.Proportional && shouldScaleByHeight)) {
            when (scaleMode) {
                Mode.None -> {
                    textScaleX = 1.0f
                    textScaleY = 1.0f
                }
                Mode.Horizontal -> {
                    textScaleX = widthScaleLimit
                    textScaleY = 1.0f
                }
                Mode.Proportional -> {
                    val textScale = min(1.0f, min(widthScaleLimit, heightScaleLimit))
                    textScaleX = textScale
                    textScaleY = textScale
                }
            }
        } else {
            textScaleX = 1.0f
            textScaleY = 1.0f
        }
        baselineX = calculateBaselineX(paddingLeft, contentWidth, textLeft, textWidth, textScaleX)
        baselineY = calculateBaselineY(paddingTop, contentHeight, textTop, textHeight, textScaleY)
    }

    private fun calculateBaselineX(
        contentLeft: Int,
        contentWidth: Int,
        textLeft: Float,
        textWidth: Float,
        scaleX: Float
    ): Float {
        val scaledTextLeft = textLeft * scaleX
        val scaledTextWidth = textWidth * scaleX
        val horizontalGravity =
            Gravity.getAbsoluteGravity(gravity, layoutDirection) and Gravity.HORIZONTAL_GRAVITY_MASK
        val targetLeft: Float = @SuppressLint("RtlHardcoded") when (horizontalGravity) {
            Gravity.LEFT -> contentLeft.toFloat()
            Gravity.RIGHT -> contentLeft + contentWidth - scaledTextWidth
            else -> contentLeft + (contentWidth - scaledTextWidth) / 2.0f
        }
        return targetLeft - scaledTextLeft
    }

    private fun calculateBaselineY(
        contentTop: Int,
        contentHeight: Int,
        textTop: Float,
        textHeight: Float,
        scaleY: Float
    ): Float {
        val scaledTextTop = textTop * scaleY
        val scaledTextHeight = textHeight * scaleY
        val verticalGravity = gravity and Gravity.VERTICAL_GRAVITY_MASK
        val targetTop: Float = when (verticalGravity) {
            Gravity.TOP -> contentTop.toFloat()
            Gravity.BOTTOM -> contentTop + contentHeight - scaledTextHeight
            else -> contentTop + (contentHeight - scaledTextHeight) / 2.0f
        }
        return targetTop - scaledTextTop
    }

    override fun onDraw(canvas: Canvas) {
        if (needsCalculateTransform) {
            calculateTransform(width, height)
            needsCalculateTransform = false
        }
        val paint = paint
        paint.color = currentTextColor
        canvas.withSave {
            translate(scrollX.toFloat(), scrollY.toFloat())
            translate(baselineX, baselineY)
            scale(textScaleX, textScaleY)
            drawTextWithSpans(canvas, paint)
        }
    }

    private fun drawTextWithSpans(canvas: Canvas, paint: TextPaint) {
        if (!multiLineText || plainText.indexOf('\n') < 0) {
            var x = 0f
            forEachTextRun(text, paint) { runText, start, end, runPaint ->
                canvas.drawText(runText, start, end, x, 0f, runPaint)
                x += runPaint.measureText(runText, start, end)
            }
            return
        }
        val lineHeight = paint.fontSpacing
        var lineStart = 0
        var lineIndex = 0
        while (true) {
            val newline = plainText.indexOf('\n', lineStart)
            val lineEnd = if (newline < 0) plainText.length else newline
            drawTextLine(canvas, paint, lineStart, lineEnd, lineIndex * lineHeight)
            if (newline < 0) break
            lineStart = newline + 1
            lineIndex++
        }
    }

    /** 绘制 [start, end) 这一行；保留逐 span 的字体/字号/颜色。 */
    private fun drawTextLine(
        canvas: Canvas,
        paint: TextPaint,
        start: Int,
        end: Int,
        y: Float
    ) {
        if (start >= end) return
        val spanned = text as? Spanned
        if (spanned == null) {
            canvas.drawText(plainText, start, end, 0f, y, paint)
            return
        }
        var x = 0f
        var position = start
        while (position < end) {
            val next = spanned.nextSpanTransition(position, end, CharacterStyle::class.java)
            val runPaint = TextPaint(paint)
            spanned.getSpans(position, next, CharacterStyle::class.java).forEach {
                it.updateDrawState(runPaint)
            }
            canvas.drawText(plainText, position, next, x, y, runPaint)
            x += runPaint.measureText(plainText, position, next)
            position = next
        }
    }

    override fun getBaseline(): Int {
        return paddingTop + baselineY.roundToInt()
    }
}
