package io.github.gxl946.hyperos4for1

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.preference.SwitchPreference

@Composable
fun FunctionsPage(
    innerPadding: PaddingValues,
    settings: Map<String, Boolean>,
    onToggle: (String, Boolean) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp),
    ) {
        Spacer(Modifier.height(innerPadding.calculateTopPadding() + 4.dp))

        SectionLabel("碰一碰")
        Card(modifier = Modifier.fillMaxWidth()) {
            SwitchPreference(
                title = "碰一碰分享",
                summary = "两台小米手机贴在一起即可互传照片、文件，支持相册、文件管理和系统分享面板",
                checked = settings[Config.KEY_TAP_SHARE] ?: Config.defaultFor(Config.KEY_TAP_SHARE),
                onCheckedChange = { onToggle(Config.KEY_TAP_SHARE, it) },
            )
        }

        SectionLabel("状态栏")
        Card(modifier = Modifier.fillMaxWidth()) {
            SwitchPreference(
                title = "澎湃 4 状态栏样式",
                summary = "电池改为胶囊内嵌电量数字，信号改为四根圆角柱（双卡可上下双排），WiFi 改为三段实心弧线；下拉通知栏大时钟 48dp 并显秒、深色通知卡片，控制中心换为澎湃 4 白底蓝图标与 24dp 圆角卡片",
                checked = settings[Config.KEY_STATUS_STYLE] ?: Config.defaultFor(Config.KEY_STATUS_STYLE),
                onCheckedChange = { onToggle(Config.KEY_STATUS_STYLE, it) },
            )
        }
        Card(
            modifier = Modifier
                .padding(top = 12.dp)
                .fillMaxWidth(),
        ) {
            SwitchPreference(
                title = "双排信号栏",
                summary = "双卡时把两组信号塔上下堆叠：上排四根信号柱显示卡 1 信号，下排四颗圆点显示卡 2 信号，省出一半状态栏空间；单卡时保持普通单排样式",
                checked = settings[Config.KEY_SIGNAL_STACK] ?: Config.defaultFor(Config.KEY_SIGNAL_STACK),
                onCheckedChange = { onToggle(Config.KEY_SIGNAL_STACK, it) },
            )
        }
        Card(
            modifier = Modifier
                .padding(top = 12.dp)
                .fillMaxWidth(),
        ) {
            SwitchPreference(
                title = "状态栏时间显秒",
                summary = "状态栏时钟显示到秒（HH:mm:ss），每秒自动刷新",
                checked = settings[Config.KEY_CLOCK_SECONDS] ?: Config.defaultFor(Config.KEY_CLOCK_SECONDS),
                onCheckedChange = { onToggle(Config.KEY_CLOCK_SECONDS, it) },
            )
        }

        SectionLabel("桌面")
        Card(modifier = Modifier.fillMaxWidth()) {
            SwitchPreference(
                title = "澎湃 4 桌面图标",
                summary = "系统应用换成澎湃 4 原版图标，其它图标按澎湃 4 超椭圆轮廓裁切并加柔和投影",
                checked = settings[Config.KEY_LAUNCHER_STYLE] ?: Config.defaultFor(Config.KEY_LAUNCHER_STYLE),
                onCheckedChange = { onToggle(Config.KEY_LAUNCHER_STYLE, it) },
            )
        }
        Card(
            modifier = Modifier
                .padding(top = 12.dp)
                .fillMaxWidth(),
        ) {
            SwitchPreference(
                title = "长按图标分享应用",
                summary = "桌面长按应用图标，菜单里出现「分享」，系统应用和第三方应用都能直接分享安装包",
                checked = settings[Config.KEY_SHARE_APP] ?: Config.defaultFor(Config.KEY_SHARE_APP),
                onCheckedChange = { onToggle(Config.KEY_SHARE_APP, it) },
            )
        }
        Card(
            modifier = Modifier
                .padding(top = 12.dp)
                .fillMaxWidth(),
        ) {
            SwitchPreference(
                title = "澎湃 4 小组件圆角",
                summary = "去掉 2×1 小组件的胶囊形圆角，统一为 20dp 圆角，与澎湃 4 桌面小组件一致",
                checked = settings[Config.KEY_WIDGET_CORNERS] ?: Config.defaultFor(Config.KEY_WIDGET_CORNERS),
                onCheckedChange = { onToggle(Config.KEY_WIDGET_CORNERS, it) },
            )
        }

        SectionLabel("输入法")
        Card(modifier = Modifier.fillMaxWidth()) {
            SwitchPreference(
                title = "第三方输入法全面屏优化",
                summary = "让微信输入法等第三方输入法显示小米全面屏键盘优化底栏（切换输入法、剪贴板、常用语等）",
                checked = settings[Config.KEY_IME_FULLSCREEN] ?: Config.defaultFor(Config.KEY_IME_FULLSCREEN),
                onCheckedChange = { onToggle(Config.KEY_IME_FULLSCREEN, it) },
            )
        }
        NoteCard(
            title = "需要开启作用域",
            body = "在 LSPosed 里把「HyperOS4For1」的作用域勾选到正在用的输入法（例如微信输入法），再重启输入法或重新进入键盘",
            modifier = Modifier.padding(top = 12.dp),
        )
        Spacer(Modifier.height(innerPadding.calculateBottomPadding() + 140.dp))
    }
}
