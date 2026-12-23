package it.matcive.haframe

import android.app.admin.DevicePolicyManager
import android.content.Intent
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceScreen

/**
 * Impostazioni su più livelli: la pagina principale elenca le sezioni (res/xml/preferences.xml),
 * ogni sezione si apre in una nuova pagina; "indietro" torna all'elenco.
 */
class SettingsActivity : AppCompatActivity(), PreferenceFragmentCompat.OnPreferenceStartScreenCallback {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .replace(android.R.id.content, SettingsFragment())
                .commit()
        }
        supportFragmentManager.addOnBackStackChangedListener { updateTitle() }
        updateTitle()
        Insets.applySystemBars(findViewById(android.R.id.content), top = false)
    }

    /** Apre una sezione (PreferenceScreen annidata) in una nuova pagina. */
    override fun onPreferenceStartScreen(caller: PreferenceFragmentCompat, pref: PreferenceScreen): Boolean {
        val fragment = SettingsFragment().apply {
            arguments = Bundle().apply { putString(PreferenceFragmentCompat.ARG_PREFERENCE_ROOT, pref.key) }
        }
        supportFragmentManager.beginTransaction()
            .setCustomAnimations(android.R.anim.fade_in, android.R.anim.fade_out, android.R.anim.fade_in, android.R.anim.fade_out)
            .replace(android.R.id.content, fragment)
            .addToBackStack(pref.key)
            .commit()
        AppLog.i("Impostazioni: sezione ${pref.key}")
        return true
    }

    /** Freccia "Indietro" nella barra: torna alla sezione precedente o, dalla pagina principale, alla cornice. */
    override fun onSupportNavigateUp(): Boolean {
        if (supportFragmentManager.backStackEntryCount > 0) supportFragmentManager.popBackStack() else finish()
        return true
    }

    private fun updateTitle() {
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.setHomeActionContentDescription(
            if (supportFragmentManager.backStackEntryCount > 0) R.string.settings_back else R.string.pref_close)
        val n = supportFragmentManager.backStackEntryCount
        title = if (n == 0) getString(R.string.settings_title)
        else SECTION_TITLES[supportFragmentManager.getBackStackEntryAt(n - 1).name]?.let { getString(it) }
            ?: getString(R.string.settings_title)
    }

    companion object {
        /** Stesso indirizzo indicato nella Play Console (pagina docs/privacy/ pubblicata con GitHub Pages). */
        private const val PRIVACY_URL = "https://matcive.github.io/ha-frame/privacy/"

        private val SECTION_TITLES = mapOf(
            "screen_photos" to R.string.screen_photos,
            "screen_frame" to R.string.cat_frame,
            "screen_schedule" to R.string.cat_schedule,
            "screen_ha" to R.string.cat_ha,
            "screen_brightness" to R.string.cat_brightness,
            "screen_battery" to R.string.cat_battery,
            "screen_updates" to R.string.cat_updates,
            "screen_system" to R.string.cat_system,
            "screen_logs" to R.string.cat_logs,
        )
    }

    class SettingsFragment : PreferenceFragmentCompat() {

        override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
            Prefs(requireContext()).uploadPin      // genera il PIN foto al primo avvio
            setPreferencesFromResource(R.xml.preferences, rootKey)

            listOf("slide_interval", "transition_ms", "ha_idle_timeout", "charge_min", "charge_max", "web_port")
                .forEach { numeric(it) }
            pin("web_pin", secret = true, emptySummary = R.string.pref_web_pin_sum)
            pin("settings_pin", secret = true, emptySummary = R.string.pref_settings_pin_sum)
            pin("upload_pin", secret = false, emptySummary = R.string.pref_upload_pin_none)
            setupOpenMode()
            setupLanguage()
            setupBrightness()
            setupUpdates()
            setupImmich()
            setupHaBetweenPhotos()
            setupLogs()
            listOf("brightness_min", "brightness_max").forEach { numeric(it) }

            findPreference<EditTextPreference>("ha_token")?.apply {
                setOnBindEditTextListener {
                    it.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                }
                summaryProvider = Preference.SummaryProvider<EditTextPreference> { p ->
                    if (p.text.isNullOrBlank()) getString(R.string.not_set) else getString(R.string.token_set)
                }
            }

            action("action_schedule_photo") { openSchedule("photo") }
            action("action_schedule_screen") { openSchedule("screen") }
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
            action("action_about") { showAbout() }
            action("action_whats_new") { Changelog.showAll(requireActivity()) }
            findPreference<Preference>("action_whats_new")?.summary =
                getString(R.string.pref_whats_new_sum, BuildConfig.VERSION_NAME)
            findPreference<Preference>("action_about")?.summary =
                getString(R.string.about_summary, BuildConfig.VERSION_NAME)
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
                        append(getString(R.string.battery_status_fmt, s.level,
                            getString(if (s.plugged) R.string.battery_plugged else R.string.battery_unplugged)))
                        if (s.charging) append(getString(R.string.battery_charging))
                        if (s.lastAction.isNotEmpty()) append(getString(R.string.battery_last_action, s.lastAction))
                        if (s.lastError.isNotEmpty()) append(getString(R.string.battery_last_error, s.lastError))
                    }
                } ?: "—"
            setupOpenMode()   // un'app potrebbe essere stata installata/disinstallata nel frattempo
            updateScheduleSummaries()
            updateLogSummary()
            handler.post(statusRunnable)
        }

        override fun onPause() {
            handler.removeCallbacks(statusRunnable)
            super.onPause()
        }

        private val handler = android.os.Handler(android.os.Looper.getMainLooper())
        private val statusRunnable = object : Runnable {
            override fun run() {
                updateBrightnessStatus()
                updateUpdateStatus()
                updateImmichStatus()
                handler.postDelayed(this, 2000)
            }
        }

        private val cameraPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) toast(getString(R.string.camera_permission_denied))
            BrightnessController.restart()
        }

        // ------------------------------------------------------------ programmi settimanali

        private fun openSchedule(kind: String) =
            startActivity(Intent(requireContext(), ScheduleActivity::class.java).putExtra(ScheduleActivity.EXTRA_KIND, kind))

        private fun updateScheduleSummaries() {
            val p = Prefs(requireContext())
            val loc = androidx.core.os.ConfigurationCompat.getLocales(resources.configuration)[0] ?: java.util.Locale.getDefault()
            val names = java.text.DateFormatSymbols.getInstance(loc).shortWeekdays
            val first = (java.util.Calendar.getInstance(loc).firstDayOfWeek + 5) % 7 + 1
            val order = (0..6).map { (first - 1 + it) % 7 + 1 }
            fun summary(enabled: Boolean, s: WeeklySchedule, offRes: Int) = when {
                !enabled -> getString(R.string.schedule_disabled)
                s.isEmpty -> getString(R.string.schedule_empty)
                else -> s.summary({ names[it % 7 + 1].replaceFirstChar { c -> c.uppercase(loc) } }, order, getString(offRes))
            }
            findPreference<Preference>("action_schedule_photo")?.summary =
                summary(p.slideshowScheduleEnabled, p.photoSchedule, R.string.schedule_off_short_photo)
            findPreference<Preference>("action_schedule_screen")?.summary =
                summary(p.screenScheduleEnabled, p.screenSchedule, R.string.schedule_off_short_screen)
        }

        // ------------------------------------------------------------ Immich

        private fun setupImmich() {
            findPreference<EditTextPreference>("immich_url")?.apply {
                setOnBindEditTextListener { it.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI }
                summaryProvider = Preference.SummaryProvider<EditTextPreference> { p ->
                    p.text?.let { Immich.normalizeUrl(it) } ?: getString(R.string.not_set)
                }
                setOnPreferenceChangeListener { _, value ->
                    val v = value.toString()
                    val ok = v.isBlank() || Immich.normalizeUrl(v) != null
                    if (!ok) toast(getString(R.string.immich_err_url))
                    ok
                }
            }
            findPreference<EditTextPreference>("immich_key")?.apply {
                setOnBindEditTextListener {
                    it.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                }
                summaryProvider = Preference.SummaryProvider<EditTextPreference> { p ->
                    if (p.text.isNullOrBlank()) getString(R.string.not_set) else getString(R.string.token_set)
                }
            }
            action("action_immich_test") { testImmich() }
            action("action_immich_albums") { chooseImmichAlbums() }
            action("action_immich_sync") { Immich.syncAsync(requireContext()); updateImmichStatus() }
            updateImmichAlbumsSummary()
        }

        private fun immichError(e: Throwable?): String = when {
            e?.message == "url" -> getString(R.string.immich_err_url)
            e?.message == "key" -> getString(R.string.immich_err_key)
            e is Immich.ApiException && (e.code == 401 || e.code == 403) -> getString(R.string.immich_err_auth)
            else -> getString(R.string.immich_err, e?.message ?: e?.javaClass?.simpleName ?: "?")
        }

        private fun testImmich() {
            val pref = findPreference<Preference>("action_immich_test") ?: return
            val ctx = requireContext().applicationContext
            pref.summary = getString(R.string.immich_testing)
            Immich.background({ Immich.testConnection(ctx) }) { r ->
                if (!isAdded) return@background
                pref.summary = r.fold({ getString(R.string.immich_test_ok, it) }, { immichError(it) })
            }
        }

        private fun chooseImmichAlbums() {
            val ctx = requireContext().applicationContext
            toast(getString(R.string.immich_loading_albums))
            Immich.background({ Immich.albums(ctx) }) { r ->
                if (!isAdded) return@background
                val albums = r.getOrElse { toast(immichError(it)); return@background }
                if (albums.isEmpty()) { toast(getString(R.string.immich_no_albums)); return@background }
                val p = Prefs(ctx)
                val selected = albums.map { it.id in p.immichAlbums }.toBooleanArray()
                AlertDialog.Builder(requireContext())
                    .setTitle(R.string.pref_immich_albums)
                    .setMultiChoiceItems(
                        albums.map { getString(R.string.immich_album_fmt, it.name, it.count) }.toTypedArray(), selected
                    ) { _, which, checked -> selected[which] = checked }
                    .setPositiveButton(android.R.string.ok) { _, _ ->
                        val chosen = albums.filterIndexed { i, _ -> selected[i] }
                        p.sp.edit()
                            .putString("immich_album_names", chosen.joinToString(", ") { it.name })
                            .putString("immich_albums", chosen.joinToString(",") { it.id })
                            .apply()
                        updateImmichAlbumsSummary()
                    }
                    .setNegativeButton(android.R.string.cancel, null)
                    .show()
            }
        }

        private fun updateImmichAlbumsSummary() {
            findPreference<Preference>("action_immich_albums")?.summary =
                Prefs(requireContext()).immichAlbumNames.ifEmpty { getString(R.string.pref_immich_albums_none) }
        }

        private fun updateImmichStatus() {
            val pref = findPreference<Preference>("action_immich_sync") ?: return
            val ctx = requireContext()
            val p = Prefs(ctx)
            val count = Immich.list(ctx).size
            val last = p.immichLastSync
            pref.summary = when {
                !p.immichEnabled -> getString(R.string.immich_disabled)
                Immich.state == Immich.State.SYNCING -> getString(R.string.immich_syncing, Immich.progress)
                Immich.state == Immich.State.ERROR -> when (Immich.lastError) {
                    "url" -> getString(R.string.immich_err_url)
                    "key" -> getString(R.string.immich_err_key)
                    "auth" -> getString(R.string.immich_err_auth)
                    else -> getString(R.string.immich_err, Immich.lastError)
                }
                last == 0L -> getString(R.string.immich_status_never, count)
                else -> getString(R.string.immich_status, count,
                    android.text.format.DateUtils.getRelativeTimeSpanString(last, System.currentTimeMillis(),
                        android.text.format.DateUtils.MINUTE_IN_MILLIS)) +
                    (Immich.lastError.removePrefix("download:").toIntOrNull()
                        ?.let { "\n" + getString(R.string.immich_err_download, it) } ?: "")
            }
        }

        // ------------------------------------------------------------ Home Assistant tra le foto

        private fun setupHaBetweenPhotos() {
            val every = findPreference<ListPreference>("ha_every_photos") ?: return
            val seconds = findPreference<ListPreference>("ha_show_seconds")
            fun refresh(value: String = every.value ?: "0") {
                seconds?.isEnabled = value != "0"
                findPreference<PreferenceCategory>("cat_ha_between")?.summary =
                    if (Prefs(requireContext()).usesWebView) null else getString(R.string.pref_ha_every_webview_only)
            }
            every.setOnPreferenceChangeListener { _, v -> refresh(v.toString()); true }
            refresh()
        }

        // ------------------------------------------------------------ diagnostica e log

        private fun setupLogs() {
            action("action_log_send") { sendLog() }
            findPreference<Preference>("action_log_upload")?.isVisible = LogUpload.available(requireContext())
            findPreference<androidx.preference.SwitchPreferenceCompat>("log_crash_upload")?.apply {
                isVisible = LogUpload.available(requireContext())
                Prefs(requireContext()).sp.getString("crash_upload_last", null)?.let {
                    summary = getString(R.string.pref_log_crash_upload_sum) + "\n" + getString(R.string.pref_log_crash_upload_last, it)
                }
                // Attivazione solo dopo aver letto cosa viene inviato (GDPR).
                setOnPreferenceChangeListener { pref, value ->
                    if (value != true) return@setOnPreferenceChangeListener true
                    AlertDialog.Builder(requireContext())
                        .setTitle(R.string.pref_log_crash_upload)
                        .setMessage(R.string.log_crash_upload_confirm)
                        .setPositiveButton(android.R.string.ok) { _, _ -> (pref as androidx.preference.SwitchPreferenceCompat).isChecked = true }
                        .setNegativeButton(android.R.string.cancel, null)
                        .show()
                    false
                }
            }
            action("action_log_upload") { confirmUploadLog() }
            action("action_log_view") { showLog() }
            action("action_log_clear") {
                AlertDialog.Builder(requireContext())
                    .setMessage(R.string.log_clear_confirm)
                    .setPositiveButton(android.R.string.ok) { _, _ ->
                        AppLog.clear()
                        AppLog.i("Log eliminato dall'utente")
                        updateLogSummary()
                    }
                    .setNegativeButton(android.R.string.cancel, null)
                    .show()
            }
            findPreference<ListPreference>("log_level")?.setOnPreferenceChangeListener { _, _ ->
                handler.postDelayed({ if (isAdded) updateLogSummary() }, 300); true
            }
        }

        private fun updateLogSummary() {
            val pref = findPreference<Preference>("action_log_view") ?: return
            val files = AppLog.files()
            val kb = (AppLog.totalBytes() + 1023) / 1024
            pref.summary = if (files.isEmpty()) getString(R.string.log_empty)
            else resources.getQuantityString(R.plurals.log_size, files.size, files.size, kb)
        }

        /** Carica il log sul server di assistenza dopo una conferma (GDPR: solo su richiesta) e mostra il codice. */
        private fun confirmUploadLog() {
            AlertDialog.Builder(requireContext())
                .setTitle(R.string.pref_log_upload)
                .setMessage(R.string.log_upload_confirm)
                .setPositiveButton(R.string.log_upload_send) { _, _ -> uploadLog() }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }

        private fun uploadLog() {
            val ctx = requireContext().applicationContext
            toast(getString(R.string.log_uploading))
            Thread {
                val result = runCatching { LogUpload.upload(ctx) }
                activity?.runOnUiThread {
                    if (!isAdded) return@runOnUiThread
                    result.onSuccess { code ->
                        AlertDialog.Builder(requireContext())
                            .setTitle(R.string.log_upload_done_title)
                            .setMessage(getString(R.string.log_upload_done, code))
                            .setPositiveButton(android.R.string.ok, null)
                            .show()
                    }.onFailure { e ->
                        AppLog.w("Caricamento del log non riuscito", e)
                        toast(if ((e as? LogUpload.UploadException)?.reason == "too_many") getString(R.string.log_upload_too_many)
                            else getString(R.string.log_upload_error, e.message ?: e.javaClass.simpleName))
                    }
                }
            }.start()
        }

        /** Prepara il rapporto (in background: legge anche il log di sistema) e lo condivide. */
        private fun sendLog() {
            val ctx = requireContext().applicationContext
            toast(getString(R.string.log_preparing))
            Thread {
                val result = runCatching { Diagnostics.reportFile(ctx) }
                activity?.runOnUiThread {
                    if (!isAdded) return@runOnUiThread
                    val file = result.getOrElse {
                        AppLog.e("Preparazione del log non riuscita", it)
                        toast(getString(R.string.log_send_error, it.message ?: it.javaClass.simpleName)); return@runOnUiThread
                    }
                    val uri = androidx.core.content.FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", file)
                    val subject = getString(R.string.log_send_subject, BuildConfig.VERSION_NAME,
                        "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}")
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        putExtra(Intent.EXTRA_SUBJECT, subject)
                        putExtra(Intent.EXTRA_TEXT, getString(R.string.log_send_body))
                        if (BuildConfig.SUPPORT_EMAIL.isNotEmpty()) putExtra(Intent.EXTRA_EMAIL, arrayOf(BuildConfig.SUPPORT_EMAIL))
                        clipData = android.content.ClipData.newRawUri(file.name, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    try {
                        startActivity(Intent.createChooser(send, getString(R.string.pref_log_send)))
                        AppLog.i("Log condiviso (${file.length() / 1024} KB)")
                    } catch (e: android.content.ActivityNotFoundException) {
                        toast(getString(R.string.log_send_no_app))
                    }
                }
            }.start()
        }

        private fun showLog() {
            val text = AppLog.readAll().ifBlank { getString(R.string.log_empty) }
            // Solo la parte finale: i log più lunghi si inviano o si scaricano dalla pagina web.
            val tail = if (text.length > 30_000) "…\n" + text.takeLast(30_000) else text
            val pad = (12 * resources.displayMetrics.density).toInt()
            val view = TextView(requireContext()).apply {
                this.text = tail
                typeface = android.graphics.Typeface.MONOSPACE
                textSize = 11f
                setTextIsSelectable(true)
                setPadding(pad, pad, pad, pad)
            }
            val scroll = android.widget.ScrollView(requireContext()).apply { addView(view) }
            AlertDialog.Builder(requireContext())
                .setTitle(R.string.pref_log_view)
                .setView(scroll)
                .setPositiveButton(android.R.string.ok, null)
                .setNeutralButton(R.string.pref_log_send) { _, _ -> sendLog() }
                .show()
            scroll.post { scroll.fullScroll(android.view.View.FOCUS_DOWN) }
        }

        // ------------------------------------------------------------ aggiornamenti

        private fun setupUpdates() {
            val ctx = requireContext()
            findPreference<Preference>("screen_updates")?.isVisible = Updater.enabled
            if (!Updater.enabled) return
            findPreference<EditTextPreference>("update_url")?.apply {
                setOnBindEditTextListener {
                    it.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
                    if (it.text.isEmpty()) it.setText(BuildConfig.UPDATE_URL)
                }
                summaryProvider = Preference.SummaryProvider<EditTextPreference> {
                    Updater.manifestUrl(Prefs(ctx)).ifEmpty { getString(R.string.update_url_missing) }
                }
            }
            action("action_update_check") { onUpdateClick() }
            // "Installa con root": attivabile solo se il tablet ha davvero il root.
            findPreference<androidx.preference.SwitchPreferenceCompat>("update_use_root")?.setOnPreferenceChangeListener { pref, value ->
                if (value != true) return@setOnPreferenceChangeListener true
                toast(getString(R.string.root_checking))
                Thread {
                    val ok = RootShell.isAvailable(force = true)
                    activity?.runOnUiThread {
                        if (!ok) {
                            (pref as androidx.preference.SwitchPreferenceCompat).isChecked = false
                            toast(getString(R.string.root_not_available))
                        } else toast(getString(R.string.root_ok))
                        updateUpdateStatus()
                    }
                }.start()
                true
            }
            action("action_update_method") { showDeviceOwnerHelp() }
            action("action_device_owner_clear") { clearDeviceOwner() }
        }

        private fun onUpdateClick() {
            val ctx = requireContext()
            val r = Updater.release
            if (r != null && Updater.state in setOf(Updater.State.AVAILABLE, Updater.State.READY, Updater.State.ERROR)) {
                showUpdateDialog(r); return
            }
            Updater.checkNow(ctx) { found ->
                if (!isAdded) return@checkNow
                if (found != null) showUpdateDialog(found)
                else if (Updater.state == Updater.State.UP_TO_DATE) toast(getString(R.string.update_none, BuildConfig.VERSION_NAME))
            }
        }

        private fun showUpdateDialog(r: Updater.Release) {
            val msg = buildString {
                append(getString(R.string.update_dialog_versions, BuildConfig.VERSION_NAME, r.versionName))
                if (r.notes.isNotBlank()) append("\n\n").append(r.notes)
                if (!Updater.isSilent(requireContext())) append("\n\n").append(getString(R.string.update_dialog_confirm_hint))
            }
            AlertDialog.Builder(requireContext())
                .setTitle(getString(R.string.update_available_title, r.versionName))
                .setMessage(msg)
                .setPositiveButton(R.string.update_install) { _, _ -> Updater.downloadAndInstall(requireContext()) }
                .setNegativeButton(R.string.update_later, null)
                .show()
        }

        private fun updateUpdateStatus() {
            if (!Updater.enabled) return
            val ctx = requireContext()
            val v = BuildConfig.VERSION_NAME
            val r = Updater.release
            findPreference<Preference>("action_update_check")?.summary = when (Updater.state) {
                Updater.State.CHECKING -> getString(R.string.update_checking)
                Updater.State.UP_TO_DATE -> getString(R.string.update_none, v)
                Updater.State.AVAILABLE, Updater.State.READY -> getString(R.string.update_available, r?.versionName ?: "?")
                Updater.State.DOWNLOADING -> getString(R.string.update_chip_downloading, Updater.progress)
                Updater.State.INSTALLING -> getString(R.string.update_chip_installing)
                Updater.State.WAITING_CONFIRM -> getString(R.string.update_waiting_confirm)
                Updater.State.ERROR -> when (Updater.lastError) {
                    "no_url" -> getString(R.string.update_url_missing)
                    "install_permission" -> getString(R.string.update_err_permission)
                    "sha256_mismatch", "invalid_apk" -> getString(R.string.update_err_invalid)
                    "root_not_available", "root_timeout" -> getString(R.string.root_not_available)
                    else -> getString(R.string.update_err, Updater.lastError)
                }
                Updater.State.IDLE -> getString(R.string.update_installed, v)
            }
            val method = Updater.installMethod(ctx)
            findPreference<Preference>("action_update_method")?.summary = getString(when (method) {
                "device_owner" -> R.string.update_method_owner
                "root" -> R.string.update_method_root
                else -> R.string.update_method_prompt
            })
            findPreference<Preference>("action_device_owner_clear")?.isVisible = method == "device_owner"
        }

        private fun showDeviceOwnerHelp() {
            AlertDialog.Builder(requireContext())
                .setTitle(R.string.update_owner_help_title)
                .setMessage(getString(R.string.update_owner_help, requireContext().packageName))
                .setPositiveButton(android.R.string.ok, null)
                .show()
        }

        @Suppress("DEPRECATION")
        private fun clearDeviceOwner() {
            val ctx = requireContext()
            AlertDialog.Builder(ctx)
                .setMessage(R.string.pref_device_owner_clear_sum)
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    val dpm = ctx.getSystemService(DevicePolicyManager::class.java)
                    try { dpm.clearDeviceOwnerApp(ctx.packageName) } catch (e: Exception) { toast(e.message ?: "error") }
                    updateUpdateStatus()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }

        // ------------------------------------------------------------ luminosità

        private fun setupBrightness() {
            val ctx = requireContext()
            val hasSensor = BrightnessController.hasLightSensor(ctx)
            findPreference<ListPreference>("brightness_mode")?.apply {
                entries = arrayOf(
                    getString(R.string.bright_off),
                    getString(R.string.bright_auto),
                    getString(R.string.bright_sensor) + if (hasSensor) "" else getString(R.string.bright_no_sensor_suffix),
                    getString(R.string.bright_camera),
                    getString(R.string.bright_ha)
                )
                entryValues = arrayOf("off", "auto", "sensor", "camera", "ha")
                summaryProvider = ListPreference.SimpleSummaryProvider.getInstance()
                setOnPreferenceChangeListener { _, value ->
                    val needsCamera = value == "camera" || (value == "auto" && !hasSensor)
                    if (needsCamera && !BrightnessController.hasCameraPermission(ctx)) {
                        cameraPermission.launch(android.Manifest.permission.CAMERA)
                    }
                    true
                }
            }
            findPreference<EditTextPreference>("brightness_ha_entity")?.summaryProvider =
                Preference.SummaryProvider<EditTextPreference> { p ->
                    getString(R.string.pref_brightness_entity_sum, p.text?.ifBlank { null } ?: "sun.sun")
                }
        }

        private fun updateBrightnessStatus() {
            val pref = findPreference<Preference>("action_brightness_status") ?: return
            val ctx = requireContext()
            val p = Prefs(ctx)
            val target = BrightnessController.target()
            val lux = BrightnessController.lastLux
            val err = BrightnessController.lastError
            pref.summary = when {
                BrightnessController.override != null ->
                    getString(R.string.bright_status_override, Math.round((target ?: 0f) * 100))
                p.brightnessMode == "off" -> getString(R.string.bright_off)
                p.brightnessMode == "sensor" && !BrightnessController.hasLightSensor(ctx) ->
                    getString(R.string.bright_status_no_sensor)
                err.isNotEmpty() && lux == null -> when (err) {
                    "camera_permission", "no_source" -> getString(R.string.camera_permission_denied)
                    "no_sensor" -> getString(R.string.bright_status_no_sensor)
                    "token" -> getString(R.string.charge_err_token)
                    else -> getString(R.string.bright_status_error, err)
                }
                lux != null && target != null -> getString(
                    R.string.bright_status,
                    if (lux < 10) String.format(java.util.Locale.ROOT, "%.1f", lux) else Math.round(lux).toString(),
                    getString(when (BrightnessController.lastSource) {
                        "camera" -> R.string.bright_src_camera
                        "ha" -> R.string.bright_src_ha
                        else -> R.string.bright_src_sensor
                    }),
                    Math.round(target * 100)
                )
                else -> getString(R.string.bright_status_none)
            }
        }

        /** "Al tocco apri con": browser integrato, browser predefinito e solo le app installate. */
        private fun setupOpenMode() {
            val pref = findPreference<ListPreference>("open_mode") ?: return
            val ctx = requireContext()
            val apps = BrowserApps.installed(ctx)
            pref.entries = (listOf(getString(R.string.open_webview), getString(R.string.open_default_browser)) +
                apps.map { it.label }).toTypedArray()
            pref.entryValues = (listOf("webview", "browser") + apps.map { it.target }).toTypedArray()
            // Valore salvato non più valido (es. Kiosk Browser disinstallato): torno al browser integrato.
            val current = Prefs(ctx).openTarget
            val valid = if (current in pref.entryValues.map { it.toString() }) current else "webview"
            if (pref.value != valid) pref.value = valid   // scrive solo se serve (evita di ricaricare HA)
            pref.summaryProvider = ListPreference.SimpleSummaryProvider.getInstance()
        }

        private fun setupLanguage() {
            val pref = findPreference<ListPreference>("app_language") ?: return
            pref.entries = AppLanguage.SUPPORTED.map {
                if (it.isEmpty()) getString(R.string.lang_system) else AppLanguage.nativeName(it)
            }.toTypedArray()
            pref.entryValues = AppLanguage.SUPPORTED.toTypedArray()
            pref.value = AppLanguage.current().takeIf { it in AppLanguage.SUPPORTED } ?: ""
            pref.summaryProvider = ListPreference.SimpleSummaryProvider.getInstance()
            pref.setOnPreferenceChangeListener { _, value ->
                AppLanguage.set(value.toString())   // l'activity viene ricreata nella nuova lingua
                true
            }
        }

        /** PIN numerico da 4 a 8 cifre (vuoto = disattivato). */
        private fun pin(key: String, secret: Boolean, emptySummary: Int) {
            findPreference<EditTextPreference>(key)?.apply {
                setOnBindEditTextListener {
                    it.inputType = InputType.TYPE_CLASS_NUMBER or
                        (if (secret) InputType.TYPE_NUMBER_VARIATION_PASSWORD else 0)
                    it.setSelection(it.text.length)
                }
                summaryProvider = Preference.SummaryProvider<EditTextPreference> { p ->
                    val v = p.text?.trim().orEmpty()
                    when {
                        v.isEmpty() -> getString(emptySummary)
                        key == "upload_pin" -> getString(R.string.pref_upload_pin_sum, v)
                        else -> "••••"
                    }
                }
                setOnPreferenceChangeListener { _, value ->
                    val v = value.toString().trim()
                    val ok = v.isEmpty() || (v.length in 4..8 && v.all { it.isDigit() })
                    if (!ok) toast(getString(R.string.invalid_pin))
                    ok
                }
            }
        }

        private fun numeric(key: String) {
            findPreference<EditTextPreference>(key)?.apply {
                setOnBindEditTextListener {
                    it.inputType = InputType.TYPE_CLASS_NUMBER
                    it.setSelection(it.text.length)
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

        /** Apre l'elenco di sistema (senza permessi speciali, compatibile con le regole del Play Store). */
        private fun requestIgnoreBatteryOptimizations() {
            val ctx = requireContext()
            val pm = ctx.getSystemService(PowerManager::class.java)
            if (pm.isIgnoringBatteryOptimizations(ctx.packageName)) {
                toast(getString(R.string.battery_opt_ok)); return
            }
            try {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                toast(getString(R.string.battery_opt_hint))
            } catch (e: Exception) {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            }
        }

        private fun testCharge(enable: Boolean) {
            val svc = FrameService.instance ?: return toast(getString(R.string.service_not_running))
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
            val pin = Prefs(ctx).uploadPin
            view.findViewById<TextView>(R.id.qr_url).text =
                if (pin.isEmpty()) url else url + "\n" + getString(R.string.qr_dialog_pin, pin)
            AlertDialog.Builder(ctx)
                .setTitle(R.string.qr_dialog_title)
                .setView(view)
                .setPositiveButton(android.R.string.ok, null)
                .show()
        }

        /** Informazioni: versione, licenza GPL-3.0, codice sorgente e librerie usate. */
        private fun showAbout() {
            val ctx = requireContext()
            val repo = "https://github.com/MatCive/ha-frame"
            val guide = if (AppLanguage.current().ifEmpty { java.util.Locale.getDefault().language } == "it")
                "$repo/blob/main/TESTING.it.md" else "$repo/blob/main/TESTING.md"
            val html = buildString {
                append("<b>").append(getString(R.string.about_version, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE))
                append("</b><br>").append(getString(if (Updater.enabled) R.string.about_variant_sideload else R.string.about_variant_play))
                append("<br><br>").append(getString(R.string.about_description))
                append("<br><br>").append(getString(R.string.about_license))
                append("<br><br>• <a href=\"$repo\">").append(getString(R.string.about_source)).append("</a>")
                append("<br>• <a href=\"$repo/blob/main/LICENSE\">").append(getString(R.string.about_license_link)).append("</a>")
                // La guida per i tester spiega come installare l'APK: nella variante Play non va mostrata.
                if (Updater.enabled)
                    append("<br>• <a href=\"$guide\">").append(getString(R.string.about_guide)).append("</a>")
                append("<br>• <a href=\"$PRIVACY_URL\">").append(getString(R.string.about_privacy)).append("</a>")
                append("<br>• <a href=\"$repo/issues/new/choose\">").append(getString(R.string.about_report)).append("</a>")
                append("<br><br><b>").append(getString(R.string.about_libraries)).append("</b><br>")
                append("AndroidX, Kotlin — Apache 2.0<br>ZXing — Apache 2.0<br>NanoHTTPD — BSD 3-Clause")
                append("<br><br><small>").append(getString(R.string.about_not_affiliated)).append("</small>")
            }
            val pad = (20 * resources.displayMetrics.density).toInt()
            val text = TextView(ctx).apply {
                this.text = androidx.core.text.HtmlCompat.fromHtml(html, androidx.core.text.HtmlCompat.FROM_HTML_MODE_LEGACY)
                movementMethod = android.text.method.LinkMovementMethod.getInstance()
                setPadding(pad, pad / 2, pad, 0)
                textSize = 15f
            }
            AlertDialog.Builder(ctx)
                .setTitle(R.string.app_name)
                .setView(android.widget.ScrollView(ctx).apply { addView(text) })
                .setPositiveButton(android.R.string.ok, null)
                .show()
        }

        private fun toast(msg: String) = Toast.makeText(requireContext(), msg, Toast.LENGTH_LONG).show()
    }
}
