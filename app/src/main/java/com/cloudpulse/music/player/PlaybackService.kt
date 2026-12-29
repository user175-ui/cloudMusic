package com.cloudpulse.music.player

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.cloudpulse.music.CloudPulseApp
import com.cloudpulse.music.MainActivity
import com.cloudpulse.music.R
import com.cloudpulse.music.data.local.AudioCacheManager
import com.cloudpulse.music.data.model.ReverbEngineMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * 后台常驻媒体播放服务：支持锁屏与通知栏媒体卡片、蓝牙耳机上下首切歌、多音源共存与动态上限边播边存。
 */
class PlaybackService : MediaSessionService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaSession: MediaSession? = null

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val app = application as CloudPulseApp

        // 显式注册 Media3 通知提供器：统一中文通知渠道名与透明底状态栏音符图标，驱动通知栏与锁屏媒体卡片
        val notificationProvider = DefaultMediaNotificationProvider.Builder(this)
            .setChannelId("cloudpulse_playback")
            .setChannelName(R.string.playback_notification_channel)
            .build()
        notificationProvider.setSmallIcon(R.drawable.ic_notification_music)
        setMediaNotificationProvider(notificationProvider)

        val audioCacheManager = app.container.audioCacheManager

        // 使用不带登录 Cookie 的媒体客户端拉取音频 CDN
        val okhttpFactory = OkHttpDataSource.Factory(app.container.mediaHttpClient)
        val upstreamFactory = DefaultDataSource.Factory(this, okhttpFactory)
        val cacheDataSourceFactory = CacheDataSource.Factory()
            .setCache(audioCacheManager.simpleCache)
            .setUpstreamDataSourceFactory(upstreamFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

        // 仅对我喜欢的歌曲（带 liked_ 缓存 Key）启用边播边存，其他歌曲直连播放不落盘
        val selectiveDataSourceFactory = DataSource.Factory {
            LikedOnlyCacheDataSource(
                cacheDataSource = cacheDataSourceFactory.createDataSource(),
                upstreamDataSource = upstreamFactory.createDataSource()
            )
        }

        // 监听设置页「边播边存上限」(512MB / 1G / 3G / 5G)，实时更新缓存淘汰阈值
        serviceScope.launch {
            app.container.preferences.audioCacheLimit
                .distinctUntilChanged()
                .collect { limit ->
                    audioCacheManager.updateMaxBytes(limit.maxBytes)
                }
        }

        val equalizerProcessor = app.container.equalizerProcessor
        val soundEffectProcessor = app.container.soundEffectProcessor
        val impulseStore = app.container.impulseResponseStore
        serviceScope.launch {
            app.container.preferences.equalizerConfig
                .distinctUntilChanged()
                .collect { config ->
                    equalizerProcessor.updateConfig(config)
                }
        }

        val activeSampleRateFlow = MutableStateFlow(soundEffectProcessor.currentSampleRate())
        soundEffectProcessor.setOnSampleRateChangedListener { newRate ->
            activeSampleRateFlow.value = newRate
        }

        serviceScope.launch {
            app.container.preferences.soundEffectConfig
                .distinctUntilChanged()
                .collect { config ->
                    soundEffectProcessor.updateConfig(config)
                }
        }

        // 当启用卷积空间、切换脉冲或音频流采样率变化时，后台异步加载/重采样对应脉冲并无锁切换
        serviceScope.launch {
            combine(
                app.container.preferences.soundEffectConfig.distinctUntilChanged(),
                app.container.preferences.customImpulses.distinctUntilChanged(),
                activeSampleRateFlow
            ) { fxConfig, customList, sampleRate ->
                Triple(fxConfig, customList, sampleRate)
            }.collectLatest { (fxConfig, customList, sampleRate) ->
                if (fxConfig.enabled &&
                    fxConfig.reverbMode == ReverbEngineMode.CONVOLUTION &&
                    fxConfig.reverbWet >= 0.02f
                ) {
                    val ir = impulseStore.loadImpulse(
                        impulseId = fxConfig.selectedImpulseId,
                        targetSampleRate = sampleRate,
                        customItems = customList
                    )
                    if (ir != null) {
                        soundEffectProcessor.updateImpulseResponse(fxConfig.selectedImpulseId, ir)
                    }
                }
            }
        }

        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioProcessors(arrayOf(equalizerProcessor, soundEffectProcessor))
                    .build()
            }
        }

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        // 默认不抢占独占音频焦点（allowSimultaneousPlayback = true），允许与其他音源同时播放
        val exoPlayer = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(selectiveDataSourceFactory))
            .setAudioAttributes(audioAttributes, false)
            .setHandleAudioBecomingNoisy(true)
            .build()

        // 监听设置页「允许与其他应用同时播放」开关，实时切换音频焦点策略
        serviceScope.launch {
            app.container.preferences.allowSimultaneousPlayback
                .distinctUntilChanged()
                .collect { allowSimultaneous ->
                    exoPlayer.setAudioAttributes(audioAttributes, !allowSimultaneous)
                }
        }

        // 用 ForwardingPlayer 暴露上下首切歌能力，让通知栏、锁屏卡片与蓝牙耳机直接触发队列切歌
        val playerController = app.container.playerController
        val sessionPlayer = object : ForwardingPlayer(exoPlayer) {
            override fun getAvailableCommands(): Player.Commands {
                return super.getAvailableCommands().buildUpon()
                    .addAll(
                        Player.COMMAND_SEEK_TO_PREVIOUS,
                        Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                        Player.COMMAND_SEEK_TO_NEXT,
                        Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM
                    )
                    .build()
            }

            override fun isCommandAvailable(command: Int): Boolean {
                return when (command) {
                    Player.COMMAND_SEEK_TO_PREVIOUS,
                    Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                    Player.COMMAND_SEEK_TO_NEXT,
                    Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> true
                    else -> super.isCommandAvailable(command)
                }
            }

            override fun hasPreviousMediaItem(): Boolean =
                playerController.uiState.value.queue.isNotEmpty() || super.hasPreviousMediaItem()

            override fun hasNextMediaItem(): Boolean =
                playerController.uiState.value.queue.isNotEmpty() || super.hasNextMediaItem()

            override fun seekToPrevious() {
                playerController.playPrev()
            }

            override fun seekToPreviousMediaItem() {
                playerController.playPrev()
            }

            override fun seekToNext() {
                playerController.playNext()
            }

            override fun seekToNextMediaItem() {
                playerController.playNext()
            }
        }

        val sessionActivityIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        mediaSession = MediaSession.Builder(this, sessionPlayer)
            .setSessionActivity(sessionActivityIntent)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    @OptIn(UnstableApi::class)
    override fun onDestroy() {
        (application as? CloudPulseApp)?.container?.soundEffectProcessor
            ?.setOnSampleRateChangedListener(null)
        serviceScope.cancel()
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }
}

/**
 * 路由数据源：仅当请求携带喜欢的歌曲缓存 Key 时走 CacheDataSource，其余直连上游不写入磁盘缓存。
 */
@OptIn(UnstableApi::class)
private class LikedOnlyCacheDataSource(
    private val cacheDataSource: DataSource,
    private val upstreamDataSource: DataSource
) : DataSource {

    private var activeDataSource: DataSource? = null

    override fun addTransferListener(transferListener: TransferListener) {
        cacheDataSource.addTransferListener(transferListener)
        upstreamDataSource.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val target = if (AudioCacheManager.isLikedCacheKey(dataSpec.key)) {
            cacheDataSource
        } else {
            upstreamDataSource
        }
        activeDataSource = target
        return target.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        return activeDataSource?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT
    }

    override fun getUri(): Uri? = activeDataSource?.uri

    override fun getResponseHeaders(): Map<String, List<String>> =
        activeDataSource?.responseHeaders ?: emptyMap()

    override fun close() {
        try {
            activeDataSource?.close()
        } finally {
            activeDataSource = null
        }
    }
}
