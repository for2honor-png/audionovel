package com.audionovel.app

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

/**
 * Hilt application root. The WorkManager [androidx.work.Configuration.Provider]
 * wiring (for `@HiltWorker`) lands in M5 alongside the generation worker.
 */
@HiltAndroidApp
class AudioNovelApplication : Application()
