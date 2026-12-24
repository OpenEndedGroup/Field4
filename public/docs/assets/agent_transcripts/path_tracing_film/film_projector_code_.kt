import afield.media.video.videoFrames
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Annabelle Whitford's serpentine dance, filmed for Edison in 1895 and tinted by hand.
val film = "python/fieldcv/samples/annabelle_serpentine_dance.mp4"
val picturesPerSecond = 10.0
val projector = screen

frames {
    // Decoding and cutting up the picture happen on a worker; the tracer takes the newest one each frame.
    withContext(Dispatchers.Default) {
        while (true) {
            for (picture in videoFrames(film, width = 480, fps = picturesPerSecond, start = 7.8, duration = 13.3)) {
                // Keep the dancer and the dark behind her, not the bright stage under her feet.
                projector.show(picture.crop(40, 12, 400, 252))
                delay((1000 / picturesPerSecond).toLong())
            }
        }
    }
}
