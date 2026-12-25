package com.leumas.launcher.ui

import androidx.compose.material3.windowsizeclass.WindowHeightSizeClass
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.window.layout.FoldingFeature

/** How the Fold is being held. */
data class Posture(
    /** The inner screen (about 4:3), or anything else with room for wide shelves. */
    val unfolded: Boolean,
    /** Half-folded like a laptop: where the hinge is, in pixels from the top. The hero stays above it. */
    val tabletopHinge: Int? = null,
) {
    companion object {
        fun of(size: WindowSizeClass, hinge: FoldingFeature?): Posture {
            // The cover screen on its side is wide but short, so it keeps the folded layout.
            val unfolded = size.widthSizeClass != WindowWidthSizeClass.Compact && size.heightSizeClass != WindowHeightSizeClass.Compact
            val tabletop = hinge != null && hinge.state == FoldingFeature.State.HALF_OPENED && hinge.orientation == FoldingFeature.Orientation.HORIZONTAL
            return Posture(unfolded, if (unfolded && tabletop) hinge!!.bounds.top else null)
        }
    }
}

/** Things only the activity can do. */
interface SystemHooks {
    val isDefaultHome: Boolean
    val canSeeMedia: Boolean
    fun askToBeHome()
    fun askToSeeMedia()
    fun openLink(url: String)
    /** Asks Android for the widget, sets it up and puts it on the row. */
    fun addWidget(rowId: String, choice: com.leumas.launcher.data.apps.WidgetChoice)
}
