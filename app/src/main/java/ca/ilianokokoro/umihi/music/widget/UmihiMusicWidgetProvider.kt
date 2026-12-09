package ca.ilianokokoro.umihi.music.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import ca.ilianokokoro.umihi.music.MainActivity
import ca.ilianokokoro.umihi.music.R
import ca.ilianokokoro.umihi.music.audio.PlaybackService
import ca.ilianokokoro.umihi.music.core.managers.PlayerManager

class UmihiMusicWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val currentSong = PlayerManager.getCurrentSong()
        val isPlaying = PlayerManager.isPlaying
        for (appWidgetId in appWidgetIds) {
            appWidgetManager.updateAppWidget(
                appWidgetId,
                buildRemoteViews(
                    context = context,
                    title = currentSong?.title,
                    artist = currentSong?.artists,
                    isPlaying = isPlaying,
                    artwork = null,
                )
            )
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val action = intent.action ?: return
        if (action !in CONTROL_ACTIONS) return

        val controller = PlayerManager.currentController
        if (controller != null) {
            when (action) {
                ACTION_PLAY_PAUSE -> if (controller.isPlaying) controller.pause() else controller.play()
                ACTION_NEXT -> {
                    controller.seekToNextMediaItem()
                    controller.prepare()
                }
                ACTION_PREVIOUS -> {
                    controller.seekToPreviousMediaItem()
                    controller.prepare()
                }
            }
        } else {
            val serviceIntent = Intent(context, PlaybackService::class.java).apply {
                this.action = action
            }
            runCatching {
                ContextCompat.startForegroundService(context, serviceIntent)
            }
        }
    }

    companion object {
        const val ACTION_PLAY_PAUSE = "ca.ilianokokoro.umihi.music.widget.PLAY_PAUSE"
        const val ACTION_NEXT = "ca.ilianokokoro.umihi.music.widget.NEXT"
        const val ACTION_PREVIOUS = "ca.ilianokokoro.umihi.music.widget.PREVIOUS"

        private val CONTROL_ACTIONS = setOf(ACTION_PLAY_PAUSE, ACTION_NEXT, ACTION_PREVIOUS)

        fun updateAll(
            context: Context,
            title: String?,
            artist: String?,
            isPlaying: Boolean,
            artwork: Bitmap? = null,
        ) {
            runCatching {
                val appWidgetManager = AppWidgetManager.getInstance(context)
                val componentName = ComponentName(context, UmihiMusicWidgetProvider::class.java)
                val ids = appWidgetManager.getAppWidgetIds(componentName)
                if (ids.isEmpty()) return

                val views = buildRemoteViews(context, title, artist, isPlaying, artwork)
                for (id in ids) {
                    appWidgetManager.updateAppWidget(id, views)
                }
            }
        }

        private fun buildRemoteViews(
            context: Context,
            title: String?,
            artist: String?,
            isPlaying: Boolean,
            artwork: Bitmap?,
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_now_playing)
            views.setTextViewText(
                R.id.widget_title,
                title?.takeIf { it.isNotBlank() } ?: context.getString(R.string.widget_not_playing)
            )
            views.setTextViewText(
                R.id.widget_artist,
                artist?.takeIf { it.isNotBlank() } ?: context.getString(R.string.app_name)
            )
            views.setImageViewResource(
                R.id.widget_play_pause,
                if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
            )
            if (artwork != null) {
                views.setImageViewBitmap(R.id.widget_artwork, artwork)
            } else {
                views.setImageViewResource(R.id.widget_artwork, R.mipmap.icon_round)
            }

            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val launchPendingIntent = PendingIntent.getActivity(
                context,
                0,
                launchIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            views.setOnClickPendingIntent(R.id.widget_root, launchPendingIntent)

            views.setOnClickPendingIntent(
                R.id.widget_prev,
                controlPendingIntent(context, 1, ACTION_PREVIOUS)
            )
            views.setOnClickPendingIntent(
                R.id.widget_play_pause,
                controlPendingIntent(context, 2, ACTION_PLAY_PAUSE)
            )
            views.setOnClickPendingIntent(
                R.id.widget_next,
                controlPendingIntent(context, 3, ACTION_NEXT)
            )
            return views
        }

        private fun controlPendingIntent(
            context: Context,
            requestCode: Int,
            action: String,
        ): PendingIntent {
            val intent = Intent(context, UmihiMusicWidgetProvider::class.java).apply {
                this.action = action
            }
            return PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        }
    }
}
