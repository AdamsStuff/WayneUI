package app.waynephone.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Photo
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.ui.graphics.vector.ImageVector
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
