package com.qqmusictv.media

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat

/**
 * 轻量前台服务：只负责挂起一个常驻通知，把进程从 "cached playing" 提升到
 * "foreground service"，从而避免被 TV 系统的低内存杀手（LMKD）杀掉。
 *
 * 播放器本体仍在 PlayerViewModel 里（Activity/ViewModel 生命周期），这个 Service
 * 不持有 player、不维护 MediaSession — 它只是 Android 要求的"播放音频期间保活"
 * 的必要外壳。
 *
 * 生命周期：
 *   play → startForeground() (FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
 *   pause/stop → stopService() + onDestroy() stopForeground()
 *
 * Android 14 (API 34) / targetSdk 35 合规：
 * - 返回 START_NOT_STICKY 且对 intent == null 直接 stopSelf()，避免 LMKD 查杀后
 *   系统后台重建 Service 时触发 ForegroundServiceStartNotAllowedException 或僵尸通知。
 * - stopPlayback 使用 ctx.stopService() 而非 ctx.startService(ACTION_STOP)，避免后台
 *   停播时触发 BackgroundServiceStartNotAllowedException 导致通知无法移除。
 */
class MediaPlaybackService : Service() {

    private var nm: NotificationManager? = null

    override fun onCreate() {
        super.onCreate()
        nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        ensureChannel()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channelId = CHANNEL_ID
            if (nm?.getNotificationChannel(channelId) == null) {
                val channel = NotificationChannel(
                    channelId,
                    "Melo 播放中",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "音乐播放中"
                    setShowBadge(false)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        setAllowBubbles(false)
                    }
                }
                nm?.createNotificationChannel(channel)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val hadPendingStart = pendingStart.getAndSet(false)
        val shouldStop = pendingStop.getAndSet(false) || intent == null || intent.action == ACTION_STOP
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        } else {
            0
        }
        if (shouldStop) {
            // Android 14: 若刚调用了 startForegroundService() 又立即停播，必须先完成一次 startForeground
            // 再执行 stopForeground/stopSelf，避免系统主循环异步抛出 ForegroundServiceDidNotStartInTimeException。
            if (hadPendingStart) {
                runCatching {
                    ServiceCompat.startForeground(this, NOTIF_ID, buildNotification(intent ?: Intent()), fgsType)
                }
            }
            runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
            stopSelf()
            return START_NOT_STICKY
        }
        runCatching {
            ServiceCompat.startForeground(this, NOTIF_ID, buildNotification(intent!!), fgsType)
        }.onFailure {
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun buildNotification(intent: Intent): Notification {
        val title = intent.getStringExtra(EXTRA_TITLE) ?: "正在播放"
        val artist = intent.getStringExtra(EXTRA_ARTIST) ?: ""
        val album = intent.getStringExtra(EXTRA_ALBUM) ?: ""
        val contentText = if (artist.isNotEmpty()) artist else album

        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)?.apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingContentIntent = launchIntent?.let {
            android.app.PendingIntent.getActivity(
                this, 0, it,
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
            )
        }

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(title)
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)

        if (pendingContentIntent != null) builder.setContentIntent(pendingContentIntent)

        return builder.build()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
        nm = null
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "xtune_playback"
        private const val NOTIF_ID = 1001
        const val ACTION_STOP = "com.qqmusictv.media.STOP"
        const val EXTRA_TITLE = "title"
        const val EXTRA_ARTIST = "artist"
        const val EXTRA_ALBUM = "album"
        private val pendingStart = java.util.concurrent.atomic.AtomicBoolean(false)
        private val pendingStop = java.util.concurrent.atomic.AtomicBoolean(false)

        /** 启动前台 Service（在播放时调用）。 */
        fun startPlayback(
            ctx: Context,
            title: String? = null,
            artist: String? = null,
            album: String? = null
        ) {
            pendingStop.set(false)
            pendingStart.set(true)
            val intent = Intent(ctx, MediaPlaybackService::class.java).apply {
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_ARTIST, artist)
                putExtra(EXTRA_ALBUM, album)
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    ctx.startForegroundService(intent)
                } else {
                    ctx.startService(intent)
                }
            }.onFailure {
                pendingStart.set(false)
            }
        }

        /** 停止前台 Service（暂停/停止播放时调用；若 startForeground 尚未入站则标记等待 onStartCommand 收口）。 */
        fun stopPlayback(ctx: Context) {
            if (pendingStart.get()) {
                pendingStop.set(true)
                return
            }
            pendingStop.set(false)
            runCatching { ctx.stopService(Intent(ctx, MediaPlaybackService::class.java)) }
        }
    }
}
