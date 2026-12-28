package app.waynephone

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.waynephone.data.HomePhoto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Picking, keeping and removing the photo behind home. */
@RunWith(AndroidJUnit4::class)
class HomePhotoTest : WayneTest() {
    private fun pickerGives(uri: Uri) {
        for (action in listOf("android.provider.action.PICK_IMAGES", Intent.ACTION_OPEN_DOCUMENT)) {
            intending(hasAction(action)).respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(uri)))
        }
    }

    @Test
    fun choosingAndRemovingAPhoto() {
        assertHome()
        holdDate()
        tap("Background photo")

        // Not a picture: says so, and home keeps its plain background.
        val junk = File(ctx.cacheDir, "junk.jpg").apply { writeText("not a photo") }
        pickerGives(Uri.fromFile(junk))
        tap("Choose a photo")
        see("That photo couldn't be opened. Try another one.")
        assertNull(HomePhoto.image)

        pickerGives(testPhoto())
        tap("Choose a photo")
        see(hasText("Remove photo") and hasClickAction(), 15_000, "Remove photo")
        assertNotNull(HomePhoto.image)
        pressHome()
        assertHome()

        // It travels with the saved setup.
        val saved = Backup.save(ctx)
        val kept = HomePhoto.bytes(ctx)!!.toList()
        HomePhoto.replace(ctx, null)
        assertTrue(Backup.load(ctx, saved))
        assertEquals(kept, HomePhoto.bytes(ctx)?.toList())

        holdDate()
        tap("Background photo")
        tap("Remove photo")
        see("Choose a photo")
        assertNull(HomePhoto.image)
        assertNull(HomePhoto.bytes(ctx))
        pressHome()
        assertHome()
    }
}
