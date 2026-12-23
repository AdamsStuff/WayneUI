package app.waynephone.ui

import android.app.Activity
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import app.waynephone.AppLauncher
import app.waynephone.data.Need
import app.waynephone.data.Needs
import app.waynephone.data.UnreadStore

/**
 * Fixes a missing [Need] in the fewest taps: Android's own Allow dialog when it will still show
 * one, otherwise straight to the settings page with the switch. [onDone] runs after a dialog.
 */
@Composable
fun rememberNeedFixer(onDone: () -> Unit = {}): (Need) -> Unit {
    val context = LocalContext.current
    val asked = remember { mutableStateOf<Array<String>>(emptyArray()) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val stillOff = asked.value.filter { !Needs.granted(context, it) }
        // Android didn't show the dialog (it was refused before): open App info instead.
        val activity = context as? Activity
        if (stillOff.isNotEmpty() && result.values.none { it } &&
            stillOff.none { activity?.shouldShowRequestPermissionRationale(it) == true }
        ) AppLauncher.start(context, Needs.appInfo(context))
        onDone()
    }
    return { need ->
        if (need == Need.MESSAGES) {
            if (!AppLauncher.start(context, UnreadStore.accessSettings(context))) {
                AppLauncher.start(context, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
        } else if (need == Need.APP_NOTIFICATIONS) {
            // That app's own notification page, with the switch on top.
            Needs.silenced(context)?.let {
                AppLauncher.start(context, Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, it))
            }
        } else {
            asked.value = Needs.permissions(need)
            ask.launch(asked.value)
        }
    }
}
