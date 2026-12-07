# Melo TV

Clean-room native Android TV multi-source music & HD MV player built with Kotlin, Jetpack Compose for TV, and AndroidX Media3.

## Highlights
- **Multi-Source Engine**: Native QQ Music (dynamic DJB2 `g_tk`, full paginated playlists & Liked Songs, created + collected playlists, QQ/WeChat login support) + NetEase Cloud Music (strict 800–803 QR state machine with `MUSIC_U` verification, 24h auto token refresh, full `trackIds` pagination) + optional Apple Music LAN token extension.
- **Audio & HD MV**: 4-tier audio quality selector (Hi-Res/Dolby -> SQ FLAC -> HQ 320k -> Standard), `freeTrialInfo` trial badge & cross-source rescue, plus dedicated HD/4K/HDR/Dolby MV playback.
- **60fps Ambient TV UX**: Lightweight 32×32 artwork palette extraction driving single-pass GPU radial-gradient flowing aurora (zero blur overhead), Apple Music-style two-pane playlist detail, bilingual scrolling lyrics with jump-to-line, SmartTube-style long-press quick actions, and deterministic D-pad focus.
- **Security & Ops**: Android Keystore AES-256-GCM credential vault, multi-mirror auto-updater (`latest.json`), sanitized LAN diagnostic log export, and automated `:app:testReleaseUnitTest` CI gate.
