package com.shelly.app.ui.design

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import com.shelly.app.ui.theme.*

@Composable
internal fun fieldFill() = if (LocalContentColor.current == ShellColors.TextHi) ShellColors.Raised else ShellColors.Surface

@Composable
private fun fieldColors(): TextFieldColors {
    val fill = fieldFill()
    return TextFieldDefaults.colors(
        focusedContainerColor = fill, unfocusedContainerColor = fill,
        errorContainerColor = ShellColors.Danger.copy(.09f),
        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
        errorIndicatorColor = Color.Transparent, disabledIndicatorColor = Color.Transparent,
        focusedLabelColor = ShellColors.Accent, focusedLeadingIconColor = ShellColors.Accent,
        unfocusedLabelColor = ShellColors.TextLo, cursorColor = ShellColors.Accent,
    )
}

@Composable
internal fun ShellyField(
    value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, textStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    label: (@Composable () -> Unit)? = null, placeholder: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null, trailingIcon: (@Composable () -> Unit)? = null,
    supportingText: (@Composable () -> Unit)? = null, isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default, keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false, maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1, shape: Shape = ControlShape, colors: TextFieldColors = fieldColors(),
) {
    TextField(value, onValueChange, modifier.fillMaxWidth(), enabled = enabled, textStyle = textStyle, label = label,
        placeholder = placeholder, leadingIcon = leadingIcon, trailingIcon = trailingIcon,
        supportingText = supportingText, isError = isError, visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions, keyboardActions = keyboardActions,
        singleLine = singleLine, maxLines = maxLines, minLines = minLines, shape = shape, colors = colors)
}

@Composable
internal fun ShellyField(
    value: TextFieldValue, onValueChange: (TextFieldValue) -> Unit, modifier: Modifier,
    textStyle: TextStyle, label: @Composable () -> Unit, supportingText: (@Composable () -> Unit)?,
    isError: Boolean, keyboardOptions: KeyboardOptions, singleLine: Boolean, shape: Shape,
) {
    TextField(value, onValueChange, modifier.fillMaxWidth(), textStyle = textStyle, label = label,
        supportingText = supportingText, isError = isError, keyboardOptions = keyboardOptions,
        singleLine = singleLine, shape = shape, colors = fieldColors())
}

/** The borderless field inside a type bar. The bar draws the surface around it. */
@Composable
internal fun ShellyDraftField(value: TextFieldValue, onValueChange: (TextFieldValue) -> Unit, placeholder: String,
    modifier: Modifier = Modifier, maxLines: Int = 6) {
    TextField(value, onValueChange, modifier, placeholder = { Text(placeholder, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
        maxLines = maxLines, textStyle = MaterialTheme.typography.bodyLarge,
        keyboardOptions = KeyboardOptions(capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Sentences),
        colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
            disabledContainerColor = Color.Transparent, focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent))
}
