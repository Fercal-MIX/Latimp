package ro.latimp.app

import ro.latimp.app.remind.TokenError
import ro.latimp.app.remind.TokenSource

/** Aplicația testelor Robolectric (`robolectric.properties`): fără sursa ei de tokenuri, un test nu are niciuna. Firebase nu e atins. */
class TestApp : LatimpApp() {
    init { AppCore.tokensFor = { NoTokens } }
}

internal object NoTokens : TokenSource {
    override suspend fun token(): String = throw TokenError("TEST")
    override suspend fun delete() = throw TokenError("TEST")
}
