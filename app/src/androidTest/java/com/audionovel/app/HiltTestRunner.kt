package com.audionovel.app

import android.app.Application
import android.content.Context
import androidx.test.runner.AndroidJUnitRunner
import dagger.hilt.android.testing.HiltTestApplication

/**
 * Swaps the app's `@HiltAndroidApp` Application for Hilt's [HiltTestApplication] so
 * `@HiltAndroidTest` instrumented tests can inject. Wired via
 * `testInstrumentationRunner` in `build.gradle.kts`. Non-Hilt instrumented tests
 * (encoder, Room) are unaffected.
 */
class HiltTestRunner : AndroidJUnitRunner() {
    override fun newApplication(cl: ClassLoader?, className: String?, context: Context?): Application =
        super.newApplication(cl, HiltTestApplication::class.java.name, context)
}
