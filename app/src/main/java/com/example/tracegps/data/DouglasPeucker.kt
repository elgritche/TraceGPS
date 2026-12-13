package com.example.tracegps.data

/**
 * Simplification de trace par l'algorithme de Douglas-Peucker (Ramer-Douglas-Peucker) :
 * conserve les points structurels du tracé et supprime les points redondants
 * (alignés) pour alléger le stockage, l'export GPX/KML et le rendu.
 */
object DouglasPeucker {

    /**
     * Simplifie la liste de points. Les premier et dernier points sont
     * toujours conservés. [epsilonMeters] : distance max tolérée entre un
     * point supprimé et le segment qui le remplace (3 m ≈ précision GPS).
     */
    fun simplify(points: List<GpsPoint>, epsilonMeters: Double = 3.0): List<GpsPoint> {
        if (points.size <= 2) return points
        val keep = BooleanArray(points.size)
        keep[0] = true
        keep[points.size - 1] = true
        val stack = ArrayDeque<Pair<Int, Int>>()
        stack.addLast(0 to points.size - 1)
        while (stack.isNotEmpty()) {
            val (start, end) = stack.removeLast()
            var maxDist = 0.0
            var index = -1
            for (i in start + 1 until end) {
                val d = perpendicularDistanceMeters(points[i], points[start], points[end])
                if (d > maxDist) {
                    maxDist = d
                    index = i
                }
            }
            if (index != -1 && maxDist > epsilonMeters) {
                keep[index] = true
                stack.addLast(start to index)
                stack.addLast(index to end)
            }
        }
        return points.filterIndexed { i, _ -> keep[i] }
    }

    /** Distance (en mètres) du point [p] au segment [a]-[b] (projection équirectangulaire). */
    private fun perpendicularDistanceMeters(p: GpsPoint, a: GpsPoint, b: GpsPoint): Double {
        val lat0 = Math.toRadians((a.latitude + b.latitude) / 2.0)
        val kx = 6_371_000.0 * Math.cos(lat0)

        val ax = Math.toRadians(a.longitude) * kx
        val ay = Math.toRadians(a.latitude) * 6_371_000.0
        val bx = Math.toRadians(b.longitude) * kx
        val by = Math.toRadians(b.latitude) * 6_371_000.0
        val px = Math.toRadians(p.longitude) * kx
        val py = Math.toRadians(p.latitude) * 6_371_000.0

        val dx = bx - ax
        val dy = by - ay
        val segLenSq = dx * dx + dy * dy

        // Segment dégénéré : distance directe au point a
        if (segLenSq == 0.0) {
            val ex = px - ax
            val ey = py - ay
            return Math.sqrt(ex * ex + ey * ey)
        }

        // Projection orthogonale, bornée au segment
        var t = ((px - ax) * dx + (py - ay) * dy) / segLenSq
        t = t.coerceIn(0.0, 1.0)
        val cx = ax + t * dx
        val cy = ay + t * dy
        val ex = px - cx
        val ey = py - cy
        return Math.sqrt(ex * ex + ey * ey)
    }
}
