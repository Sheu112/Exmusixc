package app.exmusic.exilonium.preferences

import app.exmusic.core.ui.BuiltInFontFamily
import app.exmusic.core.ui.ColorMode
import app.exmusic.core.ui.ColorSource
import app.exmusic.core.ui.Darkness
import app.exmusic.core.ui.ThumbnailRoundness
import app.exmusic.exilonium.GlobalPreferencesHolder
import app.exmusic.exilonium.preferences.OldPreferences.ColorPaletteMode
import app.exmusic.exilonium.preferences.OldPreferences.ColorPaletteName

object AppearancePreferences : GlobalPreferencesHolder() {
    var colorSource by enum(
        when (OldPreferences.oldColorPaletteName) {
            ColorPaletteName.Default, ColorPaletteName.PureBlack -> ColorSource.Default
            ColorPaletteName.Dynamic, ColorPaletteName.AMOLED -> ColorSource.Dynamic
            ColorPaletteName.MaterialYou -> ColorSource.MaterialYou
        }
    )
    var colorMode by enum(
        when (OldPreferences.oldColorPaletteMode) {
            ColorPaletteMode.Light -> ColorMode.Light
            ColorPaletteMode.Dark -> ColorMode.Dark
            ColorPaletteMode.System -> ColorMode.System
        }
    )
    var darkness by enum(
        when (OldPreferences.oldColorPaletteName) {
            ColorPaletteName.Default, ColorPaletteName.Dynamic, ColorPaletteName.MaterialYou -> Darkness.Normal
            ColorPaletteName.PureBlack -> Darkness.PureBlack
            ColorPaletteName.AMOLED -> Darkness.AMOLED
        }
    )
    var aurora by boolean(true)
    var auroraColors by enum(AuroraColors.AlbumCover)
    var auroraTilt by boolean(false)

    /** The colour picked for the aurora (ARGB) when [auroraColors] is Custom. */
    var auroraColor by int(0xFF8C52FF.toInt())

    /** The colour picked for the Custom colour source (ARGB); Dusk purple to start with. */
    var customAccent by int(0xFF8C52FF.toInt())
    var thumbnailRoundness by enum(ThumbnailRoundness.Medium)
    var fontFamily by enum(BuiltInFontFamily.Poppins)
    var applyFontPadding by boolean(false)
    val isShowingThumbnailInLockscreenProperty = boolean(true)
    var isShowingThumbnailInLockscreen by isShowingThumbnailInLockscreenProperty
    var swipeActions by boolean(true)
    var maxThumbnailSize by int(1920)
    var hideExplicit by boolean(false)
    var autoPip by boolean(false)
    var openPlayer by boolean(true)
    var hapticFeedback by boolean(true)
}

/** Where the aurora's colours come from: the playing song's cover, or [AppearancePreferences.auroraColor]. */
enum class AuroraColors { AlbumCover, Custom }
