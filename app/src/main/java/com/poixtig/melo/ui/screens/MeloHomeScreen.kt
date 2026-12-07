package com.poixtig.melo.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.poixtig.melo.BuildConfig
import com.poixtig.melo.data.model.AccountProfile
import com.poixtig.melo.data.model.AmbientBgMode
import com.poixtig.melo.data.model.AudioQuality
import com.poixtig.melo.data.model.MeloMvItem
import com.poixtig.melo.data.model.MeloPlaylist
import com.poixtig.melo.data.model.MeloTrack
import com.poixtig.melo.data.model.MusicSource
import com.poixtig.melo.diag.MeloDiagnostics
import com.poixtig.melo.ui.components.MeloMediaCard
import com.poixtig.melo.ui.components.MeloPillButton
import com.poixtig.melo.ui.components.MeloQrCodeBox
import com.poixtig.melo.ui.components.formatDurationMs
import com.poixtig.melo.ui.theme.MeloColors
import com.poixtig.melo.update.UpdateInfo

enum class HomeTab(val label: String) {
    LIBRARY("音乐库"),
    DISCOVER("发现"),
    MV("MV 专区"),
    SEARCH("搜索"),
    SETTINGS("设置")
}

@Composable
fun MeloHomeScreen(
    activeTab: HomeTab,
    onSelectTab: (HomeTab) -> Unit,
    activeSource: MusicSource,
    accounts: Map<MusicSource, AccountProfile>,
    myPlaylists: List<MeloPlaylist>,
    discoverPlaylists: List<MeloPlaylist>,
    topMvs: List<MeloMvItem>,
    searchResults: List<MeloTrack>,
    isLoading: Boolean,
    currentTrack: MeloTrack?,
    isPlaying: Boolean,
    audioQuality: AudioQuality,
    ambientBgMode: AmbientBgMode,
    crossSourceRescue: Boolean,
    stopOnBackground: Boolean,
    showStatsHud: Boolean,
    lanUrl: String,
    updateInfo: UpdateInfo?,
    updateStatusText: String,
    onOpenPlaylist: (MeloPlaylist) -> Unit,
    onPlayTrack: (MeloTrack, List<MeloTrack>) -> Unit,
    onPlayMv: (MeloMvItem) -> Unit,
    onOpenPlayer: () -> Unit,
    onSearch: (String) -> Unit,
    onSwitchSource: (MusicSource) -> Unit,
    onSelectQuality: (AudioQuality) -> Unit,
    onSelectAmbientBg: (AmbientBgMode) -> Unit,
    onToggleCrossSourceRescue: () -> Unit,
    onToggleStopOnBackground: () -> Unit,
    onToggleStatsHud: () -> Unit,
    onOpenNeteaseQrLogin: () -> Unit,
    onLogoutSource: (MusicSource) -> Unit,
    onCheckUpdate: () -> Unit,
    onInstallUpdate: (UpdateInfo) -> Unit
) {
    val activeAccount = accounts[activeSource]

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 42.dp, vertical = 24.dp)
    ) {
        // Top Apple Music-style floating translucent pill header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Melo",
                    color = MeloColors.TextPrimary,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(MeloColors.AccentSoft)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(activeSource.shortLabel, color = MeloColors.Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.width(24.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HomeTab.entries.forEach { tab ->
                        MeloPillButton(
                            text = tab.label,
                            selected = activeTab == tab,
                            onClick = { onSelectTab(tab) }
                        )
                    }
                }
            }

            if (currentTrack != null) {
                MeloPillButton(
                    text = "${if (isPlaying) "▶ " else "❚❚ "}${currentTrack.title.take(14)}",
                    accent = true,
                    onClick = onOpenPlayer
                )
            }
        }

        // Non-blocking expired credential banner
        if (activeAccount?.expired == true) {
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0x33FBBF24))
                    .border(1.dp, MeloColors.Warning.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "⚠ ${activeSource.displayName}：${activeAccount.statusMessage.ifBlank { "登录凭证已过期，请重新扫码或导入" }}",
                    color = MeloColors.Warning,
                    fontSize = 13.sp
                )
                MeloPillButton(
                    text = "去重新登录",
                    accent = true,
                    onClick = {
                        if (activeSource == MusicSource.NETEASE) onOpenNeteaseQrLogin()
                        else onSelectTab(HomeTab.SETTINGS)
                    }
                )
            }
        }

        Spacer(Modifier.height(18.dp))

        when (activeTab) {
            HomeTab.LIBRARY -> LibraryTabContent(
                activeSource = activeSource,
                account = activeAccount,
                myPlaylists = myPlaylists,
                discoverPlaylists = discoverPlaylists,
                isLoading = isLoading,
                onOpenPlaylist = onOpenPlaylist,
                onOpenNeteaseQrLogin = onOpenNeteaseQrLogin,
                onGoSettings = { onSelectTab(HomeTab.SETTINGS) }
            )

            HomeTab.DISCOVER -> DiscoverTabContent(
                discoverPlaylists = discoverPlaylists,
                topMvs = topMvs.take(8),
                isLoading = isLoading,
                onOpenPlaylist = onOpenPlaylist,
                onPlayMv = onPlayMv
            )

            HomeTab.MV -> MvTabContent(
                topMvs = topMvs,
                isLoading = isLoading,
                onPlayMv = onPlayMv
            )

            HomeTab.SEARCH -> SearchTabContent(
                activeSource = activeSource,
                results = searchResults,
                onSearch = onSearch,
                onPlayTrack = { t -> onPlayTrack(t, searchResults) }
            )

            HomeTab.SETTINGS -> SettingsTabContent(
                activeSource = activeSource,
                accounts = accounts,
                audioQuality = audioQuality,
                ambientBgMode = ambientBgMode,
                crossSourceRescue = crossSourceRescue,
                stopOnBackground = stopOnBackground,
                showStatsHud = showStatsHud,
                lanUrl = lanUrl,
                updateInfo = updateInfo,
                updateStatusText = updateStatusText,
                onSwitchSource = onSwitchSource,
                onSelectQuality = onSelectQuality,
                onSelectAmbientBg = onSelectAmbientBg,
                onToggleCrossSourceRescue = onToggleCrossSourceRescue,
                onToggleStopOnBackground = onToggleStopOnBackground,
                onToggleStatsHud = onToggleStatsHud,
                onOpenNeteaseQrLogin = onOpenNeteaseQrLogin,
                onLogoutSource = onLogoutSource,
                onCheckUpdate = onCheckUpdate,
                onInstallUpdate = onInstallUpdate
            )
        }
    }
}

@Composable
private fun LibraryTabContent(
    activeSource: MusicSource,
    account: AccountProfile?,
    myPlaylists: List<MeloPlaylist>,
    discoverPlaylists: List<MeloPlaylist>,
    isLoading: Boolean,
    onOpenPlaylist: (MeloPlaylist) -> Unit,
    onOpenNeteaseQrLogin: () -> Unit,
    onGoSettings: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(22.dp),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
        if (account?.loggedIn != true) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(MeloColors.SurfaceGlass)
                        .border(1.dp, Color(0x26FFFFFF), RoundedCornerShape(18.dp))
                        .padding(22.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "连接你的 ${activeSource.displayName} 账号",
                            color = MeloColors.TextPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "登录后即可同步“我喜欢的音乐”、全部自建与收藏歌单（全量分页无 100 首截断）以及无损音质。",
                            color = MeloColors.TextSecondary,
                            fontSize = 13.sp
                        )
                    }
                    Spacer(Modifier.width(16.dp))
                    MeloPillButton(
                        text = if (activeSource == MusicSource.NETEASE) "大屏扫码登录" else "前往设置 / 局域网导入",
                        accent = true,
                        onClick = {
                            if (activeSource == MusicSource.NETEASE) onOpenNeteaseQrLogin() else onGoSettings()
                        }
                    )
                }
            }
        } else {
            item {
                Text(
                    text = "我的歌单（${account.nickname} · ${account.vipLabel.ifBlank { activeSource.displayName }}）",
                    color = MeloColors.TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(12.dp))
                if (myPlaylists.isEmpty()) {
                    Text(
                        text = if (isLoading) "正在同步歌单…" else "暂无个人歌单",
                        color = MeloColors.TextSecondary,
                        fontSize = 14.sp
                    )
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(myPlaylists, key = { "${it.source.id}_${it.id}" }) { pl ->
                            MeloMediaCard(
                                title = pl.title,
                                subtitle = pl.subtitle,
                                coverUrl = pl.coverUrl,
                                badge = if (pl.isLikedList) "我喜欢" else "${pl.trackCount}首",
                                onClick = { onOpenPlaylist(pl) }
                            )
                        }
                    }
                }
            }
        }

        if (discoverPlaylists.isNotEmpty()) {
            item {
                Text(
                    text = "精选推荐歌单",
                    color = MeloColors.TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(12.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(discoverPlaylists, key = { "disc_${it.source.id}_${it.id}" }) { pl ->
                        MeloMediaCard(
                            title = pl.title,
                            subtitle = pl.subtitle,
                            coverUrl = pl.coverUrl,
                            badge = pl.source.shortLabel,
                            onClick = { onOpenPlaylist(pl) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscoverTabContent(
    discoverPlaylists: List<MeloPlaylist>,
    topMvs: List<MeloMvItem>,
    isLoading: Boolean,
    onOpenPlaylist: (MeloPlaylist) -> Unit,
    onPlayMv: (MeloMvItem) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(24.dp),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
        item {
            Text("编辑精选歌单", color = MeloColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            if (discoverPlaylists.isEmpty()) {
                Text(if (isLoading) "正在加载推荐歌单…" else "暂无推荐数据", color = MeloColors.TextSecondary)
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(discoverPlaylists, key = { "d_${it.source.id}_${it.id}" }) { pl ->
                        MeloMediaCard(
                            title = pl.title,
                            subtitle = pl.subtitle,
                            coverUrl = pl.coverUrl,
                            badge = "${pl.trackCount}首",
                            onClick = { onOpenPlaylist(pl) }
                        )
                    }
                }
            }
        }
        if (topMvs.isNotEmpty()) {
            item {
                Text("热门高清 MV", color = MeloColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    items(topMvs, key = { "dmv_${it.source.id}_${it.id}" }) { mv ->
                        MeloMediaCard(
                            title = mv.title,
                            subtitle = mv.artist,
                            coverUrl = mv.coverUrl,
                            badge = mv.resolutionLabel,
                            width = 250.dp,
                            aspectRatio = 16f / 9f,
                            onClick = { onPlayMv(mv) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MvTabContent(
    topMvs: List<MeloMvItem>,
    isLoading: Boolean,
    onPlayMv: (MeloMvItem) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Text("高清 MV 专区（1080P / 4K / HDR 直出）", color = MeloColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(14.dp))
        if (topMvs.isEmpty()) {
            Text(if (isLoading) "正在拉取高清 MV 榜单…" else "暂无 MV 数据", color = MeloColors.TextSecondary)
        } else {
            val rows = topMvs.chunked(4)
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = PaddingValues(bottom = 28.dp)
            ) {
                items(rows.size) { rowIdx ->
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        rows[rowIdx].forEach { mv ->
                            MeloMediaCard(
                                title = mv.title,
                                subtitle = "${mv.artist} · ${formatDurationMs(mv.durationMs)}",
                                coverUrl = mv.coverUrl,
                                badge = mv.resolutionLabel,
                                width = 205.dp,
                                aspectRatio = 16f / 9f,
                                onClick = { onPlayMv(mv) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchTabContent(
    activeSource: MusicSource,
    results: List<MeloTrack>,
    onSearch: (String) -> Unit,
    onPlayTrack: (MeloTrack) -> Unit
) {
    var query by remember { mutableStateOf("") }
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("在 ${activeSource.displayName} 中搜索歌名、歌手或专辑…", color = MeloColors.TextMuted) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = MeloColors.TextPrimary,
                    unfocusedTextColor = MeloColors.TextPrimary,
                    focusedBorderColor = MeloColors.Accent,
                    unfocusedBorderColor = Color(0x33FFFFFF)
                ),
                modifier = Modifier.weight(1f)
            )
            MeloPillButton(text = "搜索", accent = true, onClick = { onSearch(query) })
            MeloPillButton(text = "周杰伦", onClick = { query = "周杰伦"; onSearch("周杰伦") })
            MeloPillButton(text = "林俊杰", onClick = { query = "林俊杰"; onSearch("林俊杰") })
            MeloPillButton(text = "陈奕迅", onClick = { query = "陈奕迅"; onSearch("陈奕迅") })
        }
        Spacer(Modifier.height(16.dp))
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 28.dp)
        ) {
            items(results, key = { it.uniqueKey }) { track ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MeloColors.SurfaceGlass)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(track.title, color = MeloColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${track.artist} · ${track.album}", color = MeloColors.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(formatDurationMs(track.durationMs), color = MeloColors.TextMuted, fontSize = 12.sp)
                    Spacer(Modifier.width(12.dp))
                    MeloPillButton(text = "播放", accent = true, onClick = { onPlayTrack(track) })
                }
            }
        }
    }
}

@Composable
private fun SettingsTabContent(
    activeSource: MusicSource,
    accounts: Map<MusicSource, AccountProfile>,
    audioQuality: AudioQuality,
    ambientBgMode: AmbientBgMode,
    crossSourceRescue: Boolean,
    stopOnBackground: Boolean,
    showStatsHud: Boolean,
    lanUrl: String,
    updateInfo: UpdateInfo?,
    updateStatusText: String,
    onSwitchSource: (MusicSource) -> Unit,
    onSelectQuality: (AudioQuality) -> Unit,
    onSelectAmbientBg: (AmbientBgMode) -> Unit,
    onToggleCrossSourceRescue: () -> Unit,
    onToggleStopOnBackground: () -> Unit,
    onToggleStatsHud: () -> Unit,
    onOpenNeteaseQrLogin: () -> Unit,
    onLogoutSource: (MusicSource) -> Unit,
    onCheckUpdate: () -> Unit,
    onInstallUpdate: (UpdateInfo) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        contentPadding = PaddingValues(bottom = 32.dp)
    ) {
        item {
            SettingsCard("主力音源切换与账号状态（三源 Keystore 独立加密隔离）") {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MusicSource.entries.forEach { src ->
                        val prof = accounts[src]
                        val tag = if (prof?.loggedIn == true) "✓ ${src.displayName}" else src.displayName
                        MeloPillButton(
                            text = tag,
                            selected = activeSource == src,
                            accent = activeSource == src,
                            onClick = { onSwitchSource(src) }
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                val cur = accounts[activeSource]
                Text(
                    text = if (cur?.loggedIn == true) {
                        "当前已登录：${cur.nickname}（UID: ${cur.userId} · ${cur.vipLabel}）"
                    } else {
                        "当前状态：${cur?.statusMessage?.ifBlank { "未登录" } ?: "未登录"}"
                    },
                    color = MeloColors.TextSecondary,
                    fontSize = 13.sp
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (activeSource == MusicSource.NETEASE) {
                        MeloPillButton(text = "网易云大屏扫码登录", accent = true, onClick = onOpenNeteaseQrLogin)
                    }
                    if (cur?.loggedIn == true) {
                        MeloPillButton(text = "退出当前音源账号", onClick = { onLogoutSource(activeSource) })
                    }
                }
            }
        }

        item {
            SettingsCard("局域网手机助手（导入 QQ / 网易云 / Apple 凭证 & 导出脱敏日志）") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    MeloQrCodeBox(content = lanUrl, sizeDp = 128.dp)
                    Column {
                        Text("手机浏览器打开或扫码访问：", color = MeloColors.TextSecondary, fontSize = 13.sp)
                        Spacer(Modifier.height(4.dp))
                        Text(lanUrl, color = MeloColors.Accent, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "支持向电视推送 QQ 音乐（含微信登录 Cookie）、网易云 Cookie、Apple Music Token，以及一键下载脱敏诊断报告（melo-tv-report.txt）。",
                            color = MeloColors.TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }

        item {
            SettingsCard("音质偏好与播放策略") {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AudioQuality.entries.forEach { q ->
                        MeloPillButton(
                            text = q.displayName,
                            selected = audioQuality == q,
                            accent = audioQuality == q,
                            onClick = { onSelectQuality(q) }
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MeloPillButton(
                        text = "试听/无版权跨音源补救：${if (crossSourceRescue) "开" else "关"}",
                        selected = crossSourceRescue,
                        onClick = onToggleCrossSourceRescue
                    )
                    MeloPillButton(
                        text = "切后台/息屏严格静音：${if (stopOnBackground) "开" else "关"}",
                        selected = stopOnBackground,
                        onClick = onToggleStopOnBackground
                    )
                    MeloPillButton(
                        text = "播放诊断 HUD：${if (showStatsHud) "开" else "关"}",
                        selected = showStatsHud,
                        onClick = onToggleStatsHud
                    )
                }
            }
        }

        item {
            SettingsCard("视觉背景模式（60fps 轻量化流动极光，零实时模糊卡顿）") {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AmbientBgMode.entries.forEach { mode ->
                        MeloPillButton(
                            text = mode.displayName,
                            selected = ambientBgMode == mode,
                            accent = ambientBgMode == mode,
                            onClick = { onSelectAmbientBg(mode) }
                        )
                    }
                }
            }
        }

        item {
            SettingsCard("版本更新与诊断日志（Melo TV v${BuildConfig.VERSION_NAME}）") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MeloPillButton(text = "检查 GitHub / 镜像源更新", accent = true, onClick = onCheckUpdate)
                    if (updateInfo != null && updateInfo.hasUpdate) {
                        MeloPillButton(
                            text = "立即更新 v${updateInfo.latestVersion}",
                            accent = true,
                            onClick = { onInstallUpdate(updateInfo) }
                        )
                    }
                    if (updateStatusText.isNotBlank()) {
                        Text(updateStatusText, color = MeloColors.TextSecondary, fontSize = 13.sp)
                    }
                }
                Spacer(Modifier.height(10.dp))
                val recent = MeloDiagnostics.recentLines(6)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0x88090A0E))
                        .padding(12.dp)
                ) {
                    recent.forEach { line ->
                        Text(line, color = MeloColors.TextMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MeloColors.SurfaceGlass)
            .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(16.dp))
            .padding(18.dp)
    ) {
        Text(title, color = MeloColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        content()
    }
}
