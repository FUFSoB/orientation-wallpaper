package dev.jt.orientationwallpaper.ui

import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.jt.orientationwallpaper.DimMode
import dev.jt.orientationwallpaper.R
import dev.jt.orientationwallpaper.TextColor
import dev.jt.orientationwallpaper.WallpaperSettings
import dev.jt.orientationwallpaper.WallpaperSlot
import kotlin.math.roundToInt

private const val DIM_STEP = 5

/** [onDimPreview] gets the strength while the slider moves and null once it is released. */
@Composable
fun SettingsCard(
    settings: WallpaperSettings,
    enabled: Boolean,
    onDimPreview: (Int?) -> Unit,
    onChange: ((WallpaperSettings) -> WallpaperSettings) -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Choice(
                    title = R.string.dim_title,
                    description = R.string.dim_description,
                    options = listOf(
                        DimMode.OFF to R.string.dim_off,
                        DimMode.DARK_MODE to R.string.dim_dark_mode,
                        DimMode.ALWAYS to R.string.dim_always,
                    ),
                    selected = settings.dimMode,
                    enabled = enabled,
                    onSelect = { mode -> onChange { it.copy(dimMode = mode) } },
                )
                DimStrength(
                    percent = settings.dimPercent,
                    enabled = enabled && settings.dimMode != DimMode.OFF,
                    onPreview = onDimPreview,
                    onSelect = { percent -> onChange { it.copy(dimPercent = percent) } },
                )
            }
            // Older versions neither let an app choose the text color nor theme from the wallpaper.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Choice(
                    title = R.string.text_color_title,
                    description = R.string.text_color_description,
                    options = listOf(
                        TextColor.AUTOMATIC to R.string.text_color_automatic,
                        TextColor.WHITE to R.string.text_color_white,
                        TextColor.DARK to R.string.text_color_dark,
                    ),
                    selected = settings.textColor,
                    enabled = enabled,
                    onSelect = { color -> onChange { it.copy(textColor = color) } },
                )
                Choice(
                    title = R.string.theme_source_title,
                    description = R.string.theme_source_description,
                    options = listOf(
                        WallpaperSlot.PORTRAIT to R.string.portrait,
                        WallpaperSlot.LANDSCAPE to R.string.landscape,
                    ),
                    selected = settings.themeSource,
                    enabled = enabled,
                    onSelect = { slot -> onChange { it.copy(themeSource = slot) } },
                )
            }
        }
    }
}

@Composable
private fun <T> Choice(
    @StringRes title: Int,
    @StringRes description: Int,
    options: List<Pair<T, Int>>,
    selected: T,
    enabled: Boolean,
    onSelect: (T) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text = stringResource(title), style = MaterialTheme.typography.titleMedium)
        Text(
            text = stringResource(description),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            options.forEachIndexed { index, (value, label) ->
                SegmentedButton(
                    selected = value == selected,
                    onClick = { onSelect(value) },
                    shape = SegmentedButtonDefaults.itemShape(index, options.size),
                    enabled = enabled,
                    colors = SegmentedButtonDefaults.colors(
                        activeContainerColor = MaterialTheme.colorScheme.primary,
                        activeContentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    // The check mark would squeeze longer labels onto two lines.
                    icon = {},
                ) {
                    Text(stringResource(label))
                }
            }
        }
    }
}

@Composable
private fun DimStrength(percent: Int, enabled: Boolean, onPreview: (Int?) -> Unit, onSelect: (Int) -> Unit) {
    val range = WallpaperSettings.DIM_PERCENT_RANGE
    var position by remember(percent) { mutableFloatStateOf(percent.toFloat()) }
    val label = stringResource(R.string.dim_strength, position.roundToInt())
    Column {
        Text(text = label, style = MaterialTheme.typography.bodyMedium)
        Slider(
            value = position,
            onValueChange = {
                position = it
                onPreview(it.roundToInt())
            },
            onValueChangeFinished = {
                onPreview(null)
                onSelect(position.roundToInt())
            },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            steps = (range.last - range.first) / DIM_STEP - 1,
            enabled = enabled,
            modifier = Modifier.semantics { contentDescription = label },
        )
    }
}
