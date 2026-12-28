package app.absentmotion.ui.editor.panels

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.absentmotion.editor.EditorState
import app.absentmotion.editor.ExpressionEngine
import app.absentmotion.model.ExpressionPresets
import app.absentmotion.model.Layer
import app.absentmotion.model.PropRef
import app.absentmotion.model.PropertyExpression
import app.absentmotion.model.expression
import app.absentmotion.model.shownName
import app.absentmotion.model.withExpression
import app.absentmotion.platform.sheetDialogProperties
import app.absentmotion.ui.adaptive.deskLayout
import app.absentmotion.ui.editor.Action
import app.absentmotion.ui.editor.PhoneScreen
import app.absentmotion.ui.editor.SheetShape
import app.absentmotion.ui.theme.Am
import app.absentmotion.ui.theme.rememberWindowFade
import app.absentmotion.ui.theme.scrimClose
import app.absentmotion.ui.theme.windowFade

private val QuickTokens = listOf(
    "time",
    "value",
    "duration",
    "index",
    "wiggle(",
    "loopOut(",
    "valueAtTime(",
    "clamp(",
    "lerp(",
    "sin(",
    "cos(",
)

private val EditorBoxShape = RoundedCornerShape(8.dp)
private val BadgeShape = RoundedCornerShape(6.dp)

@Composable
internal fun ExpressionSheet(
    state: EditorState,
    layer: Layer,
    ref: PropRef,
    propertyLabel: String,
    onClose: () -> Unit,
    onApply: ((PropertyExpression?) -> Unit)? = null,
) {
    val existing = remember(layer.id, ref) { layer.expression(ref) }
    var text by remember(layer.id, ref) { mutableStateOf(existing?.source.orEmpty()) }
    var enabled by remember(layer.id, ref) { mutableStateOf(existing?.enabled ?: true) }
    val trimmed = text.trim()
    val error = remember(trimmed) {
        if (trimmed.isEmpty()) null else ExpressionEngine.validate(trimmed)
    }
    val fade = rememberWindowFade(onClose)

    fun commit(next: PropertyExpression?) {
        if (onApply != null) {
            onApply(next)
        } else {
            state.edit { scene ->
                scene.update(layer.id) { current -> current.withExpression(ref, next) }
            }
        }
        onClose()
    }

    Dialog(fade::close, sheetDialogProperties()) {
        PhoneScreen(onDismiss = fade::close, sheet = true) {
            Box(
                Modifier.fillMaxSize().windowFade(fade).scrimClose(fade::close).systemBarsPadding(),
                if (deskLayout) Alignment.Center else Alignment.BottomCenter,
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(SheetShape)
                        .background(Am.Panel)
                        .clickable(interactionSource = null, indication = null) {}
                        .padding(16.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Expression",
                                color = Am.OnDark,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                            )
                            Text(
                                "${layer.shownName()} · $propertyLabel",
                                Modifier.padding(top = 2.dp),
                                color = Am.OnDarkDim,
                                fontSize = 13.sp,
                                maxLines = 1,
                            )
                        }
                        Box(
                            Modifier
                                .clip(BadgeShape)
                                .background(if (enabled) Am.Accent.copy(alpha = 0.2f) else Am.Field)
                                .clickable { enabled = !enabled }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Text(
                                if (enabled) "Enabled" else "Muted",
                                color = if (enabled) Am.Accent else Am.OnDarkDim,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                        }
                    }

                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp)
                            .heightIn(min = 92.dp, max = 160.dp)
                            .clip(EditorBoxShape)
                            .background(Am.Well)
                            .border(
                                width = 1.dp,
                                color = if (error != null) Am.Warning else Am.Line,
                                shape = EditorBoxShape,
                            )
                            .padding(12.dp),
                    ) {
                        if (text.isEmpty()) {
                            Text(
                                "e.g. wiggle(2, 20) or loopOut(\"pingpong\")",
                                color = Am.Faint,
                                fontSize = 13.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                        BasicTextField(
                            value = text,
                            onValueChange = { text = it },
                            modifier = Modifier.fillMaxWidth(),
                            textStyle = TextStyle(
                                color = Am.OnDark,
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                fontFamily = FontFamily.Monospace,
                            ),
                            cursorBrush = SolidColor(Am.Accent),
                        )
                    }

                    if (trimmed.isNotEmpty()) {
                        Box(
                            Modifier
                                .padding(top = 8.dp)
                                .clip(BadgeShape)
                                .background(
                                    if (error != null) Am.Warning.copy(alpha = 0.16f)
                                    else Am.Accent.copy(alpha = 0.14f),
                                )
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        ) {
                            val badgeText = if (error != null) {
                                val where = if (error.position >= 0) " (col ${error.position + 1})" else ""
                                "Syntax error$where: ${error.message}"
                            } else {
                                "Syntax OK"
                            }
                            Text(
                                badgeText,
                                color = if (error != null) Am.Warning else Am.Accent,
                                fontSize = 12.sp,
                                maxLines = 2,
                            )
                        }
                    }

                    Text(
                        "Presets",
                        Modifier.padding(top = 12.dp),
                        color = Am.OnDarkDim,
                        fontSize = 12.sp,
                        maxLines = 1,
                    )
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                            .height(34.dp)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        for (preset in ExpressionPresets.all) {
                            Box(
                                Modifier
                                    .height(32.dp)
                                    .clip(BadgeShape)
                                    .background(if (trimmed == preset.code) Am.Accent else Am.Field)
                                    .clickable { text = preset.code }
                                    .padding(horizontal = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    preset.title,
                                    color = if (trimmed == preset.code) Am.OnAccent else Am.OnDark,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                )
                            }
                        }
                    }

                    Text(
                        "Insert",
                        Modifier.padding(top = 10.dp),
                        color = Am.OnDarkDim,
                        fontSize = 12.sp,
                        maxLines = 1,
                    )
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                            .height(32.dp)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        for (token in QuickTokens) {
                            Box(
                                Modifier
                                    .height(30.dp)
                                    .clip(BadgeShape)
                                    .background(Am.FieldHi)
                                    .clickable {
                                        text = if (text.isEmpty() || text.endsWith(' ') || text.endsWith('(')) {
                                            text + token
                                        } else {
                                            "$text $token"
                                        }
                                    }
                                    .padding(horizontal = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    token,
                                    color = Am.OnDark,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 1,
                                )
                            }
                        }
                    }

                    Row(
                        Modifier.fillMaxWidth().padding(top = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Action(
                            "Clear",
                            Modifier.weight(1f),
                            enabled = existing != null || text.isNotEmpty(),
                        ) {
                            commit(null)
                        }
                        Action("Cancel", Modifier.weight(1f), onClick = onClose)
                        Action(
                            "Apply",
                            Modifier.weight(1f),
                            primary = true,
                            enabled = trimmed.isEmpty() || error == null,
                        ) {
                            commit(
                                if (trimmed.isEmpty()) null
                                else PropertyExpression(source = trimmed, enabled = enabled),
                            )
                        }
                    }
                }
            }
        }
    }
}
