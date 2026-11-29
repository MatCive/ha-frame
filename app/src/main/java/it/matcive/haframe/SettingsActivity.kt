package it.matcive.haframe

import android.app.admin.DevicePolicyManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.EditTextPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat

class SettingsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .replace(android.R.id.content, SettingsFragment())
                .commit()
        }
    }

    class SettingsFragment : PreferenceFragmentCompat() {

        override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
            setPreferencesFromResource(R.xml.preferences, rootKey)

            listOf("slide_interval", "transition_ms", "ha_idle_timeout", "charge_min", "charge_max", "web_port")
                .forEach { numeric(it) }
            listOf("web_pin", "settings_pin").forEach { numeric(it, password = true) }
            listOf("slideshow_start", "slideshow_end", "screen_on", "screen_off").forEach { time(it) }

            findPreference<EditTextPreference>("ha_token")?.apply {
                setOnBindEditTextListener {
                    it.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                }
                summaryProvider = Preference.SummaryProvider<EditTextPreference> { p ->
                    if (p.text.isNullOrBlank()) getString(R.string.not_set) else getString(R.string.token_set)
                }
            }

            action("action_setup") { startActivity(Intent(requireContext(), SetupActivity::class.java)) }
            action("action_upload_qr") { showUploadQr() }
            action("action_upload_info") { showUploadQr() }
            action("action_admin") { requestAdmin() }
            action("action_home") { startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) }
            action("action_battery_opt") { requestIgnoreBatteryOptimizations() }
            action("action_test_off") {
                if (!ScreenController.turnOff(requireContext()))
                    toast(getString(R.string.sleep_no_admin))
            }
            action("action_test_charge_on") { testCharge(true) }
            action("action_test_charge_off") { testCharge(false) }
            action("action_close") { requireActivity().finish() }
        }

        override fun onResume() {
            super.onResume()
            val ctx = requireContext()
            findPreference<Preference>("action_upload_info")?.summary =
                FrameService.uploadUrl(ctx) ?: getString(R.string.no_network)
            findPreference<Preference>("action_admin")?.summary = getString(
                if (ScreenController.isAdminActive(ctx)) R.string.admin_on else R.string.admin_off
            )
            findPreference<Preference>("action_battery_status")?.summary =
                FrameService.instance?.charge?.status?.let { s ->
                    buildString {
                        append("${s.level}% · ")
                        append(if (s.plugged) "collegato" else "non collegato")
                        if (s.charging) append(" · in carica")
                        if (s.lastAction.isNotEmpty()) append("\nUltimo comando: ${s.lastAction}")
                        if (s.lastError.isNotEmpty()) append("\nErrore: ${s.lastError}")
                    }
                } ?: "—"
        }

        private fun numeric(key: String, password: Boolean = false) {
            findPreference<EditTextPreference>(key)?.apply {
                setOnBindEditTextListener {
                    it.inputType = InputType.TYPE_CLASS_NUMBER or
                        (if (password) InputType.TYPE_NUMBER_VARIATION_PASSWORD else 0)
                    it.setSelection(it.text.length)
                }
                if (password) summaryProvider = Preference.SummaryProvider<EditTextPreference> { p ->
                    if (p.text.isNullOrBlank()) getString(R.string.not_set) else "••••"
                }
            }
        }

        private fun time(key: String) {
            findPreference<EditTextPreference>(key)?.apply {
                setOnBindEditTextListener {
                    it.inputType = InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_TIME
                    it.setSelection(it.text.length)
                }
                setOnPreferenceChangeListener { _, value ->
                    val ok = Schedule.isValid(value.toString())
                    if (!ok) toast(getString(R.string.invalid_time))
                    ok
                }
            }
        }

        private fun action(key: String, block: () -> Unit) {
            findPreference<Preference>(key)?.setOnPreferenceClickListener { block(); true }
        }

        private fun requestAdmin() {
            val ctx = requireContext()
            if (ScreenController.isAdminActive(ctx)) { toast(getString(R.string.admin_on)); return }
            startActivity(Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
                putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, ScreenController.adminComponent(ctx))
                putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, getString(R.string.admin_explanation))
            })
        }

        private fun requestIgnoreBatteryOptimizations() {
            val ctx = requireContext()
            val pm = ctx.getSystemService(PowerManager::class.java)
            if (pm.isIgnoringBatteryOptimizations(ctx.packageName)) {
                toast(getString(R.string.battery_opt_ok)); return
            }
            try {
                startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                    .setData(Uri.parse("package:${ctx.packageName}")))
            } catch (e: Exception) {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
        }

        private fun testCharge(enable: Boolean) {
            val svc = FrameService.instance ?: return toast("Servizio non attivo")
            val p = Prefs(requireContext())
            if (p.chargeMode == "off") return toast(getString(R.string.charge_mode_off))
            svc.charge.apply(p, enable)
            toast(getString(R.string.command_sent))
        }

        private fun showUploadQr() {
            val ctx = requireContext()
            val url = FrameService.uploadUrl(ctx) ?: return toast(getString(R.string.no_network))
            val view = layoutInflater.inflate(R.layout.dialog_qr, null)
            view.findViewById<ImageView>(R.id.qr_image).setImageBitmap(QrCode.bitmap(url, 600))
            view.findViewById<TextView>(R.id.qr_url).text = url
            AlertDialog.Builder(ctx)
                .setTitle(R.string.qr_dialog_title)
                .setView(view)
                .setPositiveButton(android.R.string.ok, null)
                .show()
        }

        private fun toast(msg: String) = Toast.makeText(requireContext(), msg, Toast.LENGTH_LONG).show()
    }
}
