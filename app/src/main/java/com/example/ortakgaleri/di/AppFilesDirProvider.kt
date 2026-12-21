package com.example.ortakgaleri.di

import android.content.Context
import java.io.File

/**
 * Provides the app's private files directory.
 *
 * Backend wiring depends on this tiny abstraction instead of `android.content.Context`
 * directly, so `BackendModule` can be unit-tested on a plain JVM with a fake provider
 * (no MockK/Android stub needed). The Android implementation lives in `:app/di`; Hilt
 * binds it in [BackendModule.provideAppFilesDirProvider].
 */
fun interface AppFilesDirProvider {
    fun filesDir(): File
}

/** Android implementation backed by `Context.filesDir` (typically `filesDir/`). */
class AndroidAppFilesDirProvider(
    private val context: Context,
) : AppFilesDirProvider {
    override fun filesDir(): File = context.filesDir
}
