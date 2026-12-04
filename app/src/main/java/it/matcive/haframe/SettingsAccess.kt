package it.matcive.haframe

import android.app.Activity
import android.content.Intent
import android.text.InputType
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AlertDialog

/** Apre le impostazioni chiedendo il PIN impostazioni, se impostato. */
object SettingsAccess {
    fun open(activity: Activity, from: String) {
        val pin = Prefs(activity).settingsPin
        Diagnostics.log("open settings from $from (settingsPin=${pin.isNotEmpty()})")
        if (pin.isEmpty()) { activity.startActivity(Intent(activity, SettingsActivity::class.java)); return }
        val input = EditText(activity).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            hint = activity.getString(R.string.pin_hint)
        }
        AlertDialog.Builder(activity)
            .setTitle(R.string.settings_title)
            .setView(input)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                if (input.text.toString() == pin) activity.startActivity(Intent(activity, SettingsActivity::class.java))
                else {
                    AppLog.w("Impostazioni: PIN errato")
                    Toast.makeText(activity, R.string.pin_wrong, Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }
}
