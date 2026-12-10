package com.qqmusictv.ui.screens

import com.qqmusictv.i18n.tr
import com.qqmusictv.R

import com.qqmusictv.ui.components.TouchSurface as Surface

import com.qqmusictv.ui.components.QQWebLoginDialog
import com.qqmusictv.ui.components.pageHorizontalInset
import com.qqmusictv.ui.components.qqCookieStore
import com.qqmusictv.ui.components.ContentActionShape
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import com.qqmusictv.ui.navigation.ReturnLazyColumn as LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.qqmusictv.ui.viewmodel.settingsUiState
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.tv.material3.*
import com.qqmusictv.ui.components.returnToTabOnUp
import com.qqmusictv.ui.theme.AppPalette
import com.qqmusictv.ui.theme.MeloGlass
import com.qqmusictv.ui.viewmodel.DevMenuViewModel
import com.qqmusictv.ui.viewmodel.PlayerViewModel
import com.qqmusictv.ui.viewmodel.stepFluidQuality
import com.qqmusictv.ui.viewmodel.stepLyricsScale
import com.qqmusictv.ui.viewmodel.toggleArtworkRounded
import com.qqmusictv.ui.viewmodel.toggleLyricTranslation
import com.qqmusictv.ui.viewmodel.toggleMotionArtwork
import com.qqmusictv.ui.viewmodel.toggleVolumeLeveling
import kotlinx.coroutines.launch

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun DevMenuScreen(
    playerVm: PlayerViewModel,
    onDataRefresh: () -> Unit = {},
    onReturnToTab: (() -> Unit)? = null,
    tabBarFocused: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val vm: DevMenuViewModel = hiltViewModel()
    val state by vm.state.collectAsState()
    val update by vm.update.collectAsState()
    val pstate by remember(playerVm) {
        playerVm.state.map { it.settingsUiState() }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(playerVm.state.value.settingsUiState())
    var confirmReset by remember { mutableStateOf(false) }
    var confirmLogout by remember { mutableStateOf(false) }
    var showDebugLogsQr by remember { mutableStateOf(false) }
    var showNeteaseQr by remember { mutableStateOf(false) }
    val activeSource by com.qqmusictv.data.netease.NeteaseEngine.activeSourceFlow.collectAsState()
    var showQQNativeQr by remember { mutableStateOf(false) }
    var ncmLoggedIn by remember { mutableStateOf(com.qqmusictv.data.netease.NeteaseEngine.isLoggedIn()) }
    var ncmNick by remember { mutableStateOf(com.qqmusictv.data.netease.NeteaseEngine.storedNickname()) }
    var audioQuality by remember { mutableStateOf(com.qqmusictv.data.netease.NeteaseEngine.audioQuality()) }
    var debugLogsUrl by remember { mutableStateOf("") }
    var debugLogsTitle by remember { mutableStateOf<String?>(null) }
    var debugLogsSubtitle by remember { mutableStateOf<String?>(null) }
    var exportingLogs by remember { mutableStateOf(false) }
    val devScope = rememberCoroutineScope()
    val ctx = LocalContext.current
    val english = com.qqmusictv.i18n.AppLanguage.code == "en"
    fun tx(zh: String, en: String) = if (english) en else zh
    var showQQWebLogin by remember { mutableStateOf(false) }
    val qqCookies = remember(ctx) { qqCookieStore(ctx) }
    var qqLoggedIn by remember { mutableStateOf(qqCookies.hasLogin()) }
    LaunchedEffect(showQQWebLogin, confirmLogout) { qqLoggedIn = qqCookies.hasLogin() }
    LaunchedEffect(Unit) { vm.checkUpdates(); vm.refreshCacheUsage() }

    var remote by remember { mutableStateOf(playerVm.remoteOverride()) }
    val remoteOrder = listOf(
        com.qqmusictv.data.OnboardingPreferences.REMOTE_AUTO,
        com.qqmusictv.data.OnboardingPreferences.REMOTE_FIRE,
        com.qqmusictv.data.OnboardingPreferences.REMOTE_GOOGLE,
    )
    fun remoteLabel(value: String) = when (value) {
        com.qqmusictv.data.OnboardingPreferences.REMOTE_FIRE -> "Fire TV"
        com.qqmusictv.data.OnboardingPreferences.REMOTE_GOOGLE -> "Google TV"
        else -> tr(R.string.msg_207)
    }
    fun stepRemote(direction: Int) {
        val index = (remoteOrder.indexOf(remote).coerceAtLeast(0) + direction + remoteOrder.size) % remoteOrder.size
        remote = remoteOrder[index]; playerVm.setRemoteOverride(remote)
    }

    val listState = rememberLazyListState()
    val returning = com.qqmusictv.ui.navigation.LocalNavigationReturn.current?.restoring == true
    LaunchedEffect(tabBarFocused, returning) { if (tabBarFocused && !returning) listState.animateScrollToItem(0) }

    Box(modifier.fillMaxSize().background(AppPalette.background)) {
        LazyColumn(
            state = listState,
            modifier = Modifier.align(Alignment.TopCenter).fillMaxSize(),
            contentPadding = PaddingValues(start = pageHorizontalInset, end = pageHorizontalInset, top = 100.dp, bottom = 48.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(tr(R.string.msg_182), fontSize = 32.sp, fontWeight = FontWeight.Bold,
                        color = AppPalette.primary)
                    Text(tr(R.string.msg_183), fontSize = 13.sp, color = AppPalette.secondary)
                }
            }

            item {
                Box(Modifier.returnToTabOnUp(onReturnToTab)) {
                    SettingsSection(tx("音乐源与账号", "Music source & accounts")) {
                        Stepper(
                            tx("启动默认浏览音源", "Default browse source"),
                            tx(activeSource.labelZh, activeSource.labelEn),
                            tx("资料库与播放已自动双源互通；此处仅设浏览与搜索默认音源（也可在页面顶部直接切换）", "Library & playback are dual-source; sets default Browse/Search source"),
                            onDec = {
                                val next = if (activeSource == com.qqmusictv.data.netease.MeloSourceMode.QQ) com.qqmusictv.data.netease.MeloSourceMode.NETEASE else com.qqmusictv.data.netease.MeloSourceMode.QQ
                                com.qqmusictv.data.netease.NeteaseEngine.setActiveSource(next); onDataRefresh()
                            },
                            onInc = {
                                val next = if (activeSource == com.qqmusictv.data.netease.MeloSourceMode.QQ) com.qqmusictv.data.netease.MeloSourceMode.NETEASE else com.qqmusictv.data.netease.MeloSourceMode.QQ
                                com.qqmusictv.data.netease.NeteaseEngine.setActiveSource(next); onDataRefresh()
                            }
                        )
                        SettingDivider()
                        ActionSettingRow(tx("QQ 音乐账号", "QQ Music account"), if (qqLoggedIn) tr(R.string.msg_368) else tr(R.string.msg_361), trailing = if (qqLoggedIn) tr(R.string.msg_366) else tr(R.string.msg_367)) { showQQNativeQr = true }
                        if (qqLoggedIn) {
                            SettingDivider()
                            ActionSettingRow(tx("退出 QQ 音乐登录", "Sign out QQ Music"), tx("清除本机保存的 QQ 音乐登录状态", "Remove the QQ Music sign-in saved on this TV"), danger = true) { confirmLogout = true }
                        }
                        SettingDivider()
                        ActionSettingRow(
                            tx("网易云音乐账号", "NetEase Cloud Music account"),
                            if (ncmLoggedIn) tx("已登录：$ncmNick（点击可切换账号）", "Signed in: $ncmNick") else tx("未登录，点击使用网易云 App 大屏扫码", "Not signed in; scan QR with NetEase App"),
                            trailing = if (ncmLoggedIn) tx("已登录", "Signed in") else tx("扫码登录", "Scan QR"),
                        ) { showNeteaseQr = true }
                        if (ncmLoggedIn) {
                            SettingDivider()
                            ActionSettingRow(tx("退出网易云登录", "Sign out NetEase"), tx("清除本机保存的网易云登录凭证", "Remove saved NetEase credentials"), danger = true) {
                                com.qqmusictv.data.netease.NeteaseEngine.logout(); ncmLoggedIn = false; ncmNick = ""; onDataRefresh()
                            }
                        }
                    }
                }
            }

            item { LanguageSettingsSection() }
            item {
                SettingsSection(tx("外观", "Appearance")) {
                    val dark = AppPalette.isDark
                    Stepper(tx("界面模式", "Appearance"), if (dark) tx("深色", "Dark") else tx("浅色", "Light"),
                        tx("选择应用界面的显示模式", "Choose the app appearance"),
                        { AppPalette.setDark(ctx, false) },
                        { AppPalette.setDark(ctx, true) },
                        decEnabled = dark, incEnabled = !dark)
                    SettingDivider()
                    Toggle(
                        tx("降低透明度", "Reduce Transparency"),
                        AppPalette.reduceTransparency,
                        tx("将导航胶囊、弹窗等液态玻璃降级为高对比纯色表面（遵循 Apple HIG 无障碍规范）", "Replace translucent Liquid Glass surfaces with high-contrast solid fills")
                    ) { AppPalette.setReduceTransparency(ctx, !AppPalette.reduceTransparency) }
                    SettingDivider()
                    Toggle(
                        tx("减弱动态效果", "Reduce Motion"),
                        AppPalette.reduceMotion,
                        tx("减少界面过渡与焦点缩放动效（遵循 tvOS 26 无障碍规范）", "Minimize transitions and focus motion effects")
                    ) { AppPalette.setReduceMotion(ctx, !AppPalette.reduceMotion) }
                }
            }
            item {
                SettingsSection(tr(R.string.playback_section)) {
                    val qEntries = com.qqmusictv.data.netease.MeloAudioQuality.entries
                    val qIdx = qEntries.indexOf(audioQuality).coerceAtLeast(0)
                    Stepper(
                        tx("音质偏好", "Audio quality"),
                        tx(audioQuality.labelZh, audioQuality.labelEn),
                        tx("优先按所选音质取链，账号无权限时自动平滑降级（切歌立即生效）", "Preferred streaming quality with automatic fallback"),
                        onDec = {
                            val next = qEntries[(qIdx - 1).coerceAtLeast(0)]
                            audioQuality = next; com.qqmusictv.data.netease.NeteaseEngine.setAudioQuality(next)
                            (ctx.applicationContext as? com.qqmusictv.QQMusicTvApp)?.webServer?.clearStreamCache()
                        },
                        onInc = {
                            val next = qEntries[(qIdx + 1).coerceAtMost(qEntries.lastIndex)]
                            audioQuality = next; com.qqmusictv.data.netease.NeteaseEngine.setAudioQuality(next)
                            (ctx.applicationContext as? com.qqmusictv.QQMusicTvApp)?.webServer?.clearStreamCache()
                        },
                        decEnabled = qIdx > 0, incEnabled = qIdx < qEntries.lastIndex
                    )
                    SettingDivider()
                    Stepper(tr(R.string.msg_187), tr(R.string.msg_188).format(com.qqmusictv.i18n.AppLanguage.locale, state.crossfadeMs / 1000f),
                        tr(R.string.msg_189), { vm.setCrossfade(com.qqmusictv.data.CrossfadePreferences.step(state.crossfadeMs, -1)) },
                        { vm.setCrossfade(com.qqmusictv.data.CrossfadePreferences.step(state.crossfadeMs, 1)) })
                    SettingDivider()
                    Toggle(tr(R.string.msg_193), pstate.volumeLeveling, tr(R.string.msg_194)) { playerVm.toggleVolumeLeveling() }
                    SettingDivider()
                    Toggle(tr(R.string.msg_195), pstate.backgroundPlayEnabled, tr(R.string.msg_196)) { playerVm.toggleBackgroundPlay() }
                }
            }
            item {
                SettingsSection(tr(R.string.msg_197)) {
                    Stepper(tr(R.string.msg_198), pstate.fluidQuality.label, tr(R.string.msg_199),
                        { playerVm.stepFluidQuality(-1) }, { playerVm.stepFluidQuality(1) })
                    SettingDivider()
                    Stepper(tr(R.string.msg_200), lyricsScaleLabel(pstate.lyricsScale), tr(R.string.msg_201),
                        { playerVm.stepLyricsScale(-1) }, { playerVm.stepLyricsScale(1) })
                    SettingDivider()
                    Toggle(tr(R.string.msg_202), pstate.motionArtworkEnabled, tr(R.string.msg_203)) { playerVm.toggleMotionArtwork() }
                    SettingDivider()
                    Toggle(tr(R.string.msg_204), pstate.artworkRounded, tr(R.string.msg_205)) { playerVm.toggleArtworkRounded() }
                    SettingDivider()
                    Toggle(tx("自动开启歌词翻译", "Auto-show lyric translation"), pstate.showLyricTranslation,
                        tx("播放外文歌曲时自动在歌词下方显示翻译", "Automatically display translated lyrics when available")) { playerVm.toggleLyricTranslation() }
                }
            }
            item {
                Text(tr(R.string.msg_206),
                    color = AppPalette.secondary, fontSize = 12.sp, lineHeight = 18.sp,
                    modifier = Modifier.padding(horizontal = 4.dp))
            }

            item {
                SettingsSection(tr(R.string.msg_208)) {
                    Stepper(tr(R.string.msg_209), remoteLabel(remote), tr(R.string.msg_210),
                        { stepRemote(-1) }, { stepRemote(1) })
                    SettingDivider()
                    Toggle(tr(R.string.msg_211), pstate.avSyncAuto, tr(R.string.msg_212)) {
                        playerVm.setAvSyncAuto(!pstate.avSyncAuto)
                    }
                    SettingDivider()
                    Stepper(tr(R.string.msg_213), tr(R.string.msg_214, state.lyricsOffsetMs), tr(R.string.msg_215),
                        { vm.setLyricsOffset(state.lyricsOffsetMs - 50) }, { vm.setLyricsOffset(state.lyricsOffsetMs + 50) })
                    SettingDivider()
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(tr(R.string.msg_216), fontSize = 14.sp, fontWeight = FontWeight.Bold,
                            color = AppPalette.primary)
                        Text(com.qqmusictv.i18n.AppLanguage.outputLabel(pstate.avOutputLabel) + if (pstate.avSyncAuto && pstate.avOnBluetooth) tr(R.string.msg_217) else "",
                            fontSize = 12.sp, lineHeight = 18.sp, color = AppPalette.secondary)
                    }
                }
            }
            item {
                CacheSettingsSection(state.cacheCapacityGb, state.cacheUsedBytes, state.cacheBusy,
                    state.cacheMessage, vm::setCacheCapacity, vm::clearCache)
            }
            if (state.hasMUT) item { SettingsSection(tr(R.string.msg_218)) { PhoneServerRow(state.webServerUrl, playerVm) } }
            item {
                SettingsSection(tx("关于", "About")) {
                    val details = when (update.phase) {
                        "checking" -> tx("正在检查更新…", "Checking for updates…")
                        "available" -> tx("发现新版本 ${update.info?.version}", "Update available: ${update.info?.version}")
                        "latest" -> tx("当前已是最新版本", "You're up to date")
                        "downloading" -> tx("正在下载 ${update.progress}%", "Downloading ${update.progress}%")
                        "ready", "permission" -> tx("安装包已下载，点击继续安装", "Download complete; select to install")
                        "incompatible" -> tx("新版本不支持当前系统", "The update requires a newer Android version")
                        "error", "downloadError", "installError" -> tx("检查或安装失败，点击重试", "Update failed; select to retry")
                        else -> tx("点击检查更新", "Select to check for updates")
                    }
                    ActionSettingRow(tx("当前版本 ${com.qqmusictv.BuildConfig.VERSION_NAME}", "Version ${com.qqmusictv.BuildConfig.VERSION_NAME}"), details) {
                        if (update.phase == "ready" || update.phase == "permission") vm.installUpdate()
                        else vm.checkUpdates(manual = true)
                    }
                    SettingDivider()
                    ActionSettingRow(
                        tx("扫码导出诊断报告", "Export diagnostic report via QR"),
                        if (exportingLogs) tx("正在打包完整诊断报告与 logcat…", "Packaging full diagnostics and logcat…")
                        else tx("打包设备状态、双源配置、崩溃堆栈、网络日志与 logcat（melo_debug_*.zip）", "Zip bundle of device state, crashes, network logs, app logs & logcat"),
                        trailing = if (exportingLogs) tx("打包中…", "Packing…") else tx("生成二维码", "Show QR"),
                        enabled = !exportingLogs,
                    ) {
                        if (exportingLogs) return@ActionSettingRow
                        exportingLogs = true
                        devScope.launch {
                            val url = runCatching {
                                kotlinx.coroutines.withTimeoutOrNull(8_000L) { vm.buildDebugLogs() }.orEmpty()
                            }.getOrDefault("")
                            exportingLogs = false
                            if (url.isBlank()) {
                                android.widget.Toast.makeText(
                                    ctx,
                                    tx("诊断报告打包失败，请确认局域网服务已开启", "Failed to build diagnostic bundle; check LAN server"),
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                            } else {
                                debugLogsTitle = tx("诊断报告", "Diagnostic report")
                                debugLogsSubtitle = tx("手机扫码下载完整诊断日志包（melo_debug_*.zip）", "Scan with phone to download melo_debug_*.zip")
                                debugLogsUrl = url
                                showDebugLogsQr = true
                            }
                        }
                    }
                    SettingDivider()
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(tx("反馈与建议", "Feedback & suggestions"), fontSize = 14.sp, fontWeight = FontWeight.Bold,
                            color = AppPalette.primary)
                        Text(tx("如有问题或建议，欢迎联系开发者。",
                            "For questions or suggestions, please contact the developer."),
                            fontSize = 12.sp, lineHeight = 18.sp, color = AppPalette.secondary)
                    }
                }
            }
            item {
                val cardShape = RoundedCornerShape(16.dp)
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(cardShape)
                        .background(AppPalette.surface, cardShape)
                        .border(1.dp, MeloGlass.cardRim(), cardShape)
                ) {
                    ActionSettingRow(tr(R.string.msg_232), tr(R.string.msg_233), danger = true) { confirmReset = true }
                }
            }
        }
    }

    if (showQQNativeQr) com.qqmusictv.ui.components.QQNativeQrLoginDialog(
        lanUrl = state.webServerUrl,
        onSuccess = {
            showQQNativeQr = false
            qqLoggedIn = qqCookies.hasLogin()
            (ctx.applicationContext as? com.qqmusictv.QQMusicTvApp)?.webServer?.clearStreamCache()
            if (qqLoggedIn) onDataRefresh()
        },
        onSwitchToWeChat = {
            showQQNativeQr = false
            showQQWebLogin = true
        },
        onDismiss = { showQQNativeQr = false },
    )
    if (showQQWebLogin) QQWebLoginDialog(onClose = {
        showQQWebLogin = false
        qqLoggedIn = qqCookies.hasLogin()
        (ctx.applicationContext as? com.qqmusictv.QQMusicTvApp)?.webServer?.clearStreamCache()
        if (qqLoggedIn) onDataRefresh()
    })

    if (showNeteaseQr) com.qqmusictv.ui.components.NeteaseQrLoginDialog(
        lanUrl = state.webServerUrl,
        onSuccess = { acc ->
            showNeteaseQr = false; ncmLoggedIn = acc.loggedIn; ncmNick = acc.nickname
            if (activeSource != com.qqmusictv.data.netease.MeloSourceMode.NETEASE) {
                com.qqmusictv.data.netease.NeteaseEngine.setActiveSource(com.qqmusictv.data.netease.MeloSourceMode.NETEASE)
            }
            onDataRefresh()
        },
        onDismiss = { showNeteaseQr = false }
    )
    if (showDebugLogsQr) DebugLogsQrDialog(
        url = debugLogsUrl,
        title = debugLogsTitle,
        subtitle = debugLogsSubtitle,
        onDismiss = { showDebugLogsQr = false }
    )

    if (confirmLogout) {
        com.qqmusictv.ui.components.ConfirmationDialog(
            title = tx("退出登录", "Sign out"),
            message = tx("退出后需要重新扫码登录才能继续使用 QQ 音乐，确定退出吗？",
                "You will need to scan the QR code again to use QQ Music. Sign out now?"),
            confirmLabel = tx("退出登录", "Sign out"),
            confirmColor = com.qqmusictv.ui.theme.AppPalette.accent,
            onDismiss = { confirmLogout = false },
            onConfirm = {
                confirmLogout = false
                playerVm.stopPlayback()
                qqCookies.clear()
                com.qqmusictv.data.qq.QQQrLoginClient.clearWebViewSession(ctx)
                (ctx.applicationContext as? com.qqmusictv.QQMusicTvApp)?.webServer?.clearStreamCache()
                qqLoggedIn = false
                vm.logout()
                onDataRefresh()
            },
        )
    }

    if (confirmReset) {
        ResetAppDialog(onDismiss = { confirmReset = false }) {
            val am = ctx.getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager
            am.clearApplicationUserData()
        }
    }
    if (update.manualResult) {
        val title = when (update.phase) {
            "available" -> tx("发现新版本", "Update available")
            "latest" -> tx("当前已是最新版本", "You're up to date")
            "permission" -> tx("允许安装应用", "Allow app installation")
            "incompatible" -> tx("暂无法更新", "Update unavailable")
            else -> tx("更新失败", "Update failed")
        }
        val message = when (update.phase) {
            "available" -> "${update.info?.version}\n${update.info?.notes.orEmpty()}"
            "latest" -> tx("当前版本已是最新版本。", "You have the latest version.")
            "permission" -> tx("请允许从此来源安装，返回后点击「确定」以继续安装。", "Allow installation from this source, then return and select OK to continue installation.")
            "incompatible" -> tx("新版本需要更新的 Android 系统。", "The new version requires a newer Android version.")
            else -> updateFailureMessage(english)
        }
        com.qqmusictv.ui.components.ConfirmationDialog(title = title, message = message,
            confirmLabel = if (update.phase == "available") tx("更新", "Update") else tx("确定", "OK"),
            onDismiss = vm::dismissUpdateResult,
            onConfirm = { when (update.phase) { "available" -> vm.downloadUpdate(); "permission" -> { vm.dismissUpdateResult(); vm.installUpdate() }; else -> vm.dismissUpdateResult() } })
    }
}

@Composable
internal fun ResetAppDialog(onDismiss: () -> Unit, onReset: () -> Unit) {
    com.qqmusictv.ui.components.ConfirmationDialog(
        title = tr(R.string.msg_238), message = tr(R.string.msg_239),
        confirmLabel = tr(R.string.msg_240), confirmColor = com.qqmusictv.ui.theme.AppPalette.accent, onDismiss = onDismiss, onConfirm = onReset,
    )
}

@Composable
private fun PhoneServerRow(webServerUrl: String, playerVm: PlayerViewModel) {
    var enabled by remember { mutableStateOf(playerVm.webServerEnabled()) }
    Column {
        Toggle(tr(R.string.msg_241), enabled, tr(R.string.msg_242)) {
            enabled = !enabled; playerVm.setWebServerEnabled(enabled)
        }
        if (enabled) {
            SettingDivider()
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (webServerUrl.isNotEmpty()) webServerUrl else tr(R.string.msg_243),
                    fontSize = 14.sp, fontFamily = FontFamily.Monospace, color = AppPalette.secondary)
                if (webServerUrl.isNotEmpty()) Text(tr(R.string.msg_244), fontSize = 12.sp, color = AppPalette.secondary)
            }
        }
    }
}

/** Calm / Normal / Strong / Crazy for the beat-reaction multiplier. */
internal fun intensityLabel(f: Float): String = when {
    f < 0.8f -> tr(R.string.msg_248)
    f < 1.5f -> tr(R.string.msg_007)
    f < 2.5f -> tr(R.string.msg_249)
    else     -> tr(R.string.msg_250)
}

internal fun orbSpeedLabel(f: Float): String = when {
    f < 0.85f -> tr(R.string.msg_251)
    f < 1.3f  -> tr(R.string.msg_007)
    else      -> tr(R.string.msg_252)
}

internal fun lyricsScaleLabel(f: Float): String = when {
    f < 0.9f  -> tr(R.string.msg_253)
    f < 1.1f  -> tr(R.string.msg_254)
    f < 1.4f  -> tr(R.string.msg_007)
    f < 1.8f  -> tr(R.string.msg_255)
    else      -> tr(R.string.msg_256)
}

@Composable
private fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    val cardShape = RoundedCornerShape(16.dp)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionLabel(title)
        Column(
            Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(AppPalette.surface, cardShape)
                .border(1.dp, MeloGlass.cardRim(), cardShape),
            content = content,
        )
    }
}

@Composable
private fun SettingDivider() {
    Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp).height(0.75.dp).background(AppPalette.adaptive(Color(0xFFE0E0E5), Color(0x18FFFFFF))))
}

@Composable
private fun RowScope.SettingText(label: String, sub: String) {
    Column(Modifier.weight(1f).padding(end = 20.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(label, fontSize = 16.sp, fontWeight = FontWeight.Bold,
            color = AppPalette.primary)
        Text(sub, fontSize = 12.sp, lineHeight = 18.sp, color = AppPalette.secondary)
    }
}

@Composable
internal fun Stepper(label: String, value: String, sub: String, onDec: () -> Unit, onInc: () -> Unit, modifier: Modifier = Modifier, decEnabled: Boolean = true, incEnabled: Boolean = true) {
    Row(modifier.fillMaxWidth().heightIn(min = 84.dp).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically) {
        SettingText(label, sub)
        Row(Modifier.width(190.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            StepBtn("−", onDec, decEnabled)
            Text(value, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                color = AppPalette.adaptive(Color(0xFF3C3C43), Color(0xFFF2F2F7)),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.weight(1f))
            StepBtn("+", onInc, incEnabled)
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun StepBtn(symbol: String, onClick: () -> Unit, enabled: Boolean = true) {
    var focused by remember { mutableStateOf(false) }
    val fill = if (focused) MeloGlass.buttonFocusedFill() else MeloGlass.buttonUnfocusedFill()
    val rim = if (focused) MeloGlass.buttonFocusedRim() else MeloGlass.buttonUnfocusedRim()
    val ink = when {
        !enabled -> AppPalette.adaptive(Color(0x553C3C43), Color(0x44FFFFFF))
        focused -> Color.White
        else -> AppPalette.adaptive(Color(0xFF3C3C43), Color(0xFFE5E5EA))
    }
    val noBorder = Border(BorderStroke(0.dp, Color.Transparent))
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(38.dp).onFocusChanged { focused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(ContentActionShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = Color.Transparent,
            pressedContainerColor = Color.Transparent,
            disabledContainerColor = Color.Transparent,
            contentColor = ink,
            focusedContentColor = ink,
        ),
        border = ClickableSurfaceDefaults.border(border = noBorder, focusedBorder = noBorder, pressedBorder = noBorder),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .clip(ContentActionShape)
                .background(fill, ContentActionShape)
                .border(1.dp, rim, ContentActionShape),
            Alignment.Center,
        ) {
            Text(symbol, fontSize = 20.sp, color = ink)
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun Toggle(label: String, on: Boolean, sub: String, enabled: Boolean = true, onToggle: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val rowShape = RoundedCornerShape(12.dp)
    val noBorder = Border(BorderStroke(0.dp, Color.Transparent))
    Surface(
        onClick = onToggle,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(rowShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = Color.Transparent,
            pressedContainerColor = Color.Transparent,
        ),
        border = ClickableSurfaceDefaults.border(border = noBorder, focusedBorder = noBorder, pressedBorder = noBorder),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 84.dp)
                .then(
                    if (focused) Modifier
                        .background(MeloGlass.rowFocusedFill(), rowShape)
                        .border(1.dp, MeloGlass.rowFocusedRim(), rowShape)
                    else Modifier
                )
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SettingText(label, sub)
            Box(Modifier.width(48.dp).height(28.dp)
                .background(if (on) AppPalette.accent else AppPalette.adaptive(Color(0xFFD2D2D7), Color(0xFF48484D)), RoundedCornerShape(50)),
                contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart) {
                Box(Modifier.padding(3.dp).size(22.dp).background(if (on) AppPalette.contentOn(AppPalette.accent) else Color.White, RoundedCornerShape(50)))
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, fontSize = 18.sp, color = AppPalette.primary, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 4.dp))
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ActionSettingRow(label: String, description: String, trailing: String? = null, danger: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val rowShape = RoundedCornerShape(12.dp)
    val noBorder = Border(BorderStroke(0.dp, Color.Transparent))
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = Color.Transparent,
            pressedContainerColor = Color.Transparent,
        ),
        border = ClickableSurfaceDefaults.border(border = noBorder, focusedBorder = noBorder, pressedBorder = noBorder),
        shape = ClickableSurfaceDefaults.shape(rowShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 84.dp)
                .then(
                    if (focused) Modifier
                        .background(MeloGlass.rowFocusedFill(), rowShape)
                        .border(1.dp, MeloGlass.rowFocusedRim(), rowShape)
                    else Modifier
                )
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(label, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                    color = if (danger) AppPalette.primary else AppPalette.primary)
                Text(description, fontSize = 12.sp, lineHeight = 18.sp, color = AppPalette.secondary)
            }
            if (trailing != null) Text(trailing, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                color = if (focused) Color.White else AppPalette.secondary,
                modifier = Modifier.padding(end = 8.dp))
            Text("›", fontSize = 22.sp, color = if (focused) Color.White else AppPalette.secondary)
        }
    }
}

internal fun cacheBytesLabel(bytes: Long): String = if (bytes < 1_000_000_000L)
    (if (com.qqmusictv.i18n.AppLanguage.code == "en") "%.0f MB" else "%.0fM").format(java.util.Locale.ROOT, bytes.coerceAtLeast(0) / 1_000_000.0)
else (if (com.qqmusictv.i18n.AppLanguage.code == "en") "%.2f GB" else "%.2fG").format(java.util.Locale.ROOT, bytes / 1_000_000_000.0)

@Composable
internal fun CacheSettingsSection(capacityGb: Int, usedBytes: Long, busy: Boolean, message: String,
    onCapacity: (Int) -> Unit, onClear: () -> Unit) {
    var confirmClear by remember { mutableStateOf(false) }
    val progress = (usedBytes.toDouble() / (capacityGb * 1_000_000_000L)).toFloat().coerceIn(0f, 1f)
    SettingsSection(tr(R.string.msg_258)) {
        Stepper(tr(R.string.msg_259), if (com.qqmusictv.i18n.AppLanguage.code == "en") "$capacityGb GB" else "${capacityGb}G", tr(R.string.msg_260),
            { onCapacity((capacityGb - 1).coerceAtLeast(1)) },
            { onCapacity((capacityGb + 1).coerceAtMost(10)) },
            decEnabled = !busy && capacityGb > 1, incEnabled = !busy && capacityGb < 10)
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(tr(R.string.msg_261, cacheBytesLabel(usedBytes), capacityGb), fontSize = 12.sp, color = AppPalette.secondary)
                Text("${(progress * 100).toInt()}%", fontSize = 12.sp, color = AppPalette.secondary)
            }
            Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50))
                .background(AppPalette.adaptive(Color(0xFFE0E0E5), Color(0xFF3A3A3E))).semantics {
                    contentDescription = tr(R.string.msg_262)
                    progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f)
                }) {
                Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(AppPalette.accent))
            }
            if (message.isNotEmpty()) Text(com.qqmusictv.i18n.AppLanguage.message(message).orEmpty(), fontSize = 12.sp, lineHeight = 18.sp, color = AppPalette.secondary)
        }
        SettingDivider()
        ActionSettingRow(if (busy) tr(R.string.msg_263) else tr(R.string.msg_264), tr(R.string.msg_265), enabled = !busy, onClick = { confirmClear = true })
    }
    if (confirmClear) {
        ClearCacheDialog(onDismiss = { confirmClear = false }) {
            confirmClear = false
            if (!busy) onClear()
        }
    }
}

@Composable
internal fun ClearCacheDialog(onDismiss: () -> Unit, onClear: () -> Unit) {
    com.qqmusictv.ui.components.ConfirmationDialog(
        title = tr(R.string.msg_266), message = tr(R.string.msg_267),
        confirmLabel = tr(R.string.msg_268), onDismiss = onDismiss, onConfirm = onClear,
    )
}

@Composable
internal fun LanguageSettingsSection() {
    SettingsSection(tr(R.string.msg_310)) {
        val choice = com.qqmusictv.i18n.AppLanguage.choice
        val choices = com.qqmusictv.i18n.LanguageChoice.entries
        val label = when (choice) {
            com.qqmusictv.i18n.LanguageChoice.System -> tr(R.string.msg_311)
            com.qqmusictv.i18n.LanguageChoice.Chinese -> "简体中文"
            com.qqmusictv.i18n.LanguageChoice.English -> "English"
        }
        fun changeLanguage(direction: Int) {
            com.qqmusictv.i18n.AppLanguage.select(choices[(choice.ordinal + direction + choices.size) % choices.size])
        }
        Stepper(tr(R.string.msg_313), label, tr(R.string.msg_314),
            { changeLanguage(-1) }, { changeLanguage(1) })
    }
}
