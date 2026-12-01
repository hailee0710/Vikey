package app.vikey.ime

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.OverScroller
import androidx.core.content.ContextCompat
import app.vikey.R
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * The clipboard layer: the texts the keyboard has seen on the system clipboard, newest first. Tap an item to type it,
 * long-press to delete it, ABC returns to the letters. A bar on top with ABC and "Clear" mirrors the emoji keyboard.
 */
class ClipboardKeyboardView(ctx: Context) : View(ctx) {
    interface Listener {
        fun clipboardInsert(text: String)
        fun clipboardDeleteAll()
        fun clipboardClose()
    }
    var listener: Listener? = null
    var haptics = false
    var feedback: KeyHaptics? = null
    var palette: Palette = Palette.light
        set(v) { if (field !== v) { field = v; invalidate() } }

    companion object { private const val MARGIN = 8f }

    private var items: List<String> = emptyList()
    private val d = resources.displayMetrics.density
    private val prefs get() = Settings.prefs(context)
    private val vietnameseUI = android.content.res.Resources.getSystem().configuration.locales[0].language == "vi"

    private class Cell(val text: String, val rect: RectF, val lines: List<String>)
    private var cells: List<Cell> = emptyList()
    private val topBar = RectF()
    private val emptyRect = RectF()
    private var listTop = 0f
    private var scrollY = 0f
    private var contentH = 0f

    private val scroller = OverScroller(ctx)
    private var downX = 0f; private var downY = 0f; private var lastY = 0f; private var dragging = false
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
    private val handler = Handler(Looper.getMainLooper())
    private var longPress: Runnable? = null
    private var pressed: Cell? = null

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.LEFT }
    private val tmp = RectF()

    private val fg get() = palette.fg
    private val secondary get() = palette.secondary
    private val keyColor get() = palette.key

    /** Re-reads the history (the IME calls this whenever the clipboard layer opens). */
    fun load() {
        items = ClipboardHistory.load(prefs)
        scrollY = 0f; scroller.forceFinished(true)
        layoutCells()
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { layoutCells() }

    private fun layoutCells() {
        val W = width.toFloat(); val M = MARGIN * d
        if (W <= 0) return
        val barH = 44 * d
        topBar.set(0f, 0f, W, barH)
        listTop = barH + M + 16 * d   // room for the CLIPBOARD title above the items
        val list = ArrayList<Cell>()
        var y = listTop
        val left = M; val right = W - M; val w = right - left
        for (s in items) {
            val lines = wrapLines(s, w - 20 * d)
            val h = max(44 * d, lines.size * 20 * d + 20 * d)
            list.add(Cell(s, RectF(left, y, right, y + h), lines))
            y += h + 6 * d
        }
        cells = list
        contentH = if (items.isEmpty()) 0f else y + M
        emptyRect.set(left, listTop, right, listTop + 44 * d)
        scrollY = scrollY.coerceIn(0f, maxScroll())
        invalidate()
    }

    private fun wrapLines(s: String, w: Float): List<String> {
        text.typeface = Typeface.DEFAULT; text.textSize = 16 * d
        val out = ArrayList<String>()
        for (raw in s.split('\n')) {
            if (raw.isEmpty()) { out.add(""); continue }
            var line = ""
            for (word in raw.split(' ')) {
                val t = if (line.isEmpty()) word else "$line $word"
                if (text.measureText(t) <= w) line = t
                else { if (line.isNotEmpty()) out.add(line); line = word }
                while (text.measureText(line) > w && line.length > 1) {
                    var n = line.length - 1
                    while (n > 1 && text.measureText(line.substring(0, n)) > w) n--
                    out.add(line.substring(0, n)); line = line.substring(n)
                }
            }
            out.add(line)
            if (out.size > 6) break
        }
        return if (out.size > 6) out.subList(0, 6) else out
    }

    private fun maxScroll() = max(0f, contentH - height)

    override fun onDraw(c: Canvas) {
        val W = width.toFloat(); val M = MARGIN * d
        // top bar: ABC on the left, Clear on the right
        text.color = fg; text.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); text.textSize = 16 * d
        text.textAlign = Paint.Align.LEFT
        c.drawText("ABC", M / 2 + 8 * d, topBar.centerY() - (text.descent() + text.ascent()) / 2, text)
        if (items.isNotEmpty()) {
            val clear = if (vietnameseUI) "Xoá hết" else "Clear"
            text.textAlign = Paint.Align.RIGHT
            c.drawText(clear, W - M / 2 - 8 * d, topBar.centerY() - (text.descent() + text.ascent()) / 2, text)
        }
        text.textAlign = Paint.Align.LEFT
        // the title, like the emoji categories
        text.color = secondary; text.typeface = Typeface.DEFAULT; text.textSize = 12 * d
        val title = if (vietnameseUI) "BỘ NHỚ TẠM" else "CLIPBOARD"
        c.drawText(title, M * 2, topBar.bottom + M + 12 * d, text)

        if (items.isEmpty()) {
            text.color = secondary; text.typeface = Typeface.DEFAULT; text.textSize = 15 * d
            text.textAlign = Paint.Align.CENTER
            val msg = if (vietnameseUI) "Sao chép văn bản để nó hiện ở đây" else "Copy some text to see it here"
            c.drawText(msg, W / 2, emptyRect.top + 30 * d, text)
            text.textAlign = Paint.Align.LEFT
            return
        }

        c.save(); c.clipRect(0f, listTop, W, height.toFloat())
        text.typeface = Typeface.DEFAULT; text.textSize = 16 * d
        for (cell in cells) {
            val r = RectF(cell.rect); r.offset(0f, -scrollY)
            if (r.bottom < listTop || r.top > height) continue
            if (pressed === cell) { fill.color = palette.pressed; c.drawRoundRect(r, 10 * d, 10 * d, fill) }
            else { fill.color = keyColor; c.drawRoundRect(r, 10 * d, 10 * d, fill) }
            if (palette.border != Color.TRANSPARENT) {
                val s = Paint(fill).apply { style = Paint.Style.STROKE; strokeWidth = d; color = palette.border }
                c.drawRoundRect(r, 10 * d, 10 * d, s)
            }
            text.color = fg
            var ty = r.top + 14 * d
            for (line in cell.lines) {
                c.drawText(line, r.left + 10 * d, ty - text.ascent(), text)
                ty += 20 * d
            }
        }
        c.restore()
    }

    private fun cellAt(x: Float, y: Float): Cell? = cells.firstOrNull { val r = RectF(it.rect); r.offset(0f, -scrollY); r.contains(x, y) }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val x = e.x; val y = e.y
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                scroller.forceFinished(true)
                downX = x; downY = y; lastY = y; dragging = false
                if (topBar.contains(x, y)) {
                    val W = width.toFloat(); val M = MARGIN * d
                    if (x < M / 2 + 50 * d) { listener?.clipboardClose(); return true }
                    if (items.isNotEmpty() && x > W / 2) { if (haptics) feedback?.tick(this); listener?.clipboardDeleteAll(); return true }
                    return true
                }
                cellAt(x, y)?.let { cell ->
                    pressed = cell
                    val run = Runnable { pressed = null; ClipboardHistory.remove(prefs, cell.text); load(); if (haptics) feedback?.tick(this) }
                    longPress = run; handler.postDelayed(run, 500)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging && abs(y - downY) > slop) { dragging = true; cancelLong(); pressed = null }
                if (dragging) { scrollY = (scrollY - (y - lastY)).coerceIn(0f, maxScroll()); lastY = y }
            }
            MotionEvent.ACTION_UP -> {
                cancelLong()
                if (dragging) {
                    scroller.fling(0, scrollY.toInt(), 0, (-((y - lastY) * 20).toInt()).coerceIn(-4000, 4000), 0, 0, 0, maxScroll().toInt())
                    postInvalidateOnAnimation()
                } else pressed?.let { cell ->
                    if (haptics) feedback?.tick(this) else feedback?.click()
                    listener?.clipboardInsert(cell.text)
                }
                pressed = null; dragging = false
            }
            MotionEvent.ACTION_CANCEL -> { cancelLong(); pressed = null; dragging = false }
        }
        invalidate()
        return true
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) { scrollY = scroller.currY.toFloat().coerceIn(0f, maxScroll()); postInvalidateOnAnimation() }
    }

    private fun cancelLong() { longPress?.let { handler.removeCallbacks(it) }; longPress = null }
}
