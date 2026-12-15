package com.zerotext.app.ui

import android.content.Context

/**
 * Release variant: there is no key screen to open, so the cue never appears and the tap does
 * nothing. The release APK is the demo build, with no key entry and no development surface.
 */
fun openKeyEntry(context: Context) {
    // Nothing to open in a release build.
}
