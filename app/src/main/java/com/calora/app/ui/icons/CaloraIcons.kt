package com.calora.app.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Calora icon system.
 * Grid: 24 × 24, live area 3–21. One stroke weight (1.6), flat caps, mitred joins.
 * Shapes are built from straight lines and quarter arcs only, so every glyph
 * shares the same "ruled" geometry as the editorial grid of the UI.
 * Tint is applied by the Icon composable; the black here is a placeholder.
 */
object CaloraIcons {
    private const val W = 1.6f

    private fun icon(name: String, fillDot: (PathBuilder.() -> Unit)? = null, block: PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.Black), strokeLineWidth = W,
                strokeLineCap = StrokeCap.Butt, strokeLineJoin = StrokeJoin.Miter,
                pathBuilder = block,
            )
            if (fillDot != null) path(fill = SolidColor(Color.Black), pathBuilder = fillDot)
        }.build()

    private fun PathBuilder.circle(cx: Float, cy: Float, r: Float) {
        moveTo(cx - r, cy)
        arcTo(r, r, 0f, true, false, cx + r, cy)
        arcTo(r, r, 0f, true, false, cx - r, cy)
        close()
    }

    private fun PathBuilder.rect(l: Float, t: Float, r: Float, b: Float) {
        moveTo(l, t); lineTo(r, t); lineTo(r, b); lineTo(l, b); close()
    }

    // ── Navigation ──────────────────────────────────────────────
    /** Today: a horizon line with the sun half-risen. */
    val Today = icon("today") {
        moveTo(3f, 16f); lineTo(21f, 16f)
        moveTo(7f, 16f); arcTo(5f, 5f, 0f, false, true, 17f, 16f)
        moveTo(12f, 4f); lineTo(12f, 7f)
        moveTo(5.5f, 7.5f); lineTo(7.4f, 9.4f)
        moveTo(18.5f, 7.5f); lineTo(16.6f, 9.4f)
        moveTo(7f, 20f); lineTo(17f, 20f)
    }

    /** Diary: ruled page with a margin line. */
    val Diary = icon("diary") {
        rect(5f, 3.5f, 19f, 20.5f)
        moveTo(8.5f, 3.5f); lineTo(8.5f, 20.5f)
        moveTo(11f, 8f); lineTo(16.5f, 8f)
        moveTo(11f, 12f); lineTo(16.5f, 12f)
        moveTo(11f, 16f); lineTo(14.5f, 16f)
    }

    /** Scan: four corner brackets around a plate. */
    val Scan = icon("scan") {
        moveTo(3.5f, 8f); lineTo(3.5f, 3.5f); lineTo(8f, 3.5f)
        moveTo(16f, 3.5f); lineTo(20.5f, 3.5f); lineTo(20.5f, 8f)
        moveTo(20.5f, 16f); lineTo(20.5f, 20.5f); lineTo(16f, 20.5f)
        moveTo(8f, 20.5f); lineTo(3.5f, 20.5f); lineTo(3.5f, 16f)
        circle(12f, 12f, 4.5f)
    }

    /** Insights: three bars on a baseline with a trend tick. */
    val Insights = icon("insights") {
        moveTo(3f, 20.5f); lineTo(21f, 20.5f)
        moveTo(6.5f, 20.5f); lineTo(6.5f, 13f)
        moveTo(12f, 20.5f); lineTo(12f, 9f)
        moveTo(17.5f, 20.5f); lineTo(17.5f, 15f)
        moveTo(4f, 8f); lineTo(9f, 5f); lineTo(14f, 6.5f); lineTo(20f, 3.5f)
    }

    /** Profile: head + shoulders cut by a rule. */
    val Profile = icon("profile") {
        circle(12f, 8.5f, 4f)
        moveTo(4.5f, 20.5f); arcTo(7.5f, 7f, 0f, false, true, 19.5f, 20.5f)
    }

    // ── Actions ─────────────────────────────────────────────────
    val Plus = icon("plus") { moveTo(12f, 4f); lineTo(12f, 20f); moveTo(4f, 12f); lineTo(20f, 12f) }
    val Minus = icon("minus") { moveTo(5f, 12f); lineTo(19f, 12f) }
    val Close = icon("close") { moveTo(5.5f, 5.5f); lineTo(18.5f, 18.5f); moveTo(18.5f, 5.5f); lineTo(5.5f, 18.5f) }
    val Check = icon("check") { moveTo(4.5f, 12.5f); lineTo(9.5f, 17.5f); lineTo(19.5f, 6.5f) }
    val ChevronLeft = icon("chevron-left") { moveTo(15f, 5f); lineTo(8f, 12f); lineTo(15f, 19f) }
    val ChevronRight = icon("chevron-right") { moveTo(9f, 5f); lineTo(16f, 12f); lineTo(9f, 19f) }
    val ChevronUp = icon("chevron-up") { moveTo(5f, 15f); lineTo(12f, 8f); lineTo(19f, 15f) }
    val ChevronDown = icon("chevron-down") { moveTo(5f, 9f); lineTo(12f, 16f); lineTo(19f, 9f) }
    val ArrowRight = icon("arrow-right") { moveTo(4f, 12f); lineTo(20f, 12f); moveTo(14f, 6f); lineTo(20f, 12f); lineTo(14f, 18f) }
    val ArrowUpRight = icon("arrow-up-right") { moveTo(6f, 18f); lineTo(18f, 6f); moveTo(9f, 6f); lineTo(18f, 6f); lineTo(18f, 15f) }

    val Search = icon("search") { circle(10.5f, 10.5f, 6.5f); moveTo(15.2f, 15.2f); lineTo(20.5f, 20.5f) }

    /** Barcode: bars of three widths, framed by brackets. */
    val Barcode = icon("barcode") {
        moveTo(3.5f, 7f); lineTo(3.5f, 4f); lineTo(6.5f, 4f)
        moveTo(17.5f, 4f); lineTo(20.5f, 4f); lineTo(20.5f, 7f)
        moveTo(20.5f, 17f); lineTo(20.5f, 20f); lineTo(17.5f, 20f)
        moveTo(6.5f, 20f); lineTo(3.5f, 20f); lineTo(3.5f, 17f)
        moveTo(7.5f, 8f); lineTo(7.5f, 16f)
        moveTo(10f, 8f); lineTo(10f, 16f)
        moveTo(13f, 8f); lineTo(13f, 16f)
        moveTo(16.5f, 8f); lineTo(16.5f, 16f)
    }

    val Camera = icon("camera") {
        moveTo(3.5f, 7.5f); lineTo(7.5f, 7.5f); lineTo(9f, 5f); lineTo(15f, 5f); lineTo(16.5f, 7.5f)
        lineTo(20.5f, 7.5f); lineTo(20.5f, 19f); lineTo(3.5f, 19f); close()
        circle(12f, 13f, 3.5f)
    }

    val Image = icon("image") {
        rect(3.5f, 4.5f, 20.5f, 19.5f)
        moveTo(3.5f, 16f); lineTo(9f, 11f); lineTo(13f, 14.5f); lineTo(15.5f, 12.5f); lineTo(20.5f, 16.5f)
        circle(15.5f, 8.5f, 1.4f)
    }

    val Pencil = icon("pencil") {
        moveTo(4f, 20f); lineTo(4.8f, 15.8f); lineTo(15.5f, 5f); lineTo(19f, 8.5f); lineTo(8.2f, 19.2f); close()
        moveTo(13f, 7.5f); lineTo(16.5f, 11f)
    }

    val Trash = icon("trash") {
        moveTo(4f, 6.5f); lineTo(20f, 6.5f)
        moveTo(9f, 6.5f); lineTo(9f, 3.5f); lineTo(15f, 3.5f); lineTo(15f, 6.5f)
        moveTo(6f, 6.5f); lineTo(7f, 20.5f); lineTo(17f, 20.5f); lineTo(18f, 6.5f)
        moveTo(10f, 10f); lineTo(10f, 17f); moveTo(14f, 10f); lineTo(14f, 17f)
    }

    /** Star built from straight segments — matches the ruled language. */
    val Star = icon("star") {
        moveTo(12f, 3.5f); lineTo(14.6f, 9f); lineTo(20.5f, 9.6f); lineTo(16f, 13.6f); lineTo(17.3f, 19.5f)
        lineTo(12f, 16.5f); lineTo(6.7f, 19.5f); lineTo(8f, 13.6f); lineTo(3.5f, 9.6f); lineTo(9.4f, 9f); close()
    }
    val StarFilled: ImageVector = ImageVector.Builder("star-filled", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(12f, 3f); lineTo(14.8f, 8.7f); lineTo(21f, 9.4f); lineTo(16.4f, 13.7f); lineTo(17.7f, 20f)
            lineTo(12f, 16.9f); lineTo(6.3f, 20f); lineTo(7.6f, 13.7f); lineTo(3f, 9.4f); lineTo(9.2f, 8.7f); close()
        }
    }.build()

    /** Heart for likes: outline and filled. */
    val Heart = icon("heart") {
        moveTo(12f, 20f); curveTo(5f, 15f, 3f, 11.5f, 3f, 8.5f); curveTo(3f, 6f, 5f, 4f, 7.5f, 4f)
        curveTo(9.5f, 4f, 11f, 5.2f, 12f, 6.8f); curveTo(13f, 5.2f, 14.5f, 4f, 16.5f, 4f)
        curveTo(19f, 4f, 21f, 6f, 21f, 8.5f); curveTo(21f, 11.5f, 19f, 15f, 12f, 20f); close()
    }
    val HeartFilled: ImageVector = ImageVector.Builder("heart-filled", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(12f, 20f); curveTo(5f, 15f, 3f, 11.5f, 3f, 8.5f); curveTo(3f, 6f, 5f, 4f, 7.5f, 4f)
            curveTo(9.5f, 4f, 11f, 5.2f, 12f, 6.8f); curveTo(13f, 5.2f, 14.5f, 4f, 16.5f, 4f)
            curveTo(19f, 4f, 21f, 6f, 21f, 8.5f); curveTo(21f, 11.5f, 19f, 15f, 12f, 20f); close()
        }
    }.build()

    val Clock = icon("clock") { circle(12f, 12f, 8.5f); moveTo(12f, 7f); lineTo(12f, 12f); lineTo(15.5f, 14f) }

    /** Recipe: a pot with steam strokes. */
    val Recipe = icon("recipe") {
        moveTo(4f, 11f); lineTo(20f, 11f); lineTo(18.5f, 20f); lineTo(5.5f, 20f); close()
        moveTo(2.5f, 11f); lineTo(21.5f, 11f)
        moveTo(9f, 3.5f); lineTo(9f, 7.5f)
        moveTo(12f, 4.5f); lineTo(12f, 7.5f)
        moveTo(15f, 3.5f); lineTo(15f, 7.5f)
    }

    /** Manual: a plate with a cross-hair — "enter values yourself". */
    val Manual = icon("manual") {
        rect(4f, 4f, 20f, 20f)
        moveTo(8f, 9f); lineTo(16f, 9f)
        moveTo(8f, 12.5f); lineTo(16f, 12.5f)
        moveTo(8f, 16f); lineTo(12.5f, 16f)
    }

    /** Scales — weight. */
    val Weight = icon("weight") {
        rect(3.5f, 5f, 20.5f, 20f)
        moveTo(7.5f, 11f); arcTo(4.5f, 4.5f, 0f, false, true, 16.5f, 11f)
        moveTo(12f, 11f); lineTo(14.2f, 8.3f)
    }

    val Flame = icon("flame") {
        moveTo(12f, 3f); lineTo(16.5f, 9.5f); lineTo(18.5f, 13.5f)
        arcTo(6.5f, 6.5f, 0f, false, true, 5.5f, 13.5f)
        lineTo(8f, 8.5f); lineTo(10f, 11.5f); close()
    }

    val Bell = icon("bell") {
        moveTo(6f, 17f); lineTo(6f, 10.5f); arcTo(6f, 6f, 0f, false, true, 18f, 10.5f); lineTo(18f, 17f)
        moveTo(4f, 17f); lineTo(20f, 17f)
        moveTo(10f, 20f); lineTo(14f, 20f)
    }

    val Export = icon("export") {
        moveTo(12f, 3.5f); lineTo(12f, 15f)
        moveTo(7.5f, 8f); lineTo(12f, 3.5f); lineTo(16.5f, 8f)
        moveTo(4f, 13f); lineTo(4f, 20.5f); lineTo(20f, 20.5f); lineTo(20f, 13f)
    }

    val Sync = icon("sync") {
        moveTo(19f, 10f); arcTo(7.5f, 7.5f, 0f, false, false, 5.2f, 9f)
        moveTo(5f, 14f); arcTo(7.5f, 7.5f, 0f, false, false, 18.8f, 15f)
        moveTo(19f, 5f); lineTo(19f, 10f); lineTo(14f, 10f)
        moveTo(5f, 19f); lineTo(5f, 14f); lineTo(10f, 14f)
    }

    /** Premium mark: a stamped square seal with a notch. */
    val Premium = icon("premium") {
        moveTo(12f, 2.8f); lineTo(21.2f, 12f); lineTo(12f, 21.2f); lineTo(2.8f, 12f); close()
        moveTo(12f, 7.5f); lineTo(16.5f, 12f); lineTo(12f, 16.5f); lineTo(7.5f, 12f); close()
    }

    val Settings = icon("settings") {
        moveTo(4f, 7f); lineTo(20f, 7f); moveTo(4f, 17f); lineTo(20f, 17f)
        circle(9f, 7f, 2.2f); circle(15f, 17f, 2.2f)
    }

    val Logout = icon("logout") {
        moveTo(14f, 4f); lineTo(4f, 4f); lineTo(4f, 20f); lineTo(14f, 20f)
        moveTo(10f, 12f); lineTo(20.5f, 12f); moveTo(16.5f, 8f); lineTo(20.5f, 12f); lineTo(16.5f, 16f)
    }

    val Flash = icon("flash") { moveTo(13.5f, 3f); lineTo(6f, 13.5f); lineTo(11.5f, 13.5f); lineTo(10.5f, 21f); lineTo(18f, 10.5f); lineTo(12.5f, 10.5f); close() }

    val Info = icon("info", fillDot = { circle(12f, 7.8f, 1.1f) }) {
        circle(12f, 12f, 8.5f); moveTo(12f, 10.5f); lineTo(12f, 17f)
    }

    val Sparkle = icon("sparkle") {
        moveTo(12f, 3f); lineTo(13.6f, 10.4f); lineTo(21f, 12f); lineTo(13.6f, 13.6f)
        lineTo(12f, 21f); lineTo(10.4f, 13.6f); lineTo(3f, 12f); lineTo(10.4f, 10.4f); close()
    }

    val Copy = icon("copy") { rect(8f, 8f, 20f, 20f); moveTo(16f, 8f); lineTo(16f, 4f); lineTo(4f, 4f); lineTo(4f, 16f); lineTo(8f, 16f) }

    val Calendar = icon("calendar") {
        rect(3.5f, 5f, 20.5f, 20.5f)
        moveTo(3.5f, 10f); lineTo(20.5f, 10f)
        moveTo(8f, 3f); lineTo(8f, 7f); moveTo(16f, 3f); lineTo(16f, 7f)
    }

    val Lock = icon("lock") {
        rect(5f, 10.5f, 19f, 20.5f)
        moveTo(8f, 10.5f); lineTo(8f, 7.5f); arcTo(4f, 4f, 0f, false, true, 16f, 7.5f); lineTo(16f, 10.5f)
    }

    val Trophy = icon("trophy") {
        moveTo(7f, 4f); lineTo(17f, 4f); lineTo(17f, 9f); arcTo(5f, 5f, 0f, false, true, 7f, 9f); close()
        moveTo(7f, 6f); lineTo(3.5f, 6f); lineTo(3.5f, 8f); arcTo(3.5f, 3.5f, 0f, false, false, 7.3f, 11f)
        moveTo(17f, 6f); lineTo(20.5f, 6f); lineTo(20.5f, 8f); arcTo(3.5f, 3.5f, 0f, false, true, 16.7f, 11f)
        moveTo(12f, 14f); lineTo(12f, 18f)
        moveTo(8f, 20.5f); lineTo(16f, 20.5f)
    }

    val Activity = icon("activity") { moveTo(3f, 12f); lineTo(7f, 12f); lineTo(9.5f, 5f); lineTo(14.5f, 19f); lineTo(17f, 12f); lineTo(21f, 12f) }

    val Cloud = icon("cloud") {
        moveTo(7f, 18.5f); arcTo(4f, 4f, 0f, false, true, 6.5f, 10.6f)
        arcTo(5.5f, 5.5f, 0f, false, true, 17f, 9.5f)
        arcTo(4.5f, 4.5f, 0f, false, true, 17.5f, 18.5f); close()
    }

    val Gallery = Image
}
