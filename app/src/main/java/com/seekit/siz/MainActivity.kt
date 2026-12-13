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
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.updatePadding
import com.seekit.siz.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private lateinit var shell: SizAppShell
    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Cross-window blur is what makes the 35% transparency read as real glass rather than a washed-out
        // dark screen. Silently skipped on builds/devices that do not support it.
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            runCatching {
                val wm = getSystemService(android.view.WindowManager::class.java)
                if (wm != null && wm.isCrossWindowBlurEnabled) {
                    window.setBackgroundBlurRadius((48 * resources.displayMetrics.density).toInt())
                }
            }
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        binding = ActivityMainBinding.inflate(layoutInflater)
        binding.versionLabel.text = "v${packageManager.getPackageInfo(packageName, 0).versionName}"
        shell = SizAppShell(this, binding, savedInstanceState)
        shell.addPermissionControl("Allow contacts and calling", "For confirmed direct calls to a uniquely matched saved contact. Android may still ask which SIM to use.") {
            permissions.launch(arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE, Manifest.permission.READ_PHONE_STATE))
        }
        shell.addPermissionControl("Enable notification access", "Read current notification previews on request and confirm replies using the app's reply action.") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        shell.addPermissionControl("Allow device settings", "Required for confirmed brightness and rotation changes.") {
            startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName")))
        }
        shell.addPermissionControl("Allow flashlight", "Camera permission controls the flashlight; Siz does not use the camera for screen vision.") {
            permissions.launch(arrayOf(Manifest.permission.CAMERA))
        }
        setContentView(shell.root)
        ViewCompat.setOnApplyWindowInsetsListener(shell.root) { view, insets ->
            val safeArea = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or
                    WindowInsetsCompat.Type.ime()
            )
            val density = resources.displayMetrics.density
            view.updatePadding(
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
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                requestRuntimePermissions()
                binding.statusText.text = "Grant microphone access, then tap Start again."
                return@setOnClickListener
            }
            if (!Settings.canDrawOverlays(this)) {
                binding.statusText.text = "Allow the Siz status pill first."
                return@setOnClickListener
            }
            startForegroundService(Intent(this, SizVoiceService::class.java))
            if (ActivationMode.usesWakeWord(this)) {
                binding.statusText.text = "Silent wake word is active. Say “Sis”."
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

    private fun requestRuntimePermissions() {
        val wanted = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33) wanted += Manifest.permission.POST_NOTIFICATIONS
        permissions.launch(wanted.toTypedArray())
    }

    private fun updateSetupUi() {
        binding.overlayButton.text = if (Settings.canDrawOverlays(this)) {
            "✓ Overlay allowed"
        } else {
            "Allow overlay"
        }
        binding.accessibilityButton.text = if (isAccessibilityEnabled()) {
            "✓ Screen controls enabled"
        } else {
            "Enable screen controls"
        }
        val power = getSystemService(PowerManager::class.java)
        binding.batteryButton.text = if (power.isIgnoringBatteryOptimizations(packageName)) {
            "✓ Battery access unrestricted"
        } else {
            "Review battery optimization"
        }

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
        binding.wakeWordButton.text = if (systemMode) "Use “Sis” wake word instead" else "“Sis” wake word · selected"
        binding.activationDescription.text = if (systemMode) {
            "No microphone while idle. Select Siz as the default assistant and invoke it with the phone’s assistant gesture."
        } else {
            "Hands-free “Sis” detection stays available, but Android shows its microphone privacy indicator while idle."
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
