package ro.latimp.app

import android.os.Looper
import java.lang.reflect.Method
import kotlinx.coroutines.job
import org.robolectric.Shadows.shadowOf
import org.robolectric.TestLifecycleApplication
import ro.latimp.app.remind.TokenError
import ro.latimp.app.remind.TokenSource

/** Aplicația testelor Robolectric (`robolectric.properties`): fără sursa ei de tokenuri, un test nu are niciuna. Firebase nu e atins. */
class TestApp : LatimpApp(), TestLifecycleApplication {
    init { AppCore.tokensFor = { NoTokens } }
    override fun beforeTest(method: Method) {}
    override fun prepareTest(test: Any) {}
    /** Ce a rămas pe alte fire (widgetul, după `onStop`) ar cere ecranul chiar cât Robolectric îl golește, iar testul următor ar primi unul de mărime 0: „lightZ … NaN”. */
    override fun afterTest(method: Method) {
        val job = core.scope.coroutineContext.job; job.cancel()
        val end = System.nanoTime() + 2_000_000_000
        while (!job.isCompleted && System.nanoTime() < end) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(1) }
    }
}

internal object NoTokens : TokenSource {
    override suspend fun token(): String = throw TokenError("TEST")
    override suspend fun delete() = throw TokenError("TEST")
}
