package jp.hagemi.android

import kotlin.math.*
import java.util.Locale

/** Normalized coordinates, x and y alternating around each closed contour. */
data class CalibratedArea(val marker: Region, val patch: List<Double>, val disk: List<Double>, val spread: Double) {
    init {
        require(marker.isValid && spread in 0.0..0.30)
        for (line in listOf(patch, disk)) {
            require(line.size == 144 && line.all { it in 0.0..1.0 } && polygon(line) > 0)
        }
    }
    val cm2 get() = PI / 4 * polygon(patch) / polygon(disk)
    val label get() = String.format(Locale.JAPAN, "輪郭面積 約%.2f cm²（直径10mm基準）", cm2)

    companion object {
        private fun polygon(line: List<Double>): Double {
            var sum = 0.0
            for (i in line.indices step 2) {
                val j = (i + 2) % line.size
                sum += line[i] * line[j+1] - line[j] * line[i+1]
            }
            return abs(sum) * .5
        }

        fun measure(gray: IntArray, w: Int, h: Int, area: Region, marker: Region): CalibratedArea {
            require(w > 0 && h > 0 && gray.size == w*h && area.isValid && marker.isValid)
            require(!AreaEstimate.overlaps(area, marker)) { "白い丸を脱毛範囲から離してください" }
            val a = contours(gray, w, h, area, false)
            val b = contours(gray, w, h, marker, true)
            // Perturb both thresholds in opposite directions to expose unstable boundaries.
            val mid = polygon(a[1]) / polygon(b[1])
            val spread = abs(polygon(a[0])/polygon(b[2]) - polygon(a[2])/polygon(b[0])) / mid
            require(spread <= .30) { "境界がぼやけています。明るい場所で撮り直してください" }
            return CalibratedArea(marker, a[1], b[1], spread)
        }

        private fun contours(gray: IntArray, w: Int, h: Int, box: Region, disk: Boolean): List<List<Double>> {
            val cx = (box.left + box.right)/2
            val cy = (box.top + box.bottom)/2
            val rx = (box.right - box.left)/2
            val ry = (box.bottom - box.top)/2
            val name = if (disk) "白い丸" else "脱毛部"
            require(min(rx*w, ry*h) >= 10) { "${name}が小さすぎます" }
            require(min(cx,1-cx)+1e-9 >= 1.5*rx && min(cy,1-cy)+1e-9 >= 1.5*ry) {
                "${name}の周囲に余白が必要です"
            }
            val dx = DoubleArray(72) { rx*cos(it*PI/36) }
            val dy = DoubleArray(72) { ry*sin(it*PI/36) }
            // Sample from 0.30 to 1.50 times the approximate radius.
            val rays = Array(72) { i -> IntArray(61) { j ->
                val t = .30 + j*.02
                val x = ((cx+dx[i]*t)*w).toInt().coerceAtMost(w-1)
                val y = ((cy+dy[i]*t)*h).toInt().coerceAtMost(h-1)
                gray[y*w+x] and 255
            } }
            fun median(values: IntArray) = values.apply { sort() }[values.size/2]
            // Suppress thin crossing hairs with a local angular median.
            val profiles = Array(72) { i -> IntArray(61) { j ->
                median(IntArray(5) { rays[(i+70+it)%72][j] })
            } }
            return listOf(.4,.5,.6).map { fraction ->
                val radii = DoubleArray(72)
                for ((i,p) in profiles.withIndex()) {
                    val inside = median(p.copyOfRange(0,12))
                    val outside = median(p.copyOfRange(53,61))
                    if (inside-outside < (if (disk) 60 else 24)) continue
                    val cut = outside + fraction*(inside-outside)
                    // Best bright/dark split, tolerating isolated dark strands.
                    var best = Double.NEGATIVE_INFINITY
                    var score = 0.0
                    var split = 0
                    for (j in p.indices) {
                        score += (p[j]-cut).coerceIn(-32.0,32.0)
                        if (score > best) { best = score; split = j }
                    }
                    if (split in 12..52) radii[i] = .31 + .02*split
                }
                val error = "${name}の境界が不明瞭です。輪郭に沿って囲み直してください"
                require(radii.count { it > 0 } >= (if (disk) 66 else 54)) { error }
                val line = ArrayList<Double>(144)
                for (i in radii.indices) {
                    val local = (-4..4).map { radii[(i+72+it)%72] }.filter { it > 0 }.sorted()
                    require(local.size >= 3) { error }
                    val r = local[local.size/2]
                    line.add(cx+dx[i]*r)
                    line.add(cy+dy[i]*r)
                }
                if (disk) {
                    val xs = line.filterIndexed { i,_ -> i%2 == 0 }
                    val ys = line.filterIndexed { i,_ -> i%2 == 1 }
                    val width = xs.max()-xs.min()
                    val height = ys.max()-ys.min()
                    require(width*w/(height*h) in .78..1.28 && polygon(line)/(width*height) in 0.69..0.88) {
                        "白い丸を正面から撮影してください"
                    }
                }
                line
            }
        }
    }
}
