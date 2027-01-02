package silverpoetry.rainium.design

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.InputField
import top.yukonga.miuix.kmp.basic.SearchClearButton
import top.yukonga.miuix.kmp.basic.TextField as MiuixTextField
import top.yukonga.miuix.kmp.basic.TextFieldDefaults as MiuixFields
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun ClearFieldButton(description: String, onClick: () -> Unit) {
    val hit = Modifier.size(48.dp).clip(CircleShape)
    if (LocalMiuix.current) {
        SearchClearButton(onClick, modifier = hit, contentDescription = description)
    } else {
        IconButton(onClick, modifier = hit) { Icon(Icons.Outlined.Close, description) }
    }
}

/** Filtering remains owned by the page. A focus change must not erase the query. */
@Composable
fun BrowserSearchField(
    query: String, onQuery: (String) -> Unit, label: String, modifier: Modifier = Modifier,
    enabled: Boolean = true, onSearch: (() -> Unit)? = null, onClose: (() -> Unit)? = null,
    requestEditing: Boolean = false, containerColor: Color? = null,
) {
    val focus = LocalFocusManager.current
    val colors = MaterialTheme.colorScheme
    val fill = containerColor ?: if (colors.surface.luminance() > .5f) {
        colors.surfaceContainerHighest
    } else {
        colors.surfaceContainer
    }
    val submit = onSearch ?: { focus.clearFocus() }
    val field = modifier.fillMaxWidth().semantics { contentDescription = label }
    val end: @Composable () -> Unit = {
        if (enabled && query.isNotEmpty()) ClearFieldButton("清除搜索") { onQuery("") }
        else if (enabled && onClose != null) ClearFieldButton("结束搜索", onClose)
        else Spacer(Modifier.size(14.dp, 44.dp))
    }
    if (LocalMiuix.current) {
        // Do not collapse a non-empty field. InputField would animate and clear its value.
        // Explicit search also enables focus on Android 8, where a collapsed field is disabled.
        var expanded by remember { mutableStateOf(false) }
        var focused by remember { mutableStateOf(false) }
        LaunchedEffect(focused, query.isEmpty()) {
            if (!focused && query.isEmpty()) expanded = false
        }
        InputField(query, onQuery, onSearch = { submit() }, expanded = requestEditing || expanded,
            onExpandedChange = { expanded = it }, modifier = field.onFocusChanged { focused = it.hasFocus },
            color = fill, label = label,
            enabled = enabled, trailingIcon = end,
            leadingIcon = {
                Icon(painterResource(R.drawable.ic_search), null, Modifier.padding(start = 16.dp, end = 10.dp)
                    .size(20.dp), tint = colors.onSurfaceVariant)
            })
    } else {
        TextField(query, onQuery, field, enabled = enabled, singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { submit() }),
            leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) }, trailingIcon = end,
            shape = CircleShape, placeholder = { Text(label) },
            colors = TextFieldDefaults.colors(focusedContainerColor = fill,
                unfocusedContainerColor = fill, focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent, disabledIndicatorColor = Color.Transparent))
    }
}

/** The editor owns limits, validation, IME actions and masking in either skin. */
@Composable
fun BrowserField(
    value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier,
    label: String, enabled: Boolean = true, singleLine: Boolean = false,
    minLines: Int = 1, maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    isError: Boolean = false, supportingText: (@Composable () -> Unit)? = null,
    placeholder: String? = null, prefix: (@Composable () -> Unit)? = null,
    shape: Shape = OutlinedTextFieldDefaults.shape,
) {
    if (!LocalMiuix.current) {
        OutlinedTextField(value, onValueChange, modifier, enabled = enabled,
            label = { Text(label) }, placeholder = placeholder?.let { { Text(it) } }, prefix = prefix,
            supportingText = supportingText, isError = isError, visualTransformation = visualTransformation,
            keyboardOptions = keyboardOptions, keyboardActions = keyboardActions, singleLine = singleLine,
            minLines = minLines, maxLines = maxLines, shape = shape)
        return
    }
    val colors = MaterialTheme.colorScheme
    Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        MiuixTextField(value, onValueChange, Modifier.fillMaxWidth().semantics {
            if (isError) error(label)
        }, label = label, enabled = enabled, leadingIcon = prefix,
            colors = MiuixFields.textFieldColors(
                borderColor = if (isError) colors.error else colors.primary,
                labelColor = if (isError) colors.error else colors.onSurfaceVariant),
            visualTransformation = visualTransformation, keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions, singleLine = singleLine, minLines = minLines, maxLines = maxLines)
        if (supportingText != null || (value.isEmpty() && placeholder != null)) {
            CompositionLocalProvider(LocalContentColor provides if (isError) colors.error else colors.onSurfaceVariant) {
                ProvideTextStyle(MiuixTheme.textStyles.body2) {
                    if (supportingText != null) supportingText() else Text(placeholder.orEmpty())
                }
            }
        }
    }
}

/** Keep selection and composition when opening an address preselected for replacement. */
@Composable
fun BrowserField(
    value: TextFieldValue, onValueChange: (TextFieldValue) -> Unit, modifier: Modifier = Modifier,
    label: String, keyboardOptions: KeyboardOptions, keyboardActions: KeyboardActions,
) {
    if (LocalMiuix.current) {
        MiuixTextField(value, onValueChange, modifier, label = label, useLabelAsPlaceholder = true,
            keyboardOptions = keyboardOptions, keyboardActions = keyboardActions, singleLine = true)
    } else {
        OutlinedTextField(value, onValueChange, modifier, placeholder = { Text(label) },
            keyboardOptions = keyboardOptions, keyboardActions = keyboardActions, singleLine = true)
    }
}
