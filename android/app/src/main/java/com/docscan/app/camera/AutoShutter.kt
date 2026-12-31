package com.docscan.app.camera

import com.docscan.app.image.PageSearch
import com.docscan.app.image.Quad
import com.docscan.app.image.Sharpness
import com.docscan.app.ui.ScanMode
import kotlin.math.max
import kotlin.math.min

/**
 * When auto-capture presses the shutter. It is told what each live frame shows ([frame]) and what the
 * person and the screen do (the other functions). No camera and no screen here, so it is tested on its own.
 *
 * A page is shot once: the next shot waits for another page (its small picture, [signatures], differs
 * from the kept one) or for no page in view for [PAGE_AWAY_MS]. A book with page turns waits for motion,
 * then stillness, then another spread.
 *
 * [waitSharp]: shoot only a sharp frame. [bookTurn]: Book mode takes the next spread after a page turn.
 */
class AutoShutter(private val waitSharp: Boolean, private val bookTurn: Boolean) {
    /**
     * One live frame. [held]: the outline is the previous frame's, not a new look. [motion]: mean grey change
     * since the frame before. [signs]: [signatures] of the page, null without an outline. [focused]: focus has
     * finished, or had long enough.
     */
    class Seen(
        val quad: Quad?, val held: Boolean, val sharp: Double, val motion: Double, val signs: List<IntArray>?,
        val mode: ScanMode, val time: Long, val focused: Boolean,
    )

    enum class Hint { SEARCHING, HOLD_STEADY, NEXT_PAGE }

    /** [level]: the steadiness meter, 0 to 5. [difference]: from the kept page, for tuning [Sharpness.PAGE_CHANGED]. */
    class Out(val fire: Boolean, val level: Int, val hint: Hint, val difference: Double? = null)

    private class Memory(val kept: IntArray?, val adopt: Boolean, val spread: IntArray?, val motionSeen: Boolean)

    private var auto = false
    private var mode: ScanMode? = null
    /** Frames in a row with the outline in place. The focus follows it too. */
    var stable = 0
        private set
    private var still = 0
    private var lost = 0
    private var lostSince: Long? = null
    private var last: Quad? = null
    /** Sharpness of the scene: the best recent Laplacian variance, decaying so a new scene takes over. */
    private var best = 0.0
    private var signs: List<IntArray>? = null
    /** The page last shot. */
    private var kept: IntArray? = null
    /** A page was shot without an outline: the next one that settles is taken for it. */
    private var adopt = false
    /** The spread last shot, and whether something moved since: Book mode's page turns. */
    private var spread: IntArray? = null
    private var motionSeen = false
    /** What was remembered before the last shot, until that shot is kept or dropped. */
    private var before: Memory? = null

    /** Book mode has a spread and waits for the page to be turned. */
    val waitingForTurn: Boolean get() = bookTurn && mode == ScanMode.BOOK && spread != null

    fun autoChanged(on: Boolean) {
        if (on == auto) return
        auto = on
        settleAgain()
    }

    fun modeChanged(to: ScanMode) {
        if (to == mode) return
        if (mode != null) { spread = null; motionSeen = false; best = 0.0 }
        mode = to
        settleAgain()
    }

    /** The camera is looked at again, after a shot, a sheet or another app. */
    fun resumed() {
        settleAgain()
        signs = null
    }

    /** A shot was taken, by hand or by itself: its page is not shot again. */
    fun shotTaken() {
        before = Memory(kept, adopt, spread, motionSeen)
        kept = signs?.first()
        adopt = kept == null
        if (mode == ScanMode.BOOK) spread = kept
        motionSeen = false
        settleAgain()
    }

    /** A kept page was taken out to be shot again: the page in view counts as new. */
    fun forget() {
        kept = null; adopt = false; spread = null; before = null
        settleAgain()
    }

    /** The last shot's page stays: nothing to go back to. */
    fun shotKept() { before = null }

    /** The last shot came to nothing (Retake, Discard, a camera error): its page may be shot again. */
    fun shotDropped() {
        val old = before ?: return
        before = null
        kept = old.kept; adopt = old.adopt; spread = old.spread; motionSeen = old.motionSeen
        settleAgain()
    }

    private fun settleAgain() {
        stable = 0; still = 0; lost = 0; lostSince = null
    }

    fun frame(f: Seen): Out {
        // Looked at before the mode was changed.
        if (f.mode != mode) return Out(false, 0, Hint.SEARCHING)
        still = if (f.motion < STILL_DIFF) still + 1 else 0
        if (f.motion > MOTION_DIFF) motionSeen = true
        signs = f.signs
        val q = f.quad
        if (q == null) {
            stable = 0
            if (++lost >= 2) motionSeen = true
            if (lost >= 3) best = 0.0
            val since = lostSince ?: f.time.also { lostSince = it }
            if (f.time - since >= PAGE_AWAY_MS) { kept = null; adopt = false }
            last = null
            return Out(false, 0, Hint.SEARCHING)
        }
        lost = 0; lostSince = null
        val prev = last
        last = q
        // A held outline is not a new look, so it does not count towards auto-capture.
        stable = if (prev != null && PageSearch.drift(q, prev) < 0.03f) stable + (if (f.held) 0 else 1) else 0
        // Sharpness against this scene's recent best, so it compares across phones and pages.
        best = if (prev == null || PageSearch.drift(q, prev) > 0.10f) f.sharp else max(f.sharp, best * BEST_DECAY)
        val ratio = if (best > 0) f.sharp / best else 0.0
        val sharpOk = !waitSharp || ratio >= SHARP_ENOUGH

        val now = f.signs
        if (adopt && now != null && stable >= STABLE_FRAMES) { kept = now.first(); adopt = false }
        val turning = waitingForTurn
        val shot = kept
        // The outline may give the corners from another one on: the nearest of the four counts.
        val difference = if (shot == null) null else now?.minOf { Sharpness.meanAbsDiff(shot, it) }
        val same = !turning && (adopt || shot != null && (difference == null || difference <= Sharpness.PAGE_CHANGED))
        // Another sheet where the last one lay: the outline never moved, so wait for the hand to be gone.
        val needStill = !turning && shot != null
        val ready = if (turning) {
            now != null && motionSeen && still >= STILL_FRAMES && Sharpness.pageChanged(spread, now.first())
        } else !same && (!needStill || still >= STILL_FRAMES)

        val stableLevel = min(5, stable * 5 / STABLE_FRAMES)
        val sharpLevel = if (waitSharp) ((ratio - 0.4) / 0.4 * 5).toInt().coerceIn(0, 5) else 5
        val stillLevel = if (needStill) min(5, still * 5 / STILL_FRAMES) else 5
        return Out(
            fire = auto && f.mode != ScanMode.LONG && f.mode != ScanMode.QR && ready && stable >= STABLE_FRAMES && sharpOk && f.focused,
            level = if (same) 0 else minOf(stableLevel, sharpLevel, stillLevel),
            hint = if (same) Hint.NEXT_PAGE else Hint.HOLD_STEADY,
            difference = difference,
        )
    }

    companion object {
        /** Frames of a still outline before auto-capture (the model runs a few frames a second). */
        const val STABLE_FRAMES = 4
        /** No page in view this long: whatever comes next is a new page. */
        const val PAGE_AWAY_MS = 1500L
        /** Per-frame decay of the scene's best sharpness (about half in 1.5 s at 15 frames a second). */
        private const val BEST_DECAY = 0.97
        /** Auto-capture with "wait for sharp": this share of the scene's best sharpness, or more. */
        private const val SHARP_ENOUGH = 0.8
        /** Mean grey change between frames: above this something moved (a page turning). */
        private const val MOTION_DIFF = 16.0
        /** Below this the picture is still; [STILL_FRAMES] such frames in a row before a new page is shot. */
        private const val STILL_DIFF = 7.0
        const val STILL_FRAMES = 4

        /**
         * The page's small picture ([Sharpness.pageSignature]) read from each of its four corners in turn.
         * The first is the one remembered; a later look is compared with it all four ways.
         */
        fun signatures(luma: IntArray, w: Int, h: Int, quad: Quad): List<IntArray> = List(4) { from ->
            Sharpness.pageSignature(luma, w, h, Quad(FloatArray(8) { quad.c[(it + from * 2) % 8] }))
        }
    }
}
