package com.gozuin.maze

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import android.widget.AdapterView
import android.widget.Toast
import android.widget.ArrayAdapter
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.gozuin.maze.accessibility.ClickAccessibilityService
import com.gozuin.maze.data.AppSettings
import com.gozuin.maze.data.GamePackageResolver
import com.gozuin.maze.databinding.ActivityMainBinding
import com.gozuin.maze.service.AutomationService
import com.gozuin.maze.util.AutomationLog
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private val projectionManager by lazy {
        getSystemService(MediaProjectionManager::class.java)
    }

    private val projectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == RESULT_OK && data != null) {
            AutomationLog.add("截图授权成功，准备打开游戏")
            openGame()
            Handler(Looper.getMainLooper()).postDelayed({
                AutomationService.start(this, result.resultCode, data)
            }, 1_500)
        } else {
            AutomationLog.add("截图授权取消")
            Toast.makeText(this, "未授权屏幕截图", Toast.LENGTH_SHORT).show()
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        AutomationLog.add(if (granted) "通知权限已开启" else "通知权限被拒绝，仍可运行")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnStart.setOnClickListener { startFlow() }
        binding.btnStop.setOnClickListener {
            AutomationService.stop(this)
            AutomationLog.add("已请求停止")
        }
        binding.btnAccessibility.setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        binding.btnGame.setOnClickListener { openGame() }
        binding.btnSaveSettings.setOnClickListener { saveSettings() }
        binding.btnResolution.setOnClickListener { showResolutionDialog() }

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                AutomationLog.lines.collect { lines ->
                    binding.txtLog.text = lines.takeLast(80).joinToString("\n")
                    binding.txtStatus.text = buildStatus()
                }
            }
        }
        setupSettings()
    }

    override fun onResume() {
        super.onResume()
        binding.txtStatus.text = buildStatus()
    }

    private fun startFlow() {
        if (!isAccessibilityEnabled()) {
            Toast.makeText(this, "请先开启无障碍点击服务", Toast.LENGTH_SHORT).show()
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            return
        }
        val captureIntent = projectionManager.createScreenCaptureIntent()
        projectionLauncher.launch(captureIntent)
    }

    private fun openGame() {
        val gamePackage = GamePackageResolver.findLaunchablePackage(this)
        val launchIntent = gamePackage?.let(packageManager::getLaunchIntentForPackage)
        if (launchIntent == null) {
            Toast.makeText(this, "未找到可启动的少女庭园游戏", Toast.LENGTH_LONG).show()
            AutomationLog.add("未找到可启动的少女庭园游戏")
        } else {
            AutomationLog.add("打开游戏包 $gamePackage")
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(launchIntent)
        }
    }

    private fun setupSettings() {
        val targetLabels = listOf("（不选择）") + AppSettings.targets.map { it.label }
        val targetAdapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            targetLabels
        )
        listOf(binding.spinnerTarget1, binding.spinnerTarget2, binding.spinnerTarget3).forEach {
            it.adapter = targetAdapter
        }

        val modeAdapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            listOf("循环刷取（回退上一难度）", "自动推关")
        )
        binding.spinnerMode.adapter = modeAdapter
        binding.spinnerMode.setSelection(
            if (AppSettings.mode(this) == AppSettings.MODE_PUSH) 1 else 0
        )

        val moduleAdapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            listOf("迷宫循环", "主线自动推进")
        )
        binding.spinnerModule.adapter = moduleAdapter
        binding.spinnerModule.setSelection(
            if (AppSettings.module(this) == AppSettings.MODULE_MAINLINE) 1 else 0
        )
        binding.spinnerModule.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: AdapterView<*>?,
                view: View?,
                position: Int,
                id: Long
            ) {
                val module = if (position == 1) {
                    AppSettings.MODULE_MAINLINE
                } else {
                    AppSettings.MODULE_MAZE
                }
                AppSettings.saveModule(this@MainActivity, module)
                updateModuleSettings(module)
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        updateModuleSettings(AppSettings.module(this))

        val selected = AppSettings.selectedIds(this)
        val spinners = listOf(binding.spinnerTarget1, binding.spinnerTarget2, binding.spinnerTarget3)
        spinners.forEachIndexed { index, spinner ->
            val position = AppSettings.targets.indexOfFirst { it.id == selected.getOrElse(index) { "" } }
            spinner.setSelection(if (position >= 0) position + 1 else 0)
        }
    }

    private fun saveSettings() {
        val ids = listOf(
            binding.spinnerTarget1.selectedItemPosition,
            binding.spinnerTarget2.selectedItemPosition,
            binding.spinnerTarget3.selectedItemPosition
        ).map { position ->
            if (position <= 0) "" else AppSettings.targets[position - 1].id
        }
        AppSettings.saveSelectedIds(this, ids)
        AppSettings.saveMode(
            this,
            if (binding.spinnerMode.selectedItemPosition == 1) {
                AppSettings.MODE_PUSH
            } else {
                AppSettings.MODE_LOOP
            }
        )
        AppSettings.saveModule(
            this,
            if (binding.spinnerModule.selectedItemPosition == 1) {
                AppSettings.MODULE_MAINLINE
            } else {
                AppSettings.MODULE_MAZE
            }
        )
        Toast.makeText(this, "设置已保存", Toast.LENGTH_SHORT).show()
        AutomationLog.add("设置已保存: ${ids.joinToString()}")
    }

    private fun updateModuleSettings(module: String) {
        binding.mazeSettings.visibility =
            if (module == AppSettings.MODULE_MAINLINE) View.GONE else View.VISIBLE
    }

    private fun showResolutionDialog() {
        val bounds = getSystemService(WindowManager::class.java).currentWindowMetrics.bounds
        val current = "${bounds.width()} × ${bounds.height()}"
        val landscape = "${maxOf(bounds.width(), bounds.height())} × ${minOf(bounds.width(), bounds.height())}"
        AlertDialog.Builder(this)
            .setTitle("屏幕分辨率")
            .setMessage(
                "当前窗口：$current\n当前横向：$landscape\n脚本需要：2400 × 1080\n\n" +
                    "App 无系统权限直接修改分辨率，可从这里跳转到显示设置。"
            )
            .setPositiveButton("打开显示设置") { _, _ ->
                runCatching {
                    startActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS))
                }.onFailure {
                    startActivity(Intent(Settings.ACTION_SETTINGS))
                }
            }
            .setNegativeButton("关闭", null)
            .show()
    }

    private fun buildStatus(): String {
        val a11y = if (isAccessibilityEnabled()) "无障碍已开启" else "无障碍未开启"
        val service = if (ClickAccessibilityService.instance != null) "点击服务已连接" else "点击服务未连接"
        val gamePackage = GamePackageResolver.findLaunchablePackage(this) ?: "未找到"
        val version = runCatching {
            packageManager.getPackageInfo(packageName, 0).versionName
        }.getOrDefault("unknown")
        return "$a11y · $service\n游戏包: $gamePackage\n版本: $version"
    }

    private fun isAccessibilityEnabled(): Boolean {
        if (ClickAccessibilityService.instance != null) return true
        val expected = "$packageName/${ClickAccessibilityService::class.java.name}"
        val enabled = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
    }

}

