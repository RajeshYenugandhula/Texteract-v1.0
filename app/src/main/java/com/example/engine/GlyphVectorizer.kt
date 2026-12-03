package com.example.engine

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class VectorPoint(
    val x: Float,
    val y: Float,
    val onCurve: Boolean = true
)

data class VectorContour(
    val points: List<VectorPoint>
)

object GlyphVectorizer {

    /**
     * Converts a 2D binary mask (size x size, 0=bg, 1=ink, top-down y) into smooth
     * closed TrueType vector contours in TTF Y-up coordinate space [0..size].
     * Outer contours are guaranteed Clockwise in Y-up; holes are Counter-Clockwise.
     */
    fun vectorizeMask(mask: ByteArray, size: Int): List<VectorContour> {
        if (mask.size != size * size) return emptyList()

        // Pad by 1 pixel on all sides to simplify boundary edge tracing
        val pw = size + 2
        val ph = size + 2
        val grid = BooleanArray(pw * ph)
        var hasInk = false
        for (y in 0 until size) {
            for (x in 0 until size) {
                if (mask[y * size + x] != 0.toByte()) {
                    grid[(y + 1) * pw + (x + 1)] = true
                    hasInk = true
                }
            }
        }
        if (!hasInk) return emptyList()

        // Build directed boundary edges in screen coordinates (y down):
        // Keep ink on the RIGHT side of every edge so Y-flip yields CW outer & CCW hole in TTF!
        // Edge encoded as Long: (x0, y0, x1, y1)
        data class Edge(val x0: Int, val y0: Int, val x1: Int, val y1: Int, var used: Boolean = false)

        val outgoing = HashMap<Long, MutableList<Edge>>()
        fun key(x: Int, y: Int): Long = (x.toLong() shl 16) or (y.toLong() and 0xFFFFL)
        fun addEdge(x0: Int, y0: Int, x1: Int, y1: Int) {
            val e = Edge(x0, y0, x1, y1)
            outgoing.getOrPut(key(x0, y0)) { mutableListOf() }.add(e)
        }

        for (y in 1 until ph - 1) {
            for (x in 1 until pw - 1) {
                if (!grid[y * pw + x]) continue
                if (!grid[(y - 1) * pw + x]) addEdge(x, y, x + 1, y)         // Top: left -> right
                if (!grid[y * pw + (x + 1)]) addEdge(x + 1, y, x + 1, y + 1) // Right: top -> bottom
                if (!grid[(y + 1) * pw + x]) addEdge(x + 1, y + 1, x, y + 1) // Bottom: right -> left
                if (!grid[y * pw + (x - 1)]) addEdge(x, y + 1, x, y)         // Left: bottom -> top
            }
        }

        val rawLoops = mutableListOf<List<Pair<Float, Float>>>()
        for ((_, edges) in outgoing) {
            for (startEdge in edges) {
                if (startEdge.used) continue
                val loop = mutableListOf<Pair<Float, Float>>()
                var current = startEdge
                while (!current.used) {
                    current.used = true
                    // Shift back by -1 from padded grid to [0..size]
                    loop.add((current.x0 - 1).toFloat() to (current.y0 - 1).toFloat())
                    val nextCandidates = outgoing[key(current.x1, current.y1)]?.filter { !it.used }.orEmpty()
                    if (nextCandidates.isEmpty()) break
                    // If saddle vertex (2 outgoing edges), pick the sharpest right turn to avoid self-intersection
                    current = if (nextCandidates.size == 1) {
                        nextCandidates[0]
                    } else {
                        val dxIn = current.x1 - current.x0
                        val dyIn = current.y1 - current.y0
                        nextCandidates.minBy { cand ->
                            val dxOut = cand.x1 - cand.x0
                            val dyOut = cand.y1 - cand.y0
                            // Cross product in screen space: positive = right turn
                            val cross = dxIn * dyOut - dyIn * dxOut
                            val dot = dxIn * dxOut + dyIn * dyOut
                            when {
                                cross > 0 -> 0 // Right turn (preferred)
                                dot > 0 -> 1   // Straight
                                else -> 2      // Left turn
                            }
                        }
                    }
                }
                if (loop.size >= 4) {
                    rawLoops.add(loop)
                }
            }
        }

        val resultContours = mutableListOf<VectorContour>()
        for (loop in rawLoops) {
            val collinearRemoved = removeCollinear(loop)
            if (collinearRemoved.size < 3) continue
            // Discard tiny 1-2px noise loops
            val area = abs(signedPolygonArea(collinearRemoved))
            if (area < 3.5f) continue

            // Chaikin smoothing (2 passes) to round staircase pixel corners organically
            val smoothed = chaikinSmooth(chaikinSmooth(collinearRemoved))
            // Simplify excess dense points while keeping smooth curves
            val simplified = simplifyClosedPolygon(smoothed, epsilon = 0.42f)
            if (simplified.size < 3) continue

            // Flip Y from screen-down [0..size] to TTF Y-up [0..size]
            val ttfPoints = simplified.map { (sx, sy) ->
                sx to (size.toFloat() - sy)
            }

            // Convert into smooth quadratic B-spline outline (alternating on-curve / off-curve where gentle)
            val splinePoints = toQuadraticTtfPoints(ttfPoints)
            if (splinePoints.size >= 3) {
                resultContours.add(VectorContour(splinePoints))
            }
        }
        return resultContours
    }

    private fun removeCollinear(pts: List<Pair<Float, Float>>): List<Pair<Float, Float>> {
        val n = pts.size
        if (n < 3) return pts
        val out = mutableListOf<Pair<Float, Float>>()
        for (i in 0 until n) {
            val prev = pts[(i - 1 + n) % n]
            val curr = pts[i]
            val next = pts[(i + 1) % n]
            val cross = (curr.first - prev.first) * (next.second - curr.second) -
                (curr.second - prev.second) * (next.first - curr.first)
            if (abs(cross) > 1e-4f) {
                out.add(curr)
            }
        }
        return out
    }

    private fun chaikinSmooth(pts: List<Pair<Float, Float>>): List<Pair<Float, Float>> {
        val n = pts.size
        if (n < 3) return pts
        val out = ArrayList<Pair<Float, Float>>(n * 2)
        for (i in 0 until n) {
            val a = pts[i]
            val b = pts[(i + 1) % n]
            out.add((0.75f * a.first + 0.25f * b.first) to (0.75f * a.second + 0.25f * b.second))
            out.add((0.25f * a.first + 0.75f * b.first) to (0.25f * a.second + 0.75f * b.second))
        }
        return out
    }

    private fun simplifyClosedPolygon(pts: List<Pair<Float, Float>>, epsilon: Float): List<Pair<Float, Float>> {
        if (pts.size <= 6) return pts
        // Split at two farthest points, run RDP on both halves
        var idxA = 0
        var idxB = pts.size / 2
        var maxDist = -1f
        val p0 = pts[0]
        for (i in 1 until pts.size) {
            val dx = pts[i].first - p0.first
            val dy = pts[i].second - p0.second
            val d = dx * dx + dy * dy
            if (d > maxDist) {
                maxDist = d
                idxB = i
            }
        }
        val firstHalf = rdp(pts.subList(idxA, idxB + 1), epsilon)
        val secondHalfInput = pts.subList(idxB, pts.size) + listOf(pts[0])
        val secondHalf = rdp(secondHalfInput, epsilon)
        val combined = firstHalf.dropLast(1) + secondHalf.dropLast(1)
        return if (combined.size >= 3) combined else pts
    }

    private fun rdp(pts: List<Pair<Float, Float>>, epsilon: Float): List<Pair<Float, Float>> {
        if (pts.size <= 2) return pts
        val start = pts.first()
        val end = pts.last()
        var maxD = 0f
        var maxIdx = 0
        for (i in 1 until pts.lastIndex) {
            val d = pointToSegmentDistance(pts[i], start, end)
            if (d > maxD) {
                maxD = d
                maxIdx = i
            }
        }
        return if (maxD > epsilon) {
            val left = rdp(pts.subList(0, maxIdx + 1), epsilon)
            val right = rdp(pts.subList(maxIdx, pts.size), epsilon)
            left.dropLast(1) + right
        } else {
            listOf(start, end)
        }
    }

    private fun pointToSegmentDistance(
        p: Pair<Float, Float>,
        a: Pair<Float, Float>,
        b: Pair<Float, Float>
    ): Float {
        val dx = b.first - a.first
        val dy = b.second - a.second
        val lenSq = dx * dx + dy * dy
        if (lenSq < 1e-6f) {
            val px = p.first - a.first
            val py = p.second - a.second
            return sqrt(px * px + py * py)
        }
        val t = (((p.first - a.first) * dx + (p.second - a.second) * dy) / lenSq).coerceIn(0f, 1f)
        val projX = a.first + t * dx
        val projY = a.second + t * dy
        val rx = p.first - projX
        val ry = p.second - projY
        return sqrt(rx * rx + ry * ry)
    }

    private fun signedPolygonArea(pts: List<Pair<Float, Float>>): Float {
        var sum = 0f
        for (i in pts.indices) {
            val a = pts[i]
            val b = pts[(i + 1) % pts.size]
            sum += (a.first * b.second - b.first * a.second)
        }
        return sum * 0.5f
    }

    /**
     * Converts simplified vertices into TrueType quadratic B-spline points:
     * midpoints are explicit on-curve anchors and corners act as off-curve control points
     * when the turn is smooth, yielding fluid quadratic curves in `glyf`.
     */
    private fun toQuadraticTtfPoints(pts: List<Pair<Float, Float>>): List<VectorPoint> {
        val n = pts.size
        if (n < 3) return emptyList()
        val out = ArrayList<VectorPoint>(n * 2)
        for (i in 0 until n) {
            val prev = pts[(i - 1 + n) % n]
            val curr = pts[i]
            val next = pts[(i + 1) % n]
            val midInX = (prev.first + curr.first) * 0.5f
            val midInY = (prev.second + curr.second) * 0.5f
            out.add(VectorPoint(midInX, midInY, onCurve = true))

            // Check segment curvature: only emit off-curve control point when non-degenerate
            val dx1 = curr.first - prev.first
            val dy1 = curr.second - prev.second
            val dx2 = next.first - curr.first
            val dy2 = next.second - curr.second
            val len1 = sqrt(dx1 * dx1 + dy1 * dy1)
            val len2 = sqrt(dx2 * dx2 + dy2 * dy2)
            if (len1 > 0.8f && len2 > 0.8f) {
                out.add(VectorPoint(curr.first, curr.second, onCurve = false))
            }
        }
        return out
    }
}
