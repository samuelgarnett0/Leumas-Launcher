package com.leumas.launcher.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.leumas.launcher.ui.theme.Periwinkle

@Composable
fun GlassField(
    value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier, icon: ImageVector? = null,
    secret: Boolean = false, link: Boolean = false, action: ImeAction = ImeAction.Done, onDone: () -> Unit = {},
) {
    BasicTextField(
        value, onChange, modifier.fillMaxWidth().semantics { contentDescription = hint }, singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color.White), cursorBrush = SolidColor(Periwinkle),
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (secret) KeyboardType.Password else if (link) KeyboardType.Uri else KeyboardType.Text,
            autoCorrectEnabled = !(secret || link), imeAction = action,
        ),
        keyboardActions = KeyboardActions(onAny = { onDone() }),
        decorationBox = { inner ->
            Row(
                Modifier.glass(RoundedCornerShape(18.dp)).heightIn(min = 52.dp).padding(start = 16.dp, end = 4.dp),
                Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
            ) {
                if (icon != null) Icon(icon, null, Modifier.size(20.dp), tint = Color.White.copy(alpha = 0.7f))
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) Text(hint, style = MaterialTheme.typography.bodyLarge, color = Color.White.copy(alpha = 0.55f), maxLines = 1)
                    inner()
                }
                if (value.isNotEmpty()) GlassIconButton(Icons.Rounded.Close, "Clear", bare = true) { onChange("") }
            }
        },
    )
}

/** The bar at the top of every full-screen overlay. */
@Composable
fun OverlayBar(title: String, onClose: () -> Unit, modifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit = {}) {
    Row(modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineLarge, maxLines = 1)
        actions()
        GlassIconButton(Icons.Rounded.Close, "Close", onClick = onClose)
    }
}
