package ro.latimp.app.agenda

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ro.latimp.app.ui.LtTheme
import ro.latimp.app.ui.Shell
import ro.latimp.core.LtState

private val NOW = LocalDateTime.of(2026, 12, 16, 10, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

/** Numele zilelor: cu litere mici doar în română; engleza rămâne „Saturday”. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-w360dp-h2400dp") // bara plutește peste conținut: ecran înalt, fără derulare
class EnglishDaysTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun dayNameCasing() {
        assertEquals("Saturday", dayName(6, java.util.Locale.ENGLISH))
        assertEquals("sâmbătă", dayName(6, java.util.Locale("ro")))
    }

    @Test fun snoozeTipAndToastKeepEnglishCapital() {
        val st = LtState.parse("""{"items":[{"id":"d1","g":"per","t":"prog","n":"Dentist","d":"2026-12-23"}],"cars":[],"nt":{"d":7},"hab":[[6,10],[6,10],[6,10]]}""")
        rule.setContent { LtTheme { Shell(st, LocalDate.of(2026, 12, 16), clock = { NOW }) } }
        rule.onNodeWithTag("more_d1").performScrollTo().performClick(); rule.onNodeWithTag("more_snooze").performClick()
        rule.onNodeWithText("You usually get things done on Saturday around 10:00.").assertExists()
        rule.onNodeWithText("Saturday, 10:00").performClick()
        rule.onNodeWithText("I'll remind you: Saturday, 10:00").assertExists()
    }
}
