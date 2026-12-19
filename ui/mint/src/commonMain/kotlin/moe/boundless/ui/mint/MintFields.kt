package moe.boundless.ui.mint

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * The Mint text field: the words on a hairline with no box, a mono [label] above when it has one, and a 2 dp accent bar that grows
 * under the field while it has the focus. [trailing] sits at the end of the line (a clear action). [fieldModifier] reaches the text field
 * itself, for a focus requester or a test tag; [modifier] takes the whole block. [isError] turns the line red. The caller owns the text.
 */
@Composable
public fun MintTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String = "",
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    fieldModifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    isError: Boolean = false,
) {
    val fonts = LocalMintFonts.current
    val accent = if (isError) MintColors.Error else LocalMintAccent.current
    val text = MintType.title(fonts).copy(fontWeight = FontWeight.Normal)
    var focused by remember { mutableStateOf(false) }
    val bar by animateFloatAsState(if (focused) 1f else 0f, tween(MintMotion.PRESS_MS, easing = MintMotion.Ease))
    Column(modifier.fillMaxWidth()) {
        if (label != null) MonoLabel(label, Modifier.padding(bottom = 2.dp))
        Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.weight(1f).onFocusChanged { focused = it.isFocused }.then(fieldModifier),
                singleLine = singleLine,
                textStyle = text,
                cursorBrush = SolidColor(accent),
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
                visualTransformation = visualTransformation,
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (value.isEmpty() && placeholder.isNotEmpty()) {
                            BasicText(placeholder, style = text.copy(color = MintColors.Dim), maxLines = 1)
                        }
                        inner()
                    }
                },
            )
            trailing?.invoke()
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(2.dp)
                .drawBehind {
                    val line =
                        1
                            .dp
                            .toPx()
                            .roundToInt()
                            .coerceAtLeast(1)
                            .toFloat()
                    drawRect(if (isError) MintColors.Error else MintColors.Line, Offset(0f, size.height - line), Size(size.width, line))
                    drawRect(accent, Offset.Zero, Size((size.width * bar).roundToInt().toFloat(), size.height))
                },
        )
    }
}
