package io.github.gxl946.hyperos4for1

import android.content.Context
import android.os.Build
import android.system.Os
import android.system.OsConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

private data class AdaptedApp(
    val key: String,
    val label: String,
    val packageName: String,
    val adaptedVersion: String,
)

private val ADAPTED_APPS = listOf(
    AdaptedApp("home", "桌面", "com.miui.home", "RELEASE-4.39.36.8739-09102124"),
    AdaptedApp("systemui", "系统界面", "com.android.systemui", "20220714.0"),
    AdaptedApp("mishare", "互传", "com.miui.mishare.connectivity", "4.13.7"),
    AdaptedApp("miconnect", "互联", "com.xiaomi.mi_connect_service", "5.1.250.10"),
)

@Composable
fun HomePage(
    innerPadding: PaddingValues,
    settings: Map<String, Boolean>,
    moduleActive: Boolean,
    moduleChecked: Boolean,
) {
    val context = LocalContext.current
    val versionName = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty()
    }
    val enabledCount = settings.values.count { it }
    val uiPrefs = remember { context.getSharedPreferences("hyperos4_ui", Context.MODE_PRIVATE) }
    val adaptedVersions = remember {
        ADAPTED_APPS.associate { app -> app.key to installedVersion(context, app.packageName) }
    }
    val ignoredVersions = remember {
        mutableStateMapOf<String, String>().apply {
            ADAPTED_APPS.forEach { app ->
                uiPrefs.getString("adapted_ignored_${app.key}", null)?.let { put(app.key, it) }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp),
    ) {
        Spacer(Modifier.height(innerPadding.calculateTopPadding() + 8.dp))
        ModuleStatusCard(enabledCount, moduleActive, moduleChecked)
        Card(
            modifier = Modifier
                .padding(top = 12.dp)
                .fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
            ) {
                HomeInfoRow("应用版本", versionName)
                AdaptedVersionsBlock(
                    adaptedVersions = adaptedVersions,
                    ignoredVersions = ignoredVersions,
                    onIgnore = { app, currentKey ->
                        ignoredVersions[app.key] = currentKey
                        uiPrefs.edit().putString("adapted_ignored_${app.key}", currentKey).apply()
                    },
                )
                HomeInfoRow("设备机型", deviceModel())
                HomeInfoRow("Android 版本", "Android ${Build.VERSION.RELEASE}")
                HomeInfoRow("系统版本", systemVersion())
                HomeInfoRow("系统架构", archInfo())
                HomeInfoRow("LSPosed API", "API 102")
            }
        }
        Spacer(Modifier.height(innerPadding.calculateBottomPadding() + 140.dp))
    }
}

@Composable
private fun AdaptedVersionsBlock(
    adaptedVersions: Map<String, String?>,
    ignoredVersions: Map<String, String>,
    onIgnore: (AdaptedApp, String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                text = "适配版本",
                fontSize = 17.sp,
                color = MiuixTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = "按系统应用版本校对",
                fontSize = 11.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        Spacer(Modifier.height(8.dp))

        ADAPTED_APPS.forEach { app ->
            val current = adaptedVersions[app.key]
            AdaptedVersionItem(
                app = app,
                currentVersion = current,
                matches = current != null && current == app.adaptedVersion,
            )
        }

        ADAPTED_APPS.forEach { app ->
            val current = adaptedVersions[app.key]
            val currentKey = current.orEmpty()
            val mismatch = current != app.adaptedVersion
            val ignored = mismatch && ignoredVersions[app.key] == currentKey
            if (mismatch && !ignored) {
                Spacer(Modifier.height(10.dp))
                VersionWarningBanner(
                    app = app,
                    currentVersion = current,
                    onIgnore = { onIgnore(app, currentKey) },
                )
            }
        }
    }
}

@Composable
private fun AdaptedVersionItem(
    app: AdaptedApp,
    currentVersion: String?,
    matches: Boolean,
) {
    val labelColor = MiuixTheme.colorScheme.onSurfaceVariantSummary
    val versionColor = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.82f)

    if (matches) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = app.label,
                fontSize = 12.5.sp,
                color = labelColor,
                modifier = Modifier.width(55.dp),
            )
            Text(
                text = currentVersion.orEmpty(),
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                color = versionColor,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            StatusPill("已适配", Color(0xFFE2F5E8), Color(0xFF237A45))
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = app.label,
                    fontSize = 12.5.sp,
                    color = labelColor,
                    modifier = Modifier.width(55.dp),
                )
                Spacer(Modifier.weight(1f))
                StatusPill("不匹配", Color(0xFFFFE2AD), Color(0xFF7A4800))
            }
            Spacer(Modifier.height(3.dp))
            VersionLine("当前", currentVersion ?: "未安装", highlighted = true)
            Spacer(Modifier.height(2.dp))
            VersionLine("适配", app.adaptedVersion, highlighted = false)
        }
    }
}

@Composable
private fun VersionLine(
    tag: String,
    version: String,
    highlighted: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = tag,
            fontSize = 10.5.sp,
            color = Color(0xFF9A6B1F),
            modifier = Modifier
                .width(25.dp)
                .padding(top = 1.dp),
        )
        Text(
            text = version,
            fontSize = 12.5.sp,
            lineHeight = 17.sp,
            color = if (highlighted) {
                MiuixTheme.colorScheme.onSurface
            } else {
                MiuixTheme.colorScheme.onSurfaceVariantSummary
            },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun StatusPill(
    text: String,
    background: Color,
    foreground: Color,
) {
    Text(
        text = text,
        fontSize = 10.5.sp,
        color = foreground,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(background)
            .padding(horizontal = 7.dp, vertical = 4.dp),
    )
}

@Composable
private fun VersionWarningBanner(
    app: AdaptedApp,
    currentVersion: String?,
    onIgnore: () -> Unit,
) {
    val amberInk = Color(0xFF7A4800)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFFFFF3D9))
            .border(1.dp, Color(0xFFF1D39A), RoundedCornerShape(14.dp))
            .padding(horizontal = 11.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Icon(
                imageVector = Icons.Filled.Warning,
                contentDescription = null,
                tint = Color(0xFFB86A00),
                modifier = Modifier
                    .padding(top = 1.dp)
                    .size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${app.label}版本不一致，可能会导致功能失效",
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = amberInk,
                )
                Spacer(Modifier.height(2.dp))
                val prefix = if (currentVersion == null) {
                    "当前设备未安装${app.label}，"
                } else {
                    "当前${app.label}版本不是本模块适配的版本，"
                }
                Text(
                    text = "${prefix}可能会导致${app.label}相关功能失效；如能正常使用，请忽略。",
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = Color(0xFF8B6B36),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .align(Alignment.End)
                .clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.62f))
                .border(1.dp, Color(0xFFE2BF77), RoundedCornerShape(50))
                .clickable(onClick = onIgnore)
                .padding(horizontal = 11.dp, vertical = 7.dp),
        ) {
            Text(
                text = "忽略",
                fontSize = 11.5.sp,
                color = amberInk,
            )
        }
    }
}

private fun installedVersion(context: Context, packageName: String): String? {
    return runCatching {
        context.packageManager.getPackageInfo(packageName, 0).versionName
    }.getOrNull()?.takeIf { it.isNotBlank() }
}

@Composable
private fun ModuleStatusCard(enabledCount: Int, active: Boolean, checked: Boolean) {
    val checking = !checked && !active
    val green = Color(0xFF28B85C)
    val warning = Color(0xFFC2410C)
    val cardBg = when {
        active -> Color(0xFFDDF6E4)
        checking -> Color(0xFFF0F2F6)
        else -> Color(0xFFFDEEE8)
    }
    val labelColor = when {
        active -> Color(0xFF506557)
        checking -> Color(0xFF5B6472)
        else -> Color(0xFF7A4B3A)
    }
    val titleColor = when {
        active -> green
        checking -> Color(0xFF394150)
        else -> warning
    }
    val badgeBg = when {
        active -> Color(0xFFC7EDD3)
        checking -> Color(0xFFE3E7EF)
        else -> Color(0xFFF7D6C8)
    }
    val badgeColor = when {
        active -> Color(0xFF2E8B53)
        checking -> Color(0xFF4B5563)
        else -> Color(0xFF9A3412)
    }
    val bodyColor = when {
        active -> Color(0xFF13261A)
        checking -> Color(0xFF2B3440)
        else -> Color(0xFF4A2618)
    }
    val title = when {
        active -> "已激活"
        checking -> "检测中"
        else -> "需重启作用域"
    }
    val body = when {
        active -> "已启用的功能：$enabledCount"
        checking -> "正在检测作用域内模块是否已生效…"
        else -> "模块尚未在作用域生效：请确认 LSPosed 已启用并勾选作用域，再点右上角「重启作用域」"
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(cardBg, RoundedCornerShape(24.dp))
            .padding(horizontal = 20.dp, vertical = 18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "模块状态",
                        fontSize = 14.sp,
                        color = labelColor,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "LSPosed · API 102",
                        fontSize = 11.sp,
                        color = badgeColor,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier
                            .background(badgeBg, RoundedCornerShape(10.dp))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = title,
                    fontSize = 27.sp,
                    fontWeight = FontWeight.Bold,
                    color = titleColor,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = body,
                    fontSize = 15.5.sp,
                    color = bodyColor,
                )
            }
            Spacer(Modifier.width(8.dp))
            when {
                active -> CheckCircleBadge()
                checking -> CheckingCircleBadge()
                else -> InactiveCircleBadge()
            }
        }
    }
}

@Composable
private fun CheckingCircleBadge() {
    val color = Color(0xFF7C8796)
    Canvas(modifier = Modifier.size(88.dp)) {
        val strokeWidth = 7.dp.toPx()
        val radius = (size.minDimension - strokeWidth) / 2f
        drawCircle(
            color = color,
            radius = radius,
            center = Offset(size.width / 2f, size.height / 2f),
            style = Stroke(width = strokeWidth),
        )
        val dotRadius = 4.dp.toPx()
        drawCircle(color, dotRadius, Offset(size.width * 0.34f, size.height * 0.5f))
        drawCircle(color, dotRadius, Offset(size.width * 0.5f, size.height * 0.5f))
        drawCircle(color, dotRadius, Offset(size.width * 0.66f, size.height * 0.5f))
    }
}

@Composable
private fun InactiveCircleBadge() {
    val color = Color(0xFFE2643B)
    Canvas(modifier = Modifier.size(88.dp)) {
        val strokeWidth = 7.dp.toPx()
        val radius = (size.minDimension - strokeWidth) / 2f
        drawCircle(
            color = color,
            radius = radius,
            center = Offset(size.width / 2f, size.height / 2f),
            style = Stroke(width = strokeWidth),
        )
        drawLine(
            color = color,
            start = Offset(size.width * 0.35f, size.height * 0.35f),
            end = Offset(size.width * 0.65f, size.height * 0.65f),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = color,
            start = Offset(size.width * 0.65f, size.height * 0.35f),
            end = Offset(size.width * 0.35f, size.height * 0.65f),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round,
        )
    }
}

@Composable
private fun CheckCircleBadge() {
    val green = Color(0xFF34C56A)
    Canvas(modifier = Modifier.size(88.dp)) {
        val strokeWidth = 7.dp.toPx()
        val radius = (size.minDimension - strokeWidth) / 2f
        drawCircle(
            color = green,
            radius = radius,
            center = Offset(size.width / 2f, size.height / 2f),
            style = Stroke(width = strokeWidth),
        )
        val check = Path().apply {
            moveTo(size.width * 0.28f, size.height * 0.52f)
            lineTo(size.width * 0.44f, size.height * 0.67f)
            lineTo(size.width * 0.73f, size.height * 0.35f)
        }
        drawPath(
            path = check,
            color = green,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

private fun deviceModel(): String {
    val model = Build.MODEL ?: ""
    if (model.equals("M2012K11AC", ignoreCase = true)) return "Redmi K40"
    if (model.startsWith("Redmi", ignoreCase = true) || model.startsWith("Xiaomi", ignoreCase = true)) {
        return model
    }
    val manufacturer = Build.MANUFACTURER.orEmpty()
        .replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
    return listOf(manufacturer, model).filter { it.isNotBlank() }.joinToString(" ")
}

private fun systemVersion(): String {
    val props = listOf(
        "ro.mi.os.version.incremental",
        "ro.mi.os.version.name",
        "ro.build.version.incremental",
    )
    for (key in props) {
        val value = systemProperty(key)
        if (!value.isNullOrBlank()) return value
    }
    return Build.DISPLAY ?: "未知"
}

private fun systemProperty(key: String): String? {
    return runCatching {
        val clazz = Class.forName("android.os.SystemProperties")
        val get = clazz.getMethod("get", String::class.java, String::class.java)
        get.invoke(null, key, "") as? String
    }.getOrNull()
}

private fun archInfo(): String {
    val abi = Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"
    val pageKb = runCatching { Os.sysconf(OsConstants._SC_PAGESIZE) / 1024 }.getOrDefault(0)
    return if (pageKb > 0) "$abi (${pageKb}k)" else abi
}