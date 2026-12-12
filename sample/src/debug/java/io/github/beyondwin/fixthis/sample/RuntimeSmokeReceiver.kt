package io.github.beyondwin.fixthis.sample

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/** Emit only the fixed test header in the sample process captured by the PID filter. */
class RuntimeSmokeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Log.i("FixThisRuntimeSmoke", "StudioProbe Authorization: Bearer fixthis-runtime-secret-7f3a")
        resultCode = Activity.RESULT_OK
    }
}
