package com.rakshachetna.app.emergency

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent

internal fun openPhoneDialer(context: Context): Boolean = try {
    context.startActivity(Intent(Intent.ACTION_DIAL))
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: SecurityException) {
    false
}
