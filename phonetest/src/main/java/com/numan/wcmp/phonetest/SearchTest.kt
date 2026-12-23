package com.numan.wcmp.phonetest

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import com.numan.wcmp.phonetest.Phone.back
import com.numan.wcmp.phonetest.Phone.fact
import com.numan.wcmp.phonetest.Phone.find
import com.numan.wcmp.phonetest.Phone.front
import com.numan.wcmp.phonetest.Phone.giveUp
import com.numan.wcmp.phonetest.Phone.openNotes
import com.numan.wcmp.phonetest.Phone.openTab
import com.numan.wcmp.phonetest.Phone.scrollTo
import com.numan.wcmp.phonetest.Phone.sees
import com.numan.wcmp.phonetest.Phone.setUpWcmp
import com.numan.wcmp.phonetest.Phone.tap
import com.numan.wcmp.phonetest.Phone.text
import com.numan.wcmp.phonetest.Phone.textWith
import com.numan.wcmp.phonetest.Phone.waitForLock
import com.numan.wcmp.phonetest.Phone.waitUntil
import java.util.regex.Pattern
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SearchTest {

    @get:Rule
    val phone = PhoneRule()

    @Before
    fun setUp() = setUpWcmp()

    private val count = By.text(Pattern.compile("\\d+ entr(y|ies)"))

    private fun leaveATry() {
        openNotes()
        waitForLock()
        giveUp()
        waitUntil("the phone's home screen", 12) { "launcher" in front().lowercase() }
    }

    private fun search(words: String) {
        openTab("Activity")
        tap(By.desc("Search"))
        // Filled in as a whole, like the search for apps
        find(By.clazz("android.widget.EditText")).text = words
        SystemClock.sleep(1000)
    }

    @Test
    fun aSavedSearchSaysHowMuchIsNew() {
        leaveATry()
        search("secret left")
        val before = find(count).text
        scrollTo(text("Save this search")).click()
        find(text("Remove from saved searches"))
        back()

        val saved = textWith("secret left")
        find(saved)
        assertFalse("What the owner just saw is called new", sees(text("1 new"), 1))
        leaveATry()
        openTab("Activity")
        find(text("1 new"))
        Phone.picture("a-saved-search")

        tap(saved)
        val after = find(count).text
        fact("The search found $before, and after another try $after")
        assertTrue("It doesn't find the new one", after != before)
        find(text("Left Secret notes without unlocking it"))
        back()
        find(saved)
        waitUntil("the new mark going away") { !sees(text("1 new")) }

        tap(saved)
        scrollTo(text("Remove from saved searches")).click()
        find(text("Save this search"))
        back()
        waitUntil("the saved search being gone") { !sees(saved) }
    }

    @Test
    fun aSearchWithoutAnswerSaysSo() {
        search("nobody ever typed this")
        find(text("Nothing found"))
        tap(text("Start again"))
        find(count)
        // To an entry, and back to the search
        scrollTo(text("Left Secret notes without unlocking it")).click()
        scrollTo(text("Delete"))
        back()
        find(By.clazz("android.widget.EditText"))
        scrollTo(count)
    }

    @Test
    fun aWeekAndAMonthOpenAsAReport() {
        leaveATry()
        openTab("Home")
        scrollTo(textWith("that didn't get in.")).click()
        find(count)
        fact("The week as a report:\n" + Phone.screenText())
        back()
        scrollTo(textWith("that didn't get in."))

        openTab("Activity")
        tap(text("Reports"))
        tap(text("Last 30 days"))
        find(count)
        fact("The month as a report:\n" + Phone.screenText())
    }
}
