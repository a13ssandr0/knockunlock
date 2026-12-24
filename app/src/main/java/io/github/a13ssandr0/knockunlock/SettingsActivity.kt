// Copyright (C) 2026 Alessandro Campolo
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.a13ssandr0.knockunlock

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.addCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.IntentCompat
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import io.github.a13ssandr0.knockunlock.data.Backup
import io.github.a13ssandr0.knockunlock.data.DeviceStore
import io.github.a13ssandr0.knockunlock.data.SessionLock
import io.github.a13ssandr0.knockunlock.data.TileConfigStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/** The app settings, also reachable from the system's app info page. */
class SettingsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge() // same layout on every Android version
        setContentView(R.layout.activity_settings)
        setSupportActionBar(findViewById(R.id.toolbar))
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction().replace(R.id.settings, SettingsFragment()).commit()
        }
        // Opened by "Open with" or "Share" we are in the other app's task: going back must lead into our app.
        // An app already open keeps its main screen.
        if (intent.action == Intent.ACTION_VIEW || intent.action == Intent.ACTION_SEND) {
            onBackPressedDispatcher.addCallback(this) {
                startActivity(
                    Intent(this@SettingsActivity, MainActivity::class.java).addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP
                    )
                )
                finish()
            }
        }
    }

    override fun onSupportNavigateUp(): Boolean {
        onBackPressedDispatcher.onBackPressed() // the arrow and the system back do the same
        return true
    }
}

class SettingsFragment : PreferenceFragmentCompat() {
    private val store by lazy { DeviceStore.get(requireContext()) }
    private var exportPassphrase: String? = null // kept only while the file is being picked

    private val createFile = registerForActivityResult(CreateDocument("application/octet-stream")) { uri ->
        val passphrase = exportPassphrase
        exportPassphrase = null
        if (uri != null) export(uri, passphrase)
    }
    private val openFile = registerForActivityResult(OpenDocument()) { uri ->
        if (uri != null) open(uri)
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.settings, rootKey)
        onClick("tiles") {
            startActivity(
                Intent(requireContext(), MainActivity::class.java)
                    .putExtra(MainActivity.EXTRA_ROUTE, MainActivity.ROUTE_TILES)
            )
        }
        onClick("export") {
            askPassphrase(R.string.menu_export, isNew = true) {
                exportPassphrase = it
                createFile.launch("knockunlock-backup.dctl")
            }
        }
        onClick("import") { openFile.launch(arrayOf("*/*")) }
        findPreference<Preference>("version")?.summary =
            requireContext().packageManager.getPackageInfo(requireContext().packageName, 0).versionName
        // Only the first time: not again when the screen is recreated.
        if (savedInstanceState == null) sharedFile(requireActivity().intent)?.let(::open)
    }

    /** The file received from "Open with" or "Share". Only content addresses: never a path of our own files. */
    private fun sharedFile(intent: Intent): Uri? = when (intent.action) {
        Intent.ACTION_VIEW -> intent.data
        Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
        else -> null
    }?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT }

    override fun onResume() {
        super.onResume()
        findPreference<Preference>("export")?.isEnabled = store.devices.value.isNotEmpty()
    }

    private fun onClick(key: String, action: () -> Unit) {
        findPreference<Preference>(key)?.setOnPreferenceClickListener { action(); true }
    }

    private fun message(text: String) = Toast.makeText(requireContext(), text, Toast.LENGTH_LONG).show()

    private fun export(uri: Uri, passphrase: String?) {
        val resolver = requireContext().contentResolver
        // The picker has already created the file: do not leave an empty one behind.
        fun fail(reason: String) {
            runCatching { DocumentsContract.deleteDocument(resolver, uri) }
            message(reason)
        }
        if (passphrase == null) return fail(getString(R.string.backup_failed))
        // Asked after the picker: the credentials can be read only for a few seconds after it.
        BiometricGate.ask(
            requireActivity(), getString(R.string.auth_subtitle_export),
            onOk = {
                val devices = runCatching { store.devices.value.map { store.getWithSecrets(it.id).getOrThrow() } }
                lifecycleScope.launch {
                    runCatching {
                        val tiles = TileConfigStore(requireContext())
                        val content = Backup.Content(
                            devices.getOrThrow(),
                            (0 until TileConfigStore.COUNT).associateWith { tiles.get(it) }.filterValues { it.isNotEmpty() },
                        )
                        withContext(Dispatchers.IO) {
                            val bytes = Backup.encrypt(content, passphrase)
                            checkNotNull(resolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
                        }
                        content.devices.size
                    }.onSuccess { message(getString(R.string.backup_exported, it)) }
                        .onFailure { fail(it.message ?: getString(R.string.backup_failed)) }
                }
            },
            onFail = ::fail,
        )
    }

    /** Reads the file and, if it is a backup, asks for its passphrase. */
    private fun open(uri: Uri) {
        val resolver = requireContext().contentResolver
        lifecycleScope.launch {
            val bytes = runCatching {
                withContext(Dispatchers.IO) {
                    checkNotNull(resolver.openInputStream(uri)).use { input ->
                        val out = ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            out.write(buffer, 0, n)
                            require(out.size() <= Backup.MAX_BYTES)
                        }
                        out.toByteArray()
                    }.also { require(Backup.isBackup(it)) }
                }
            }.getOrElse { return@launch message(getString(R.string.backup_wrong_passphrase)) }
            askPassphrase(R.string.menu_import, isNew = false) { import(bytes, it) }
        }
    }

    private fun import(bytes: ByteArray, passphrase: String) {
        lifecycleScope.launch {
            val content = runCatching { withContext(Dispatchers.IO) { Backup.decrypt(bytes, passphrase) } }
                .getOrElse { return@launch message(getString(R.string.backup_wrong_passphrase)) }
            BiometricGate.ask(
                requireActivity(), getString(R.string.auth_subtitle_import),
                onOk = {
                    runCatching {
                        // Devices with the same id are replaced, the others are kept.
                        content.devices.forEach { store.upsert(it); SessionLock.put(it) }
                        val tiles = TileConfigStore(requireContext())
                        content.tiles.filterKeys { it in 0 until TileConfigStore.COUNT }
                            .forEach { (i, refs) -> tiles.set(i, refs) }
                    }.onSuccess {
                        DoorWidget.refresh(requireContext())
                        findPreference<Preference>("export")?.isEnabled = store.devices.value.isNotEmpty()
                        message(getString(R.string.backup_imported, content.devices.size))
                    }.onFailure { message(getString(R.string.backup_failed)) }
                },
                onFail = ::message,
            )
        }
    }

    /** A new passphrase is typed twice and has a minimum length. */
    private fun askPassphrase(title: Int, isNew: Boolean, onConfirm: (String) -> Unit) {
        val context = requireContext()
        fun field(hint: Int) = EditText(context).apply {
            setHint(hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val first = field(R.string.backup_passphrase)
        val second = field(R.string.backup_passphrase_repeat)
        val layout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val side = (24 * resources.displayMetrics.density).toInt()
            setPadding(side, 0, side, 0)
            addView(first)
            if (isNew) addView(second)
        }
        val dialog = AlertDialog.Builder(context)
            .setTitle(title)
            .setView(layout)
            .setPositiveButton(R.string.action_ok) { _, _ -> onConfirm(first.text.toString()) }
            .setNegativeButton(R.string.action_cancel, null)
            .apply { if (isNew) setMessage(getString(R.string.backup_hint, Backup.MIN_PASSPHRASE)) }
            .show()
        val ok = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        fun validate() {
            val text = first.text.toString()
            ok.isEnabled = if (isNew) text.length >= Backup.MIN_PASSPHRASE && text == second.text.toString()
            else text.isNotEmpty()
        }
        validate()
        first.doAfterTextChanged { validate() }
        second.doAfterTextChanged { validate() }
    }
}
