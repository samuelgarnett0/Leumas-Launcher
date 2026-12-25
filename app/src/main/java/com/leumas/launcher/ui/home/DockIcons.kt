package com.leumas.launcher.ui.home

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Podcasts
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.SportsBasketball
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.SportsMotorsports
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.SportsTennis
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.leumas.launcher.data.settings.DockAction
import com.leumas.launcher.data.settings.DockItem
import com.leumas.launcher.icons.AppIcon
import com.leumas.launcher.ui.components.artModel

/** The glyphs a button on the bottom bar can wear, by name. */
val DOCK_GLYPHS: Map<String, () -> ImageVector> = linkedMapOf(
    "Home" to { Icons.Filled.Home },
    "Search" to { SearchIcon },
    "Library" to { LibraryIcon },
    "LiveTv" to { Icons.Filled.LiveTv },
    "Soccer" to { Icons.Filled.SportsSoccer },
    "Grid" to { Icons.Filled.GridView },
    "Apps" to { Icons.Filled.Apps },
    "Settings" to { Icons.Filled.Settings },
    "Tune" to { Icons.Filled.Tune },
    "Build" to { Icons.Filled.Build },
    "Movie" to { Icons.Filled.Movie },
    "Tv" to { Icons.Filled.Tv },
    "Play" to { Icons.Filled.PlayCircle },
    "Subscriptions" to { Icons.Filled.Subscriptions },
    "Music" to { Icons.Filled.MusicNote },
    "Headphones" to { Icons.Filled.Headphones },
    "Radio" to { Icons.Filled.Radio },
    "Podcast" to { Icons.Filled.Podcasts },
    "Controller" to { Icons.Filled.SportsEsports },
    "Basketball" to { Icons.Filled.SportsBasketball },
    "Tennis" to { Icons.Filled.SportsTennis },
    "Racing" to { Icons.Filled.SportsMotorsports },
    "Trophy" to { Icons.Filled.EmojiEvents },
    "Chat" to { Icons.Filled.Chat },
    "Forum" to { Icons.Filled.Forum },
    "Email" to { Icons.Filled.Email },
    "Phone" to { Icons.Filled.Call },
    "Camera" to { Icons.Filled.PhotoCamera },
    "Photos" to { Icons.Filled.PhotoLibrary },
    "Video" to { Icons.Filled.Videocam },
    "Web" to { Icons.Filled.Language },
    "Map" to { Icons.Filled.Map },
    "Compass" to { Icons.Filled.Explore },
    "Cart" to { Icons.Filled.ShoppingCart },
    "Bag" to { Icons.Filled.ShoppingBag },
    "Card" to { Icons.Filled.CreditCard },
    "Bank" to { Icons.Filled.AccountBalance },
    "Calendar" to { Icons.Filled.CalendarMonth },
    "Alarm" to { Icons.Filled.Alarm },
    "Note" to { Icons.Filled.EditNote },
    "Folder" to { Icons.Filled.Folder },
    "Download" to { Icons.Filled.Download },
    "Cloud" to { Icons.Filled.Cloud },
    "Lock" to { Icons.Filled.Lock },
    "Bolt" to { Icons.Filled.Bolt },
    "Star" to { Icons.Filled.Star },
    "Heart" to { Icons.Filled.Favorite },
    "Bookmark" to { Icons.Filled.Bookmark },
    "Rocket" to { Icons.Filled.RocketLaunch },
    "Sparkle" to { Icons.Filled.AutoAwesome },
    "Robot" to { Icons.Filled.SmartToy },
    "Code" to { Icons.Filled.Code },
    "Work" to { Icons.Filled.Work },
    "School" to { Icons.Filled.School },
    "Gym" to { Icons.Filled.FitnessCenter },
    "Food" to { Icons.Filled.Restaurant },
    "Coffee" to { Icons.Filled.LocalCafe },
    "Car" to { Icons.Filled.DirectionsCar },
    "Plane" to { Icons.Filled.Flight },
    "Pets" to { Icons.Filled.Pets },
    "Person" to { Icons.Filled.Person },
    "Group" to { Icons.Filled.Group },
    "News" to { Icons.Filled.Newspaper },
    "Book" to { Icons.Filled.MenuBook },
    "Sun" to { Icons.Filled.WbSunny },
    "Light" to { Icons.Filled.Lightbulb },
)

/** A button's icon: a glyph in [tint], or an app's icon or a picture, a little dimmed unless [lit]. */
@Composable
fun DockIcon(item: DockItem, tint: Color, lit: Float, size: Dp, modifier: Modifier = Modifier) {
    val icon = item.icon.ifBlank { if (item.action == DockAction.APP) DockItem.APP_ICON else item.action.icon }
    val picture = when {
        icon == DockItem.APP_ICON -> AppIcon(item.target)
        icon.startsWith("/") -> artModel(icon)
        else -> null
    }
    if (picture != null) AsyncImage(picture, null, modifier.size(size).clip(RoundedCornerShape(size / 4)).alpha(0.7f + 0.3f * lit), contentScale = ContentScale.Crop)
    else Icon((DOCK_GLYPHS[icon] ?: DOCK_GLYPHS.getValue(DockAction.APP.icon))(), null, modifier.size(size), tint = tint)
}
