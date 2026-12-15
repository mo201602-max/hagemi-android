package jp.hagemi.android

import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class CalibratedAreaTest {
    private val w = 480
    private val h = 360

    // Scale s is the radius of a 10 mm disk in pixels. The simulated patch
    // has physical semiaxes 10 and 7.5 mm, with a three-lobed perturbation.
    private fun photo(s: Double, gain: Double, blur: Double): IntArray {
        val random = kotlin.random.Random(18)
        fun edge(distance: Double) = 1/(1+exp(distance/blur))
        return IntArray(w*h) {
            val x = it%w + .5
            val y = it/w + .5
            val u = (x-180)/2
            val v = (y-180)/1.5
            val patch = edge((hypot(u,v)-s*(1+.09*cos(3*atan2(v,u))))*1.7)
            val disk = edge(hypot(x-383,y-180)-s)
            val strand = if (abs(y-125-.27*x)<1.3 && x<300) 105 else 0
            (20+gain*(30+x*.064+140*patch+165*disk-strand)+random.nextInt(-5,6))
                .roundToInt().coerceIn(0,255)
        }
    }
    private fun box(x: Double, a: Double, b: Double) =
        Region((x-a)/w,(180-b)/h,(x+a)/w,(180+b)/h)

    @Test fun robustness() {
        val truth = PI*.75*(1+.09*.09/2)
        val errors = mutableListOf<Double>()
        val ellipse = mutableListOf<Double>()
        var attempts = 0
        for (s in listOf(16.0,26.0,42.0)) for (gain in listOf(.55,1.0))
            for (blur in listOf(.45,1.3,2.5)) {
                val pixels = photo(s,gain,blur)
                for (offset in listOf(-.1,0.0,.1)) for (shift in listOf(-.1,0.0,.1)) {
                    attempts++
                    val patch = box(180+offset*s,2*s*(1+offset),1.5*s*(1+offset))
                    val marker = box(383+shift*s,s*(1+shift),s*(1+shift))
                    val result = try { CalibratedArea.measure(pixels,w,h,patch,marker) }
                        catch (e: IllegalArgumentException) { continue }
                    errors.add(abs(result.cm2/truth-1)*100)
                    ellipse.add(abs(PI/4*patch.rectangleArea/marker.rectangleArea/truth-1)*100)
                }
            }
        println("accepted=${errors.size}/$attempts meanAbsPct=${errors.average()} max=${errors.maxOrNull()} ellipseMeanAbsPct=${ellipse.average()}")
        assertTrue(errors.size >= 108)
        assertTrue(errors.max() < 10 && errors.average() < 4)
        assertTrue(errors.average() < ellipse.average())
    }

    @Test fun rejectBadInputs() {
        val patch = box(180.0,52.0,39.0)
        val disk = box(383.0,26.0,26.0)
        for (pixels in listOf(IntArray(w*h){180}, photo(26.0,1.0,14.0))) {
            assertThrows(IllegalArgumentException::class.java) { CalibratedArea.measure(pixels,w,h,patch,disk) }
        }
        val pixels = photo(26.0,1.0,1.0)
        for (bad in listOf(patch,box(383.0,8.0,8.0),box(450.0,25.0,25.0))) {
            assertThrows(IllegalArgumentException::class.java) { CalibratedArea.measure(pixels,w,h,patch,bad) }
        }
    }
}
