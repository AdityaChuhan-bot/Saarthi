package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read app name and neutral greetings without hardcoded demo name`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Saarthi", context.getString(R.string.app_name))

        val neutralEvening = context.getString(R.string.greeting_evening_neutral)
        assertEquals("Good evening.", neutralEvening)
        assertFalse(neutralEvening.contains("Aarav", ignoreCase = true))

        val personalizedMorning = context.getString(R.string.greeting_morning_named, "Aditya")
        assertEquals("Good morning, Aditya", personalizedMorning)
    }
}
