package com.tftcomps.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * A few Material icons that live outside material-icons-core, drawn
 * from the official Material path data so we don't need the huge
 * extended icon pack.
 */
private fun matIcon(name: String, pathData: String): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        .addPath(
            PathParser().parsePathString(pathData).toNodes(),
            fill = SolidColor(Color.Black)
        )
        .build()

object AppIcons {
    val Copy: ImageVector by lazy {
        matIcon(
            "AppCopy",
            "M16 1H4c-1.1 0-2 .9-2 2v14h2V3h12V1zm3 4H8c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h11c1.1 0 2-.9 2-2V7c0-1.1-.9-2-2-2zm0 16H8V7h11v14z"
        )
    }
    val Expand: ImageVector by lazy {
        matIcon(
            "AppExpand",
            "M21 11V3h-8l3.29 3.29-10 10L3 13v8h8l-3.29-3.29 10-10L21 11z"
        )
    }
    val Minus: ImageVector by lazy {
        matIcon("AppMinus", "M19 13H5v-2h14v2z")
    }
    val Pip: ImageVector by lazy {
        matIcon(
            "AppPip",
            "M19 7h-8v6h8V7zm2-4H3c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h18c1.1 0 2-.9 2-2V5c0-1.1-.9-2-2-2zm0 16H3V5h18v14z"
        )
    }
    val Code: ImageVector by lazy {
        matIcon(
            "AppCode",
            "M9.4 16.6L4.8 12l4.6-4.6L8 6l-6 6 6 6 1.4-1.4zm5.2 0l4.6-4.6-4.6-4.6L16 6l6 6-6 6-1.4-1.4z"
        )
    }
    val Chevron: ImageVector by lazy {
        matIcon("AppChevron", "M10 6L8.59 7.41 13.17 12l-4.58 4.59L10 18l6-6z")
    }
    val ChevronDown: ImageVector by lazy {
        matIcon("AppChevronDown", "M16.59 8.59L12 13.17 7.41 8.59 6 10l6 6 6-6z")
    }
    val ChevronUp: ImageVector by lazy {
        matIcon("AppChevronUp", "M12 8l-6 6 1.41 1.41L12 10.83l4.59 4.58L18 14z")
    }
    val Back: ImageVector by lazy {
        matIcon("AppBack", "M15.41 7.41L14 6l-6 6 6 6 1.41-1.41L10.83 12z")
    }
    val BarChart: ImageVector by lazy {
        matIcon("AppBarChart", "M4 10h3.5v10H4zM10.25 4h3.5v16h-3.5zM16.5 13H20v7h-3.5z")
    }
    // Material "people": the Double Up destination (two players),
    // outside material-icons-core like the rest of this file.
    val People: ImageVector by lazy {
        matIcon(
            "AppPeople",
            "M16 11c1.66 0 2.99-1.34 2.99-3S17.66 5 16 5c-1.66 0-3 1.34-3 3s1.34 3 3 3zm-8 0c1.66 0 2.99-1.34 2.99-3S9.66 5 8 5C6.34 5 5 6.34 5 8s1.34 3 3 3zm0 2c-2.33 0-7 1.17-7 3.5V19h14v-2.5c0-2.33-4.67-3.5-7-3.5zm8 0c-.29 0-.62.02-.97.05 1.16.84 1.97 1.97 1.97 3.45V19h6v-2.5c0-2.33-4.67-3.5-7-3.5z"
        )
    }
    val Globe: ImageVector by lazy {
        matIcon(
            "AppGlobe",
            "M11.99 2C6.47 2 2 6.48 2 12s4.47 10 9.99 10C17.52 22 22 17.52 22 12S17.52 2 11.99 2zm6.93 6h-2.95c-.32-1.25-.78-2.45-1.38-3.56 1.84.63 3.37 1.91 4.33 3.56zM12 4.04c.83 1.2 1.48 2.53 1.91 3.96h-3.82c.43-1.43 1.08-2.76 1.91-3.96zM4.26 14C4.1 13.36 4 12.69 4 12s.1-1.36.26-2h3.38c-.08.66-.14 1.32-.14 2 0 .68.06 1.34.14 2H4.26zm.82 2h2.95c.32 1.25.78 2.45 1.38 3.56-1.84-.63-3.37-1.9-4.33-3.56zm2.95-8H5.08c.96-1.66 2.49-2.93 4.33-3.56C8.81 5.55 8.35 6.75 8.03 8zM12 19.96c-.83-1.2-1.48-2.53-1.91-3.96h3.82c-.43 1.43-1.08 2.76-1.91 3.96zm2.34-1.4c.6-1.11 1.06-2.31 1.38-3.56h2.95c-.96 1.65-2.49 2.93-4.33 3.56zM16.36 14c.08-.66.14-1.32.14-2 0-.68-.06-1.34-.14-2h3.38c.16.64.26 1.31.26 2s-.1 1.36-.26 2h-3.38z"
        )
    }
}
