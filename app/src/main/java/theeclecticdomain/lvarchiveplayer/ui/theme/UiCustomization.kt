package theeclecticdomain.lvarchiveplayer.ui.theme

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import theeclecticdomain.lvarchiveplayer.core.AppPrefs

@Immutable
data class UiCustomization(
    val enabled: Boolean = false,

    // Global (non-player) background behavior
    val backgroundMode: BackgroundMode = BackgroundMode.MOSAIC,
    val backgroundColorArgb: Int = 0xCC0B0B0D.toInt(), // default: dark scrim-ish
    val backgroundImageUri: String? = null,

    // Global color overrides
    val textColorArgb: Int = 0xFFF2F2F5.toInt(),
    val buttonColorArgb: Int = 0xFF7AA2FF.toInt(),

    // Now Playing customization
    val bookmarkIconShape: BookmarkIconShape = BookmarkIconShape.ROUNDED,

    // Progress / seek visuals
    val progressStyle: ProgressStyle = ProgressStyle.RECT,
    val progressLayout: ProgressLayout = ProgressLayout.STACKED,
    val progressShape: ProgressShape = ProgressShape.ROUNDED,
    val progressColorArgb: Int = 0xFF7AA2FF.toInt(),
) {
    fun backgroundColor(): Color = colorFromArgbInt(backgroundColorArgb)
    fun textColor(): Color = colorFromArgbInt(textColorArgb)
    fun buttonColor(): Color = colorFromArgbInt(buttonColorArgb)
    fun progressColor(): Color = colorFromArgbInt(progressColorArgb)

    companion object {
        fun load(ctx: Context): UiCustomization = AppPrefs.uiCustomization(ctx)
        fun save(ctx: Context, cfg: UiCustomization) = AppPrefs.setUiCustomization(ctx, cfg)
    }
}

enum class BackgroundMode(val id: String) {
    MOSAIC("mosaic"),
    IMAGE("image"),
    SOLID("solid");

    companion object {
        fun parse(s: String?): BackgroundMode = values().firstOrNull { it.id == s } ?: MOSAIC
    }
}

enum class BookmarkIconShape(val id: String) {
    NONE("none"),
    CIRCLE("circle"),
    ROUNDED("rounded"),
    PILL("pill");

    companion object {
        fun parse(s: String?): BookmarkIconShape = values().firstOrNull { it.id == s } ?: ROUNDED
    }
}

enum class ProgressStyle(val id: String) {
    RECT("rect"),
    WAVY("wavy");

    companion object {
        fun parse(s: String?): ProgressStyle = values().firstOrNull { it.id == s } ?: RECT
    }
}

enum class ProgressLayout(val id: String) {
    STACKED("stacked"),
    SIDE_BY_SIDE("side_by_side");

    companion object {
        fun parse(s: String?): ProgressLayout = values().firstOrNull { it.id == s } ?: STACKED
    }
}

enum class ProgressShape(val id: String) {
    SQUARE("square"),
    ROUNDED("rounded"),
    PILL("pill");

    companion object {
        fun parse(s: String?): ProgressShape = values().firstOrNull { it.id == s } ?: ROUNDED
    }
}

/** Compose Color helper: convert Android-style ARGB Int into Compose Color. */
fun colorFromArgbInt(argb: Int): Color =
    Color((argb.toLong() and 0xFFFFFFFFL))
