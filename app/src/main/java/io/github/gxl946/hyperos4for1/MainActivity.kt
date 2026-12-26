package io.github.gxl946.hyperos4for1

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.kernelsustyleuikit.ui.component.FloatingBottomBar
import com.example.kernelsustyleuikit.ui.component.FloatingBottomBarItem
import com.example.kernelsustyleuikit.ui.theme.HyperOs4Theme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private val settings = mutableStateMapOf<String, Boolean>()
    private var selectedTab by mutableIntStateOf(0)
    private var moduleActive by mutableStateOf(false)
    private var moduleChecked by mutableStateOf(false)
    private var showNeedRestartDialog by mutableStateOf(false)
    private var showRestartDialog by mutableStateOf(false)
    private var rootRestartRunning = false
    private var rootRestartProbePending = false

    private val configKeys = listOf(
        Config.KEY_TAP_SHARE,
        Config.KEY_STATUS_STYLE,
        Config.KEY_SIGNAL_STACK,
        Config.KEY_CLOCK_SECONDS,
        Config.KEY_LAUNCHER_STYLE,
        Config.KEY_SHARE_APP,
        Config.KEY_WIDGET_CORNERS,
        Config.KEY_IME_FULLSCREEN,
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        reloadSettings()
        setContent {
            HyperOs4Theme {
                LaunchedEffect(Unit) {
                    while (true) {
                        delay(2000)
                        val active = Heartbeat.isActive(this@MainActivity)
                        if (active) {
                            moduleActive = true
                            moduleChecked = true
                        } else if (moduleChecked) {
                            moduleActive = false
                        }
                    }
                }
                AppRoot()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        reloadSettings()
        moduleChecked = false
        probeModuleActive()
    }

    private fun probeModuleActive() {
        ScopeRestart.probeActive(this) { active ->
            runOnUiThread {
                moduleActive = active
                moduleChecked = true
                if (rootRestartProbePending) {
                    rootRestartProbePending = false
                    rootRestartRunning = false
                    if (!active) {
                        Toast.makeText(
                            this,
                            "重启后仍未激活：LSPosed 可能已进入安全模式，请重启手机后再试",
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                }
                if (!active) maybePromptRestartScope()
            }
        }
    }

    private fun maybePromptRestartScope() {
        if (rootRestartRunning || showRestartDialog) return
        val prefs = getSharedPreferences("hyperos4_ui", MODE_PRIVATE)
        if (prefs.getInt(KEY_RESTART_PROMPT_VERSION, -1) == BuildConfig.VERSION_CODE) return
        prefs.edit().putInt(KEY_RESTART_PROMPT_VERSION, BuildConfig.VERSION_CODE).apply()
        showNeedRestartDialog = true
    }

    private fun reloadSettings() {
        Config.clearCache()
        for (key in configKeys) {
            settings[key] = Config.getBool(this, key, Config.defaultFor(key))
        }
        moduleActive = Heartbeat.isActive(this)
    }

    private fun setToggle(key: String, value: Boolean) {
        settings[key] = value
        Config.setBool(this, key, value)
        if (key == Config.KEY_STATUS_STYLE || key == Config.KEY_SIGNAL_STACK) {
            sendBroadcast(
                Intent(ScopeRestart.ACTION_REFRESH)
                    .setPackage("com.android.systemui"),
            )
        }
        if (key == Config.KEY_TAP_SHARE && !value) {
            Config.setBool(this, Config.KEY_TAP_ACTIVE, false)
            Config.setString(this, Config.KEY_TAP_TIME, "")
            Config.setString(this, Config.KEY_TAP_PEER_URL, "")
            Config.setString(this, Config.KEY_TAP_PEER_TIME, "")
            sendBroadcast(
                Intent("io.github.gxl946.hyperos4for1.action.TAP_STATE")
                    .setPackage("com.android.nfc")
                    .putExtra("active", false),
            )
        }
    }

    @Composable
    private fun AppRoot() {
        val surfaceColor = colorScheme.surface
        val backdrop = rememberLayerBackdrop {
            drawRect(surfaceColor)
            drawContent()
        }
        val tabs: List<Pair<String, ImageVector>> = listOf(
            "主页" to PreviewHomeIcon,
            "功能" to PreviewFunctionsIcon,
            "关于" to PreviewAboutIcon,
        )

        Scaffold(
            topBar = {
                when (selectedTab) {
                    0 -> PageHeader(
                        title = "主页",
                        subtitle = "HyperOS4For1",
                        action = {
                            RestartScopeCapsule(onClick = {
                                if (!rootRestartRunning) showRestartDialog = true
                            })
                        },
                    )
                    1 -> PageHeader(
                        title = "功能",
                        subtitle = "HyperOS4For1",
                        action = {
                            RestartScopeCapsule(onClick = {
                                if (!rootRestartRunning) showRestartDialog = true
                            })
                        },
                    )
                }
            },
            bottomBar = {
                Box(modifier = Modifier.fillMaxWidth()) {
                    FloatingBottomBar(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {},
                            )
                            .padding(
                                bottom = 12.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
                            ),
                        selectedIndex = { selectedTab },
                        onSelected = { selectedTab = it },
                        backdrop = backdrop,
                        tabsCount = tabs.size,
                        isBlurEnabled = true,
                    ) {
                        tabs.forEachIndexed { index, (label, icon) ->
                            FloatingBottomBarItem(
                                onClick = { selectedTab = index },
                                modifier = Modifier.defaultMinSize(minWidth = 92.dp),
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = label,
                                    tint = colorScheme.onSurface,
                                )
                                Text(
                                    text = label,
                                    fontSize = 11.sp,
                                    lineHeight = 14.sp,
                                    color = colorScheme.onSurface,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Visible,
                                )
                            }
                        }
                    }
                }
            },
            contentWindowInsets = WindowInsets.systemBars.add(WindowInsets.displayCutout)
                .only(WindowInsetsSides.Horizontal),
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .layerBackdrop(backdrop),
                ) {
                    when (selectedTab) {
                        1 -> FunctionsPage(innerPadding, settings, ::setToggle)
                        2 -> AboutPage()
                        else -> HomePage(innerPadding, settings, moduleActive, moduleChecked)
                    }
                }
            }
        }
        if (showNeedRestartDialog) {
            NeedRestartDialog(
                onDismiss = { showNeedRestartDialog = false },
                onConfirm = {
                    showNeedRestartDialog = false
                    showRestartDialog = true
                },
            )
        }
        if (showRestartDialog) {
            RootRestartDialog(
                onDismiss = { showRestartDialog = false },
                onConfirm = {
                    showRestartDialog = false
                    rootRestartScopes()
                },
            )
        }
    }

    private fun rootRestartScopes() {
        if (rootRestartRunning) return
        rootRestartRunning = true
        Toast.makeText(this, "正在请求 Root 权限…", Toast.LENGTH_SHORT).show()
        ScopeRestart.restartScopesWithRoot(this) { ok, message, _ ->
            runOnUiThread {
                Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
                if (ok) {
                    rootRestartProbePending = true
                    android.os.Handler(mainLooper).postDelayed({
                        if (!isFinishing && !isDestroyed) {
                            probeModuleActive()
                        } else {
                            rootRestartProbePending = false
                            rootRestartRunning = false
                        }
                    }, 6000L)
                } else {
                    rootRestartRunning = false
                }
            }
        }
    }
    companion object {
        private const val KEY_RESTART_PROMPT_VERSION = "restart_prompt_version"
    }
}
