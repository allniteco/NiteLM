package com.allniteco.nitelm.ui

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection

/**
 * Apple's continuous ("squircle") rounded rectangle.
 *
 * A plain rounded corner jumps from a straight edge straight onto a circle, so the curvature
 * changes abruptly and the eye reads a faint kink where they meet. iOS corners ease into the
 * curve instead: the bend starts earlier (about 1.53 × the radius from the corner) and grows
 * smoothly. The constants are the published reverse-engineering of UIKit's continuous corners.
 */
@Immutable
class ContinuousRoundedShape(
    private val cornerRadius: Dp,
    private val convexCorners: Boolean = false,
) : Shape {

    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val w = size.width
        val h = size.height
        // The smooth corner needs 1.528 r of edge on each side; shrink r on small shapes.
        val r = minOf(with(density) { cornerRadius.toPx() }, minOf(w, h) / 2f / EXTENT).coerceAtLeast(0f)
        if (r <= 0f) return Outline.Rectangle(androidx.compose.ui.geometry.Rect(0f, 0f, w, h))
        // The legacy C6 introduces a tiny concave turn at each short-line/cubic join. Under
        // continuous scale HWUI caches a software mask for each transform. Opt in only where
        // measured: this subpixel correction keeps the path convex without rasterizing content.
        val c6 = if (convexCorners) CONVEX_C6 else C6
        val path = Path().apply {
            moveTo(EXTENT * r, 0f)
            // Top edge, then the top-right corner.
            lineTo(w - EXTENT * r, 0f)
            cubicTo(w - C1 * r, 0f, w - C2 * r, 0f, w - C3 * r, C4 * r)
            lineTo(w - C5 * r, c6 * r)
            cubicTo(w - C7 * r, C8 * r, w - C8 * r, C7 * r, w - c6 * r, C5 * r)
            lineTo(w - C4 * r, C3 * r)
            cubicTo(w, C2 * r, w, C1 * r, w, EXTENT * r)
            // Right edge, then the bottom-right corner.
            lineTo(w, h - EXTENT * r)
            cubicTo(w, h - C1 * r, w, h - C2 * r, w - C4 * r, h - C3 * r)
            lineTo(w - c6 * r, h - C5 * r)
            cubicTo(w - C8 * r, h - C7 * r, w - C7 * r, h - C8 * r, w - C5 * r, h - c6 * r)
            lineTo(w - C3 * r, h - C4 * r)
            cubicTo(w - C2 * r, h, w - C1 * r, h, w - EXTENT * r, h)
            // Bottom edge, then the bottom-left corner.
            lineTo(EXTENT * r, h)
            cubicTo(C1 * r, h, C2 * r, h, C3 * r, h - C4 * r)
            lineTo(C5 * r, h - c6 * r)
            cubicTo(C7 * r, h - C8 * r, C8 * r, h - C7 * r, c6 * r, h - C5 * r)
            lineTo(C4 * r, h - C3 * r)
            cubicTo(0f, h - C2 * r, 0f, h - C1 * r, 0f, h - EXTENT * r)
            // Left edge, then the top-left corner.
            lineTo(0f, EXTENT * r)
            cubicTo(0f, C1 * r, 0f, C2 * r, C4 * r, C3 * r)
            lineTo(c6 * r, C5 * r)
            cubicTo(C8 * r, C7 * r, C7 * r, C8 * r, C5 * r, c6 * r)
            lineTo(C3 * r, C4 * r)
            cubicTo(C2 * r, 0f, C1 * r, 0f, EXTENT * r, 0f)
            close()
        }
        return Outline.Generic(path)
    }

    override fun equals(other: Any?): Boolean = other is ContinuousRoundedShape &&
        other.cornerRadius == cornerRadius && other.convexCorners == convexCorners

    override fun hashCode(): Int = 31 * cornerRadius.hashCode() + convexCorners.hashCode()

    override fun toString(): String = "ContinuousRoundedShape($cornerRadius, convexCorners=$convexCorners)"

    private companion object {
        const val EXTENT = 1.52866483f
        const val C1 = 1.08849323f
        const val C2 = 0.86840689f
        const val C3 = 0.66993427f
        const val C4 = 0.06549600f
        const val C5 = 0.63149399f
        const val C6 = 0.07491100f
        const val CONVEX_C6 = 0.07850000f
        const val C7 = 0.37282392f
        const val C8 = 0.16906013f
    }
}
