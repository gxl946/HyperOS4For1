package io.github.gxl946.hyperos4for1

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

private fun builder(name: String): ImageVector.Builder = ImageVector.Builder(
    name = name,
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
)

private fun ImageVector.Builder.fillPath(pathData: String): ImageVector.Builder =
    addPath(
        pathData = PathParser().parsePathString(pathData).toNodes(),
        fill = SolidColor(Color.Black),
    )

private fun ImageVector.Builder.strokePath(
    pathData: String,
    strokeWidth: Float,
): ImageVector.Builder =
    addPath(
        pathData = PathParser().parsePathString(pathData).toNodes(),
        fill = null,
        stroke = SolidColor(Color.Black),
        strokeLineWidth = strokeWidth,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    )

val PreviewHomeIcon: ImageVector by lazy {
    builder("PreviewHome")
        .fillPath("M12 3.2 3.4 10a1 1 0 0 0 .6 1.8H5v7.4c0 .8.6 1.4 1.4 1.4h3.4v-5.1c0-.6.5-1.1 1.1-1.1h2.2c.6 0 1.1.5 1.1 1.1v5.1h3.4c.8 0 1.4-.6 1.4-1.4v-7.4h1a1 1 0 0 0 .6-1.8L12 3.2Z")
        .build()
}

val PreviewFunctionsIcon: ImageVector by lazy {
    builder("PreviewFunctions")
        .strokePath("M4 6h16M4 12h16M4 18h16", 2f)
        .fillPath("M8 4.7a1.3 1.3 0 1 0 0 2.6 1.3 1.3 0 1 0 0-2.6Z")
        .fillPath("M8 10.7a1.3 1.3 0 1 0 0 2.6 1.3 1.3 0 1 0 0-2.6Z")
        .fillPath("M8 16.7a1.3 1.3 0 1 0 0 2.6 1.3 1.3 0 1 0 0-2.6Z")
        .build()
}

val PreviewAboutIcon: ImageVector by lazy {
    builder("PreviewAbout")
        .fillPath("M12 2.6a9.4 9.4 0 1 0 0 18.8 9.4 9.4 0 0 0 0-18.8Zm0 4.5a1.25 1.25 0 1 1 0 2.5 1.25 1.25 0 0 1 0-2.5Zm-1.2 4.1h2.4v6.1h-2.4v-6.1Z")
        .build()
}