package com.tftcomps.app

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
}
