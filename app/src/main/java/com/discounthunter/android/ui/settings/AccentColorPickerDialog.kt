package com.discounthunter.android.ui.settings

import android.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.discounthunter.android.R
import com.discounthunter.android.ui.theme.ACCENT_PRESETS
import com.discounthunter.android.ui.theme.accentArgbToHex
import com.discounthunter.android.ui.theme.accentFor
import com.discounthunter.android.ui.theme.contrastOn
import com.discounthunter.android.ui.theme.isDarkTheme
import com.discounthunter.android.ui.theme.parseAccent
import kotlin.math.roundToInt

/**
 * Picks the app-wide accent colour.
 *
 * The HSV sliders are the primary route: they always produce a fully opaque ARGB value, so the
 * persisted colour can never be an unusable translucent primary. The hex field is a convenience
 * for copy/pasting a brand colour: its raw text is kept separate from the committed colour and is
 * only parsed on IME-done or focus loss, so it never rewrites itself mid-keystroke. [onPick]
 * receives the chosen ARGB, or `null` when the default green is selected — never a concrete green.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccentColorPickerDialog(
    current: ComposeColor?,
    onDismiss: () -> Unit,
    onPick: (Int?) -> Unit,
) {
    // `isDarkTheme` is a @Composable property, so read it here (composable scope) and pass the
    // plain Boolean into the remember lambdas, which are not composable.
    val darkTheme = isDarkTheme
    val defaultArgb = remember(darkTheme) { accentFor(null, darkTheme).toArgb() }
    val initialArgb: Int = remember(current, defaultArgb) { current?.toArgb() ?: defaultArgb }

    // All three survive rotation: an in-progress edit must not be silently reset when the device
    // turns. All are Bundle-savable primitives; the keys still reset them if `current` changes.
    /** The colour actually driving the preview; only this is ever returned by Confirm. */
    var committedArgb by rememberSaveable(initialArgb) { mutableStateOf(initialArgb) }
    /** Raw field text, deliberately not normalised while the user is typing. */
    var hexText by rememberSaveable(initialArgb) { mutableStateOf(accentArgbToHex(initialArgb)) }
    /** True when the built-in green is selected, so Confirm persists `null`. */
    var useDefault by rememberSaveable(initialArgb, current) { mutableStateOf(current == null) }

    val hsv = remember(committedArgb) {
        FloatArray(3).also { Color.colorToHSV(committedArgb, it) }
    }
    val previewColor = ComposeColor(committedArgb)
    val parsedHex = parseAccent(hexText)?.toArgb()
    val hexInvalid = hexText.isNotBlank() && parsedHex == null

    fun applyArgb(argb: Int, isDefault: Boolean = false) {
        committedArgb = argb
        hexText = accentArgbToHex(argb)
        useDefault = isDefault
    }

    fun applyHsv(h: Float, s: Float, v: Float) {
        applyArgb(Color.HSVToColor(floatArrayOf(h, s, v)))
    }

    /** Parse the raw field when editing ends; leave the preview alone for blank/invalid text. */
    fun commitHex() {
        val parsed = parsedHex
        if (parsed == null) {
            hexText = accentArgbToHex(committedArgb)
        } else {
            if (parsed != committedArgb) useDefault = false
            committedArgb = parsed
            hexText = accentArgbToHex(parsed)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_accent)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(72.dp)
                        .background(previewColor, MaterialTheme.shapes.medium)
                        .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.medium),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = accentArgbToHex(committedArgb),
                        style = MaterialTheme.typography.labelLarge,
                        color = contrastOn(previewColor),
                    )
                }

                // One swatch row, shared with the Appearance screen so both write the same ARGB.
                AccentSwatches(
                    selectedArgb = if (useDefault) null else committedArgb,
                    defaultArgb = defaultArgb,
                    customColor = previewColor,
                    onSelect = { argb ->
                        if (argb == null) applyArgb(defaultArgb, isDefault = true)
                        else applyArgb(argb)
                    },
                    onCustom = null,
                )

                Text(
                    stringResource(R.string.accent_hue, hsv[0].roundToInt()),
                    style = MaterialTheme.typography.labelMedium,
                )
                Slider(
                    value = hsv[0],
                    onValueChange = { applyHsv(it, hsv[1], hsv[2]) },
                    valueRange = 0f..360f,
                )

                Text(
                    stringResource(R.string.accent_saturation, (hsv[1] * 100).roundToInt()),
                    style = MaterialTheme.typography.labelMedium,
                )
                Slider(
                    value = hsv[1],
                    onValueChange = { applyHsv(hsv[0], it, hsv[2]) },
                    valueRange = 0f..1f,
                )

                Text(
                    stringResource(R.string.accent_value, (hsv[2] * 100).roundToInt()),
                    style = MaterialTheme.typography.labelMedium,
                )
                Slider(
                    value = hsv[2],
                    onValueChange = { applyHsv(hsv[0], hsv[1], it) },
                    valueRange = 0f..1f,
                )

                OutlinedTextField(
                    value = hexText,
                    onValueChange = { hexText = it },
                    label = { Text(stringResource(R.string.accent_hex)) },
                    singleLine = true,
                    isError = hexInvalid,
                    supportingText = if (hexInvalid) {
                        { Text(stringResource(R.string.accent_invalid)) }
                    } else {
                        null
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { commitHex() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { if (!it.isFocused) commitHex() },
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = !hexInvalid,
                onClick = {
                    // Tapping Confirm can beat focus loss: honour a finished edit first.
                    parsedHex?.let { parsed ->
                        if (parsed != committedArgb) {
                            committedArgb = parsed
                            useDefault = false
                        }
                    }
                    onPick(if (useDefault) null else committedArgb)
                },
            ) {
                Text(stringResource(R.string.accent_apply))
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(android.R.string.cancel))
                }
                TextButton(onClick = { onPick(null) }) {
                    Text(stringResource(R.string.accent_reset))
                }
            }
        },
    )
}

/**
 * The accent presets as circular swatches, plus one custom-colour pen.
 *
 * Shared by the Appearance screen (where a tap persists a preset and the pen opens this dialog)
 * and by the dialog itself (where a tap updates the preview, and the pen is omitted). A selected
 * swatch gets a ring and a check drawn in [contrastOn] so it stays visible on any colour.
 *
 * @param selectedArgb the concrete selected ARGB, or null when the adaptive default is selected.
 * @param defaultArgb the default green for the current palette; the `null` preset resolves to it.
 * @param customColor the colour shown in the pen, i.e. the current value or live dialog preview.
 * @param onSelect receives the chosen ARGB, or null for the adaptive default.
 * @param onCustom opens the picker; null hides the pen (inside the picker itself).
 */
@Composable
internal fun AccentSwatches(
    selectedArgb: Int?,
    defaultArgb: Int,
    customColor: ComposeColor,
    onSelect: (Int?) -> Unit,
    onCustom: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ACCENT_PRESETS.forEach { preset ->
            val argb = preset.argb ?: defaultArgb
            val color = ComposeColor(argb)
            // The adaptive default is represented by a null ARGB, never by its resolved colour.
            val selected = if (preset.argb == null) selectedArgb == null else selectedArgb == argb
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(color)
                    .then(
                        if (selected) {
                            Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                        } else {
                            Modifier
                        },
                    )
                    .clickable { onSelect(preset.argb) },
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        tint = contrastOn(color),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
        if (onCustom != null) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(customColor)
                    .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                    .clickable(onClick = onCustom),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Edit,
                    contentDescription = stringResource(R.string.accent_custom),
                    tint = contrastOn(customColor),
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
