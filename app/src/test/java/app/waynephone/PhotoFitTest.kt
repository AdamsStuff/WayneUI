package app.waynephone

import app.waynephone.data.PhotoFit
import app.waynephone.data.fitPhoto
import org.junit.Assert.assertEquals
import org.junit.Test

/** How a background photo is cut to the A54's 1080x2340 screen. */
class PhotoFitTest {
    private fun fit(w: Int, h: Int) = fitPhoto(w, h, 1080, 2340)

    @Test fun widePhotoKeepsItsMiddle() = assertEquals(PhotoFit(3120, 2340, 1020, 0, 1080, 2340), fit(4000, 3000))

    @Test fun tallerThanTheScreenKeepsItsMiddle() = assertEquals(PhotoFit(1080, 4320, 0, 990, 1080, 2340), fit(2000, 8000))

    @Test fun smallPhotoIsOnlyCut() = assertEquals(PhotoFit(600, 468, 192, 0, 216, 468), fit(600, 468))

    @Test fun everyShapeStaysInsideThePhoto() {
        for (w in listOf(1, 7, 1079, 1080, 4000, 12000)) for (h in listOf(1, 9, 2339, 2340, 3000, 12000)) {
            val f = fit(w, h)
            assert(f.left >= 0 && f.top >= 0 && f.cropWidth >= 1 && f.cropHeight >= 1) { "$w x $h: $f" }
            assert(f.left + f.cropWidth <= f.width && f.top + f.cropHeight <= f.height) { "$w x $h: $f" }
        }
    }
}
