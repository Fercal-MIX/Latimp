package ro.latimp.app

import android.os.Looper
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import java.time.Instant
import java.time.LocalTime
import java.time.LocalDate
import java.time.ZoneId
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import ro.latimp.app.data.LegacyImport
import ro.latimp.app.data.StateStore

/** DIAGNOSTIC, se scoate. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NightProbeTest {
    @After fun stop() { AppCore.clock = Instant::now; AppCore.supaUrl = BuildConfig.SB_URL }
    private fun at(h: Int) = LocalDate.now().atTime(LocalTime.of(h, 0)).atZone(ZoneId.systemDefault()).toInstant()
    private fun run(h: Int) {
        val log = StringBuffer(); val ctx = RuntimeEnvironment.getApplication(); val main = Thread.currentThread()
        AppCore.supaUrl = "http://127.0.0.1:1"; AppCore.clock = { at(h) }
        LegacyImport(ctx.filesDir, StateStore(ctx.filesDir)).apply(mapOf("buzunar.v2" to """{"at":1,"items":[]}"""))
        ActivityScenario.launch(MainActivity::class.java).use {
            val real = System.nanoTime(); var done = false
            val w = Thread { for (i in 1..12) { Thread.sleep(1000); if (done) break
                log.append("  ${i}s real: ceas virtual ${SystemClock.uptimeMillis()} ms, firul principal: ${main.stackTrace.filter { it.className.contains("compose") || it.className.contains("horeographer") || it.className.contains("Looper") }.take(4).joinToString(" < ") { it.className.substringAfterLast('.') + "." + it.methodName }}\n")
                if (i == 6) { AppCore.clock = { at(12) }; log.append("  ceasul mutat la 12\n") } } }.apply { isDaemon = true; start() }
            for (i in 1..30) { val r = System.nanoTime(); val v = SystemClock.uptimeMillis(); shadowOf(Looper.getMainLooper()).idle(); val ms = (System.nanoTime() - r) / 1_000_000
                if (ms > 200 || i > 27) log.append("idle #$i: $ms ms reale, ${SystemClock.uptimeMillis() - v} ms virtuale\n"); Thread.sleep(20) }
            done = true; log.append("total ${(System.nanoTime() - real) / 1_000_000} ms\n")
        }
        throw AssertionError("PROBE ora $h\n$log")
    }
    @Test fun noon() = run(12)
    @Test fun night() = run(2)
}
