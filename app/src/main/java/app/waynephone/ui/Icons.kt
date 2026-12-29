package app.waynephone.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Flight
import androidx.compose.material.icons.outlined.Hotel
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Photo
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Dehaze
import androidx.compose.material.icons.outlined.Thunderstorm
import androidx.compose.material.icons.outlined.Umbrella
import androidx.compose.material.icons.outlined.WbCloudy
import androidx.compose.material.icons.outlined.WbSunny
import app.waynephone.TileIcon
import app.waynephone.data.Sky

fun TileIcon.vector(): ImageVector = when (this) {
    TileIcon.PHONE -> Icons.Outlined.Call
    TileIcon.CHAT -> Icons.Outlined.ChatBubbleOutline
    TileIcon.CAMERA -> Icons.Outlined.PhotoCamera
    TileIcon.PHOTO -> Icons.Outlined.Photo
    TileIcon.VIDEO -> Icons.Outlined.Videocam
    TileIcon.MUSIC -> Icons.Outlined.MusicNote
    TileIcon.WEB -> Icons.Outlined.Language
    TileIcon.MAIL -> Icons.Outlined.Email
    TileIcon.STAR -> Icons.Outlined.StarOutline
    TileIcon.APPS -> Icons.Outlined.Apps
    TileIcon.SETTINGS -> Icons.Outlined.Tune
    TileIcon.FOLDER -> Icons.Outlined.Folder
    TileIcon.LODGING -> Icons.Outlined.Hotel
    TileIcon.AIRPLANE -> Icons.Outlined.Flight
    TileIcon.MONUMENT -> WashingtonMonument
    TileIcon.GOOGLE -> GoogleG
}

/** The Washington Monument, for DC. Material has no icon of it, so it's drawn here in the same 24 dp outlined style. */
private val WashingtonMonument: ImageVector by lazy {
    ImageVector.Builder("WashingtonMonument", 24.dp, 24.dp, 24f, 24f).addPath(
        addPathNodes("M12,1L14.5,4.5L15.5,19H8.5L9.5,4.5ZM12,4.2L11.4,5.1L10.6,17H13.4L12.6,5.1ZM2,20H22V22H2Z"),
        pathFillType = PathFillType.EvenOdd,
        fill = SolidColor(Color.Black),
    ).build()
}

/** Google's "G" in one color, so it takes the tile's color like the rest. Its path fills all 24 dp, so it's shrunk to match them. */
private val GoogleG: ImageVector by lazy {
    ImageVector.Builder("GoogleG", 24.dp, 24.dp, 24f, 24f)
        .addGroup(scaleX = 0.8f, scaleY = 0.8f, pivotX = 12f, pivotY = 12f)
        .addPath(
            addPathNodes(
                "M12.48 10.92v3.28h7.84c-.24 1.84-.853 3.187-1.787 4.133-1.147 1.147-2.933 2.4-6.053 2.4-4.827 0-8.6-3.893-8.6-8.72" +
                    "s3.773-8.72 8.6-8.72c2.6 0 4.507 1.027 5.907 2.347l2.307-2.307C18.747 1.44 16.133 0 12.48 0 5.867 0 .307 5.387.307 12" +
                    "s5.56 12 12.173 12c3.573 0 6.267-1.173 8.373-3.36 2.16-2.16 2.84-5.213 2.84-7.667 0-.76-.053-1.467-.173-2.053H12.48z",
            ),
            fill = SolidColor(Color.Black),
        )
        .clearGroup()
        .build()
}

fun Sky.vector(): ImageVector = when (this) {
    Sky.CLEAR -> Icons.Outlined.WbSunny
    Sky.PARTLY -> Icons.Outlined.WbCloudy
    Sky.CLOUDY -> Icons.Outlined.Cloud
    Sky.FOG -> Icons.Outlined.Dehaze
    Sky.RAIN -> Icons.Outlined.Umbrella
    Sky.SNOW -> Icons.Outlined.AcUnit
    Sky.STORM -> Icons.Outlined.Thunderstorm
}
