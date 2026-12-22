package com.seekit.siz

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.service.voice.VoiceInteractionService
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.updatePadding
import com.seekit.siz.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {
    private val wakeName get() = getSharedPreferences("siz", MODE_PRIVATE).getString(WakePhrase.KEY, WakePhrase.DEFAULT)
    private lateinit var binding: ActivityMainBinding
    private lateinit var shell: SizAppShell
    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        updateSetupUi()
    }
    private val permissionUpdates = mutableListOf<() -> Unit>()

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(this, permission) == android.content.pm.PackageManager.PERMISSION_GRANTED

    private fun runtimeAccess(label: String, description: String, vararg names: String, essential: Boolean = false): PermissionSwitch {
        val prefs = getSharedPreferences("siz", MODE_PRIVATE)
        fun missing() = names.filterNot(::granted)
        fun prompt() = PermissionPrompt.decide(
            missing(), { prefs.getBoolean("asked.$it", false) }, ::shouldShowRequestPermissionRationale,
        )
        val button = shell.addPermissionControl(label, description, essential) {
            if (prompt() != PermissionPrompt.REQUEST) {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            } else {
                val pending = missing()
                prefs.edit().apply { pending.forEach { putBoolean("asked.$it", true) } }.apply()
                permissions.launch(pending.toTypedArray())
            }
        }
        permissionUpdates.add {
            button.isChecked = prompt() == PermissionPrompt.GRANTED
        }
        return button
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        binding = ActivityMainBinding.inflate(layoutInflater)
        binding.versionLabel.text = "v${packageManager.getPackageInfo(packageName, 0).versionName}"
        shell = SizAppShell(this, binding, savedInstanceState, ::updateSetupUi)
        val microphone = runtimeAccess("Microphone", "Listen for your wake phrase and hear your voice commands.",
            Manifest.permission.RECORD_AUDIO, essential = true)
        if (Build.VERSION.SDK_INT >= 33) {
            runtimeAccess("Service notifications", "Show the listening status in your notification shade. Optional.",
                Manifest.permission.POST_NOTIFICATIONS, essential = true)
        }
        runtimeAccess("Contacts and calls", "Call a saved contact after confirmation and check available SIMs.",
            Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE, Manifest.permission.READ_PHONE_STATE)
        runtimeAccess("Camera for flashlight", "Use the torch for flashlight commands.", Manifest.permission.CAMERA)
        runtimeAccess("Coarse location for weather", "Optional. Approximate area only, used when you ask for weather. Or save a city instead.",
            Manifest.permission.ACCESS_COARSE_LOCATION)
        runtimeAccess("Calendar (read-only)", "Optional. Answer \u201cwhat's on my calendar\u201d. Siz never writes events without the composer.",
            Manifest.permission.READ_CALENDAR)
        val notifications = shell.addPermissionControl("Notification access",
            "Read notification previews on request and confirm replies.") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        val device = shell.addPermissionControl("Device settings", "Change brightness and rotation after confirmation.") {
            startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName")))
        }
        permissionUpdates.add {
            val access = packageName in NotificationManagerCompat.getEnabledListenerPackages(this)
            notifications.isChecked = access
            device.isChecked = Settings.System.canWrite(this)
        }
        setContentView(shell.root)
        ViewCompat.setOnApplyWindowInsetsListener(shell.root) { _, insets ->
            val safeArea = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or
                    WindowInsetsCompat.Type.ime()
            )
            val density = resources.displayMetrics.density
            shell.setKeyboardVisible(insets.isVisible(WindowInsetsCompat.Type.ime()))
            shell.contentArea.updatePadding(
                left = safeArea.left,
                top = safeArea.top + (10 * density).toInt(),
                right = safeArea.right,
                bottom = safeArea.bottom + (6 * density).toInt(),
            )
            insets
        }
        ViewCompat.requestApplyInsets(shell.root)
        val prefs = getSharedPreferences("siz", MODE_PRIVATE)
        binding.endpointInput.setText(
            prefs.getString("endpoint", "").orEmpty().ifBlank { BundledConfig.plannerEndpoint(this) }
        )
        binding.modelInput.setText(
            prefs.getString("model", "").orEmpty().ifBlank { BundledConfig.plannerModel(this) }
        )
        binding.apiKeyInput.setText(
            prefs.getString("apiKey", "").orEmpty().ifBlank { BundledConfig.deepSeekApiKey(this) }
        )
        binding.jevApiKeyInput.setText(
            prefs.getString("jevApiKey", "").orEmpty().ifBlank { BundledConfig.jevApiKey(this) }
        )
        binding.youtubeApiKeyInput.setText(
            prefs.getString(YouTubeClient.PREF_KEY, "").orEmpty().ifBlank { BundledConfig.youtubeApiKey(this) }
        )
        updateSetupUi()

        binding.overlayButton.setOnClickListener {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        binding.accessibilityButton.setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        binding.batteryButton.setOnClickListener {
            runCatching { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                .onFailure {
                    startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
                    )
                }
        }
        binding.diagnosticsButton.setOnClickListener {
            val report = SizDiagnostics(this).lastReport()
            if (report.isBlank()) {
                binding.statusText.text = "Run a command first—there is no diagnostic report yet."
            } else {
                getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("Siz command diagnostics", report))
                binding.statusText.text = "Last command diagnostics copied. API keys are automatically redacted."
            }
        }
        binding.systemAssistantButton.setOnClickListener {
            prefs.edit().putString(ActivationMode.KEY, ActivationMode.SYSTEM_ASSISTANT).apply()
            stopService(Intent(this, SizVoiceService::class.java))
            updateSetupUi()
            runCatching { startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)) }
                .onFailure { startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) }
        }
        binding.wakeWordButton.setOnClickListener {
            prefs.edit().putString(ActivationMode.KEY, ActivationMode.WAKE_WORD).apply()
            stopService(Intent(this, SizVoiceService::class.java))
            updateSetupUi()
        }
        binding.startButton.setOnClickListener {
            if (!granted(Manifest.permission.RECORD_AUDIO)) {
                microphone.performClick()
                binding.statusText.text = "Grant microphone access, then tap Start again."
                return@setOnClickListener
            }
            if (!Settings.canDrawOverlays(this)) {
                binding.overlayButton.performClick()
                binding.statusText.text = "Allow the Siz status pill, then tap Start again."
                return@setOnClickListener
            }
            startForegroundService(Intent(this, SizVoiceService::class.java))
            if (ActivationMode.usesWakeWord(this)) {
                binding.statusText.text = "Silent wake word is active. Say “$wakeName”."
                binding.heroOrb.setState(VoiceOrbView.State.LISTENING)
            } else {
                val active = VoiceInteractionService.isActiveService(
                    this,
                    ComponentName(this, SizInteractionService::class.java),
                )
                binding.statusText.text = if (active) {
                    "System assistant mode is ready. Use your phone’s assistant gesture."
                } else {
                    "Select Siz as the Digital Assistant, then use the assistant gesture."
                }
                binding.heroOrb.setState(VoiceOrbView.State.CONNECTING)
            }
        }
        binding.stopButton.setOnClickListener {
            stopService(Intent(this, SizVoiceService::class.java))
            binding.statusText.text = "Siz command service is stopped."
            binding.heroOrb.setState(VoiceOrbView.State.BREATHING)
        }
        binding.saveButton.setOnClickListener {
            val endpoint = binding.endpointInput.text.toString().trim()
            if (runCatching { ModelEndpoint.cloudUrl(endpoint) }.isFailure) {
                binding.endpointInput.error = "Enter an HTTPS endpoint. For LAN servers use Local model."
                return@setOnClickListener
            }
            prefs.edit()
                .putString("endpoint", binding.endpointInput.text.toString().trim())
                .putString("model", binding.modelInput.text.toString().trim())
                .putString("apiKey", binding.apiKeyInput.text.toString().trim())
                .apply()
            binding.statusText.text = "Planner and answer model saved locally."
        }
        binding.saveJevButton.setOnClickListener {
            val key = binding.jevApiKeyInput.text.toString().trim()
            prefs.edit().putString("jevApiKey", key).apply()
            if (key.isBlank()) {
                binding.statusText.text = "Enter a Jev API key first."
            } else {
                binding.statusText.text = "Testing Jev…"
                binding.heroOrb.setState(VoiceOrbView.State.BREATHING)
                Thread {
                    val result = JevClient(this).route("Open WhatsApp")
                    runOnUiThread {
                        binding.statusText.text = result.fold(
                            onSuccess = { "Jev connected: ${it.intent} (${(it.confidence * 100).toInt()}% confidence)" },
                            onFailure = { "Jev test failed: ${it.message}" }
                        )
                        binding.heroOrb.setState(if (result.isSuccess) VoiceOrbView.State.SOLVING else VoiceOrbView.State.BREATHING)
                    }
                }.start()
            }
        }
        binding.saveYoutubeButton.setOnClickListener {
            val key = binding.youtubeApiKeyInput.text.toString().trim()
            prefs.edit().putString(YouTubeClient.PREF_KEY, key).apply()
            binding.statusText.text = "Testing direct YouTube resolution…"
            binding.heroOrb.setState(VoiceOrbView.State.CONNECTING)
            Thread {
                val result = YouTubeClient(this).resolveFirstVideo("YouTube")
                runOnUiThread {
                    binding.statusText.text = result.fold(
                        onSuccess = { "YouTube video lookup worked. Playback still depends on the YouTube app." },
                        onFailure = { "YouTube test failed. Check the key, API restriction, quota, and connection." },
                    )
                    binding.heroOrb.setState(
                        if (result.isSuccess) VoiceOrbView.State.SOLVING else VoiceOrbView.State.BREATHING
                    )
                }
            }.start()
        }
    }

    override fun onResume() {
        super.onResume()
        if (::binding.isInitialized) updateSetupUi()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        shell.saveState(outState)
        super.onSaveInstanceState(outState)
    }

    private fun updateSetupUi() {
        permissionUpdates.forEach { it() }
        binding.overlayButton.isChecked = Settings.canDrawOverlays(this)
        binding.accessibilityButton.isChecked = isAccessibilityEnabled()
        binding.batteryButton.isChecked = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)

        val systemMode = ActivationMode.current(this) == ActivationMode.SYSTEM_ASSISTANT
        val systemAssistantActive = runCatching {
            VoiceInteractionService.isActiveService(
                this,
                ComponentName(this, SizInteractionService::class.java),
            )
        }.getOrDefault(false)
        binding.systemAssistantButton.text = when {
            systemMode && systemAssistantActive -> "✓ System assistant ready"
            systemMode -> "Select Siz as system assistant"
            else -> "Use system assistant"
        }
        binding.wakeWordButton.text = if (systemMode) "Use “$wakeName” wake word instead" else "“$wakeName” wake word · selected"
        binding.activationDescription.text = if (systemMode) {
            "No microphone while idle. Select Siz as the default assistant and invoke it with the phone’s assistant gesture."
        } else {
            "Hands-free “$wakeName” detection stays available, but Android shows its microphone privacy indicator while idle."
        }
    }

    private fun isAccessibilityEnabled(): Boolean {
        val expected = ComponentName(this, VoiceAccessibilityService::class.java)
        val enabled = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ).orEmpty()
        return enabled.split(':').mapNotNull { ComponentName.unflattenFromString(it) }.any {
            it.packageName == expected.packageName && it.className == expected.className
        }
    }
}
