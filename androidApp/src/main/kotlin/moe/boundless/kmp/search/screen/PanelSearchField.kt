package moe.boundless.kmp.search.screen

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.design.TextRole
import moe.boundless.kmp.ui.panel.GlassSurface
import moe.boundless.kmp.ui.theme.Dimens
import moe.boundless.kmp.ui.theme.PanelRadius
import moe.boundless.kmp.ui.theme.PreviewLooks
import moe.boundless.kmp.ui.theme.panel

/**
 * The search input of the Flutter look (design 7.2): one line of 15 text between a prefix search icon and the [trailing] controls,
 * 12 above and below, in a field of the button radius (20 in Liquid Glass). Normal draws the solid card color with a 1 dp hairline;
 * Liquid Glass draws a painted glass field in the accent, with the icon in the accent tint. It is a native text field underneath, so
 * the keyboard, the cursor and the screen reader behave as ever. [modifier] lands on the text field itself, where tests find it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PanelSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    val theme = MaterialTheme.panel
    val shape = theme.shapes.button
    val interaction = remember { MutableInteractionSource() }
    val textStyle = remember(theme) { theme.typography.style(TextRole.Ui).copy(color = theme.text, fontWeight = FontWeight.Normal) }
    val hintStyle = remember(textStyle, theme) { textStyle.copy(color = theme.textMuted) }
    val iconTint = if (theme.isGlass) theme.accent.tint else theme.textMuted
    val colors =
        TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            focusedTextColor = theme.text,
            unfocusedTextColor = theme.text,
            focusedPlaceholderColor = theme.textMuted,
            unfocusedPlaceholderColor = theme.textMuted,
            focusedLeadingIconColor = iconTint,
            unfocusedLeadingIconColor = iconTint,
            focusedTrailingIconColor = theme.textMuted,
            unfocusedTrailingIconColor = theme.textMuted,
            cursorColor = theme.accentInk,
        )
    FieldFrame {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier.fillMaxWidth(),
            textStyle = textStyle,
            singleLine = true,
            cursorBrush = SolidColor(theme.accentInk),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = keyboardActions,
            interactionSource = interaction,
            decorationBox = { inner ->
                TextFieldDefaults.DecorationBox(
                    value = value,
                    innerTextField = inner,
                    enabled = true,
                    singleLine = true,
                    visualTransformation = VisualTransformation.None,
                    interactionSource = interaction,
                    placeholder = { Text(text = placeholder, style = hintStyle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = null,
                            modifier = Modifier.size(SearchRecipes.fieldIconDp(theme.isGlass).dp),
                        )
                    },
                    trailingIcon = trailing,
                    shape = shape,
                    colors = colors,
                    contentPadding =
                        TextFieldDefaults.contentPaddingWithoutLabel(
                            top = SearchRecipes.FIELD_PADDING_Y_DP.dp,
                            bottom = SearchRecipes.FIELD_PADDING_Y_DP.dp,
                        ),
                )
            },
        )
    }
}

/** The solid bordered field of Normal, or the painted glass field of Liquid Glass. */
@Composable
private fun FieldFrame(content: @Composable () -> Unit) {
    val theme = MaterialTheme.panel
    if (theme.isGlass) {
        GlassSurface(
            modifier = Modifier.fillMaxWidth(),
            accent = theme.look.accent,
            radius = PanelRadius.Button,
            padding = PaddingValues(),
        ) { content() }
    } else {
        val shape = theme.shapes.button
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .background(theme.surfaceSolid, shape)
                    .border(BorderStroke(Dimens.dividerFlat, theme.border), shape)
                    .clip(shape),
        ) { content() }
    }
}

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun PanelSearchFieldPreview() =
    PreviewLooks {
        Box(Modifier.padding(24.dp)) {
            PanelSearchField(value = "", onValueChange = {}, placeholder = "Search Alpha Scans and Beta Reader")
        }
    }

@Preview(name = "Typed, all six looks", showBackground = true)
@Composable
private fun PanelSearchFieldTypedPreview() =
    PreviewLooks {
        Box(Modifier.padding(24.dp)) {
            PanelSearchField(value = "dragon", onValueChange = {}, placeholder = "Search")
        }
    }
