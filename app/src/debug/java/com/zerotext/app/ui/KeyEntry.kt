package com.zerotext.app.ui

import android.content.Context
import android.content.Intent
import com.zerotext.app.debug.DebugActivity

/** Debug variant: the key screen exists, so the cue can open it. */
fun openKeyEntry(context: Context) {
    context.startActivity(Intent(context, DebugActivity::class.java))
}
