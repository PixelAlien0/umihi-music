package ca.ilianokokoro.umihi.music

import android.app.Application
import ca.ilianokokoro.umihi.music.core.AppContainer
import ca.ilianokokoro.umihi.music.core.AppGraph
import ca.ilianokokoro.umihi.music.core.cache.CoilImageLoader
import ca.ilianokokoro.umihi.music.core.managers.NotificationManager
import ca.ilianokokoro.umihi.music.core.youtube.YoutubeExtractor
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import org.schabi.newpipe.extractor.NewPipe

class Umihi : Application(), SingletonImageLoader.Factory {

    val container: AppGraph by lazy { AppContainer(this) }

    override fun onCreate() {
        super.onCreate()

        NotificationManager.init(this)
        NewPipe.init(YoutubeExtractor())
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        return CoilImageLoader.get(context)
    }
}