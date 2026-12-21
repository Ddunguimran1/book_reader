package com.bookreader.app.ui

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Line icons from the design board, on a 24 by 24 grid. */
enum class Glyph(path: String, filled: Boolean = false, mirrored: Boolean = false) {
    BOOKS("M5 4h4v16H5zM9 4h4v16H9zM14 5l4-1 3 15-4 1z"),
    PERSON("M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM4 21c0-4 4-6 8-6s8 2 8 6"),
    SEARCH("M11 18a7 7 0 1 0 0-14 7 7 0 0 0 0 14zM16 16l5 5"),
    PLUS("M12 5v14M5 12h14"),
    BACK("M15 5l-7 7 7 7", mirrored = true),
    FORWARD("M9 5l7 7-7 7", mirrored = true),
    UP("M5 15l7-7 7 7"),
    MARK("M6 3h12v18l-6-5-6 5z"),
    MARKED("M6 3h12v18l-6-5-6 5z", filled = true),
    LIST("M9 6h12M9 12h12M9 18h12M4 6h1M4 12h1M4 18h1", mirrored = true),
    CLOSE("M6 6l12 12M18 6L6 18"),
    SORT("M7 4v16M3 16l4 4 4-4M17 20V4M13 8l4-4 4 4"),
    FILE("M6 3h8l5 5v13H6zM14 3v5h5"),
    FOLDER("M3 6h7l2 3h9v11H3z"),
    TYPE("M4 19L10 5l6 14M6 14h8M17 19v-7M20 12v7"),
    MORE("M5 11a1 1 0 1 0 0 2 1 1 0 0 0 0-2zM12 11a1 1 0 1 0 0 2 1 1 0 0 0 0-2zM19 11a1 1 0 1 0 0 2 1 1 0 0 0 0-2z", filled = true),
    NOTE("M4 20l1-4L16 5l3 3L8 19zM14 7l3 3"),
    COPY("M9 9h11v11H9zM5 15H4V4h11v1"),
    SHARE("M12 15V4M8 8l4-4 4 4M5 13v7h14v-7"),
    CHECK("M5 12l5 5L20 7"),
    TRASH("M4 7h16M9 7V4h6v3M6 7l1 14h10l1-14"),
    ;

    val vector: ImageVector = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f, autoMirror = mirrored).addPath(
        addPathNodes(path),
        fill = if (filled) SolidColor(Color.Black) else null,
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 1.7f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    ).build()
}

@Composable
fun Glyph(glyph: Glyph, label: String?, modifier: Modifier = Modifier, size: Dp = 22.dp, tint: Color = LocalContentColor.current) =
    Icon(glyph.vector, label, modifier.size(size), tint)
