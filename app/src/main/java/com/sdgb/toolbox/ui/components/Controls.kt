package com.sdgb.toolbox.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sdgb.toolbox.theme.AuroraBackground
import com.sdgb.toolbox.theme.GlassSurface
import com.sdgb.toolbox.theme.glassGradient
import kotlinx.coroutines.launch

/* ──────────────────────────── 交互反馈 ──────────────────────────── */

/** 点击时轻微缩放 + 涟漪，符合 M3 Expressive 的触感。 */
@Composable
fun Modifier.bouncyClickable(
    enabled: Boolean = true,
    onClick: () -> Unit
): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.965f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 900f),
        label = "pressScale"
    )
    return this
        .graphicsLayer(scaleX = scale, scaleY = scale)
        .clickable(
            interactionSource = interaction,
            indication = ripple(),
            enabled = enabled,
            onClick = onClick
        )
}

/* ──────────────────────────── 页面骨架 ──────────────────────────── */

@Composable
fun MaiScaffold(
    snack: MaiSnack? = null,
    bottomBar: (@Composable () -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    AuroraBackground {
        Box(Modifier.fillMaxSize()) {
            content()
            if (snack != null) {
                MaiSnackHost(
                    snack = snack,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 16.dp, vertical = 104.dp)
                )
            }
            if (bottomBar != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                ) { bottomBar() }
            }
        }
    }
}

/** 顶部返回栏：左侧圆形玻璃按钮，可选标题与右侧操作。 */
@Composable
fun MaiTopBar(
    onBack: (() -> Unit)? = null,
    title: String? = null,
    modifier: Modifier = Modifier,
    buttonStyle: MaiButtonStyle = MaiButtonStyle.Tonal,
    buttonSize: Dp = 56.dp,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            MaiIconButton(
                icon = Icons.Rounded.ArrowBack,
                contentDescription = "返回",
                onClick = onBack,
                size = buttonSize,
                style = buttonStyle
            )
        }
        if (title != null) {
            Spacer(Modifier.width(12.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
        }
        actions()
    }
}

/* ──────────────────────────── 按钮 ──────────────────────────── */

enum class MaiButtonStyle { Filled, Tonal, Outline, Glass }

@Composable
fun MaiButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    style: MaiButtonStyle = MaiButtonStyle.Filled,
    height: Dp = 56.dp,
    shape: Shape? = null,
    enabled: Boolean = true,
    textStyle: TextStyle? = null
) {
    val cs = MaterialTheme.colorScheme
    val sh = shape ?: RoundedCornerShape(height / 2)
    val fill: Brush
    val borderColor: Color
    val contentColor: Color
    when (style) {
        MaiButtonStyle.Filled -> {
            fill = Brush.verticalGradient(listOf(cs.primary, cs.primary.copy(alpha = 0.86f)))
            borderColor = Color.White.copy(alpha = 0.35f)
            contentColor = cs.onPrimary
        }
        MaiButtonStyle.Tonal -> {
            fill = Brush.verticalGradient(
                listOf(cs.secondaryContainer, cs.secondaryContainer.copy(alpha = 0.72f))
            )
            borderColor = Color.White.copy(alpha = 0.55f)
            contentColor = cs.onSecondaryContainer
        }
        MaiButtonStyle.Outline -> {
            fill = Brush.verticalGradient(
                listOf(Color.White.copy(alpha = 0.30f), Color.White.copy(alpha = 0.14f))
            )
            borderColor = cs.outline
            contentColor = cs.onSurface
        }
        MaiButtonStyle.Glass -> {
            fill = glassGradient(0.62f, 0.30f)
            borderColor = Color.White.copy(alpha = 0.85f)
            contentColor = cs.onSurface
        }
    }
    val iconTint = if (style == MaiButtonStyle.Filled) contentColor else cs.primary
    Row(
        modifier = modifier
            .height(height)
            .clip(sh)
            .background(fill)
            .bouncyClickable(enabled = enabled, onClick = onClick)
            .border(1.dp, borderColor, sh)
            .padding(horizontal = if (height >= 56.dp) 20.dp else 14.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint.copy(alpha = if (enabled) 1f else 0.5f),
                modifier = Modifier.size(if (height >= 56.dp) 22.dp else 18.dp)
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = textStyle ?: MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium,
            color = contentColor.copy(alpha = if (enabled) 1f else 0.5f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** 相连按钮组：横向排列，间隔 3dp，只把相邻内侧圆角缩到 8dp。 */
@Composable
fun ConnectedButtons(
    items: List<Pair<String, () -> Unit>>,
    modifier: Modifier = Modifier,
    height: Dp = 56.dp,
    style: MaiButtonStyle = MaiButtonStyle.Tonal
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items.forEachIndexed { index, pair ->
            val outer = height / 2
            val inner = 8.dp
            val shape = when {
                items.size == 1 -> RoundedCornerShape(outer)
                index == 0 -> RoundedCornerShape(outer, inner, inner, outer)
                index == items.lastIndex -> RoundedCornerShape(inner, outer, outer, inner)
                else -> RoundedCornerShape(inner)
            }
            MaiButton(
                text = pair.first,
                onClick = pair.second,
                style = style,
                height = height,
                shape = shape,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/** M3 尺寸档位：XS 32 / S 40 / M 56 / L 96 / XL 136。 */
@Composable
fun MaiIconButton(
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    size: Dp = 56.dp,
    style: MaiButtonStyle = MaiButtonStyle.Glass,
    active: Boolean = false,
    tint: Color? = null
) {
    val cs = MaterialTheme.colorScheme
    val effective = if (active) MaiButtonStyle.Filled else style
    val fill: Brush
    val contentColor: Color
    val borderColor: Color
    when (effective) {
        MaiButtonStyle.Filled -> {
            fill = Brush.verticalGradient(listOf(cs.primary, cs.primary.copy(alpha = 0.86f)))
            contentColor = cs.onPrimary
            borderColor = Color.White.copy(alpha = 0.32f)
        }
        MaiButtonStyle.Tonal -> {
            fill = Brush.verticalGradient(
                listOf(cs.secondaryContainer, cs.secondaryContainer.copy(alpha = 0.75f))
            )
            contentColor = cs.onSecondaryContainer
            borderColor = Color.White.copy(alpha = 0.55f)
        }
        MaiButtonStyle.Outline -> {
            fill = Brush.verticalGradient(
                listOf(Color.White.copy(alpha = 0.30f), Color.White.copy(alpha = 0.12f))
            )
            contentColor = tint ?: cs.onSurface
            borderColor = cs.outline
        }
        MaiButtonStyle.Glass -> {
            fill = glassGradient(0.62f, 0.28f)
            contentColor = tint ?: cs.onSurface
            borderColor = Color.White.copy(alpha = 0.85f)
        }
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(fill)
            .bouncyClickable(onClick = onClick)
            .border(1.dp, borderColor, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = contentColor,
            modifier = Modifier.size(size * 0.42f)
        )
    }
}

/* ──────────────────────────── 输入 ──────────────────────────── */

@Composable
fun maiFieldColors(): TextFieldColors {
    val cs = MaterialTheme.colorScheme
    return OutlinedTextFieldDefaults.colors(
        focusedTextColor = cs.onSurface,
        unfocusedTextColor = cs.onSurface,
        focusedContainerColor = Color.White.copy(alpha = 0.48f),
        unfocusedContainerColor = Color.White.copy(alpha = 0.38f),
        disabledContainerColor = Color.White.copy(alpha = 0.22f),
        cursorColor = cs.primary,
        focusedBorderColor = cs.primary,
        unfocusedBorderColor = cs.outline,
        focusedLabelColor = cs.primary,
        unfocusedLabelColor = cs.onSurfaceVariant,
        focusedLeadingIconColor = cs.primary,
        unfocusedLeadingIconColor = cs.onSurfaceVariant,
        focusedTrailingIconColor = cs.primary,
        unfocusedTrailingIconColor = cs.onSurfaceVariant,
        focusedPlaceholderColor = cs.onSurfaceVariant,
        unfocusedPlaceholderColor = cs.onSurfaceVariant
    )
}

@Composable
fun MaiTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    placeholder: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    singleLine: Boolean = true
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = placeholder?.let { text -> { Text(text) } },
        singleLine = singleLine,
        shape = RoundedCornerShape(16.dp),
        leadingIcon = leadingIcon?.let { icon ->
            {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp)
                )
            }
        },
        trailingIcon = trailingIcon,
        keyboardOptions = keyboardOptions,
        visualTransformation = visualTransformation,
        colors = maiFieldColors(),
        modifier = modifier.fillMaxWidth()
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MaiDropdown(
    label: String,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = modifier
    ) {
        OutlinedTextField(
            value = if (selectedIndex in options.indices) options[selectedIndex] else "",
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text(label) },
            placeholder = { Text("请选择") },
            trailingIcon = {
                Icon(
                    imageVector = Icons.Rounded.ArrowDropDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            shape = RoundedCornerShape(16.dp),
            colors = maiFieldColors(),
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor()
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainer)
        ) {
            options.forEachIndexed { index, option ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = option,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    },
                    onClick = {
                        expanded = false
                        onSelect(index)
                    },
                    contentPadding = PaddingValues(horizontal = 16.dp)
                )
            }
        }
    }
}

@Composable
fun MaiSearchBar(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "搜索",
    onMic: (() -> Unit)? = null
) {
    val cs = MaterialTheme.colorScheme
    GlassSurface(
        modifier = modifier.fillMaxWidth(),
        corner = 28.dp,
        fillAlpha = 0.55f,
        elevation = 6.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = cs.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(12.dp))
            Box(Modifier.weight(1f)) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyLarge,
                        color = cs.onSurfaceVariant
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = cs.onSurface),
                    cursorBrush = SolidColor(cs.primary),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (onMic != null) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .bouncyClickable(onClick = onMic),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Mic,
                        contentDescription = "语音输入",
                        tint = cs.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}

/* ──────────────────────────── 列表与占位 ──────────────────────────── */

@Composable
fun MaiListItem(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leadingIcon: ImageVector? = Icons.Rounded.Person,
    leadingBadge: Boolean = true,
    trailingIcon: ImageVector? = Icons.Rounded.ChevronRight,
    shape: Shape = RoundedCornerShape(20.dp),
    onClick: (() -> Unit)? = null
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .clip(shape)
            .background(Color.White.copy(alpha = 0.42f))
            .then(
                if (onClick != null) Modifier.bouncyClickable(onClick = onClick)
                else Modifier
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leadingIcon != null) {
            if (leadingBadge) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(cs.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = leadingIcon,
                        contentDescription = null,
                        tint = cs.onPrimaryContainer,
                        modifier = Modifier.size(22.dp)
                    )
                }
            } else {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = cs.onSurfaceVariant,
                    modifier = Modifier.size(24.dp)
                )
            }
            Spacer(Modifier.width(16.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = cs.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (trailingIcon != null) {
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = trailingIcon,
                contentDescription = null,
                tint = cs.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

/** 相邻列表项之间 3dp，外围 28dp、内侧 8dp 的 M3 Expressive 列表造型。 */
fun listShape(index: Int, total: Int): Shape {
    val outer = 28.dp
    val inner = 8.dp
    return when {
        total <= 1 -> RoundedCornerShape(outer)
        index == 0 -> RoundedCornerShape(outer, outer, inner, inner)
        index == total - 1 -> RoundedCornerShape(inner, inner, outer, outer)
        else -> RoundedCornerShape(inner)
    }
}

@Composable
fun PlaceholderImage(
    modifier: Modifier = Modifier,
    corner: Dp = 20.dp,
    icon: ImageVector = Icons.Rounded.Image,
    label: String? = null
) {
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(corner)
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(cs.surfaceContainerHigh, cs.surfaceContainerHighest)
                )
            )
            .border(1.dp, cs.outlineVariant.copy(alpha = 0.6f), shape),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = cs.onSurfaceVariant.copy(alpha = 0.65f),
                modifier = Modifier.size(36.dp)
            )
            if (label != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = cs.onSurfaceVariant.copy(alpha = 0.75f)
                )
            }
        }
    }
}

@Composable
fun EmptyHint(
    icon: ImageVector,
    title: String,
    body: String? = null,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null
) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(cs.primaryContainer.copy(alpha = 0.75f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = cs.onPrimaryContainer,
                modifier = Modifier.size(32.dp)
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = cs.onSurface,
            textAlign = TextAlign.Center
        )
        if (body != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
        if (action != null) {
            Spacer(Modifier.height(20.dp))
            action()
        }
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(start = 4.dp, bottom = 2.dp)
    )
}

/**
 * 编号徽章：点一下复制。曲目编号、收藏品编号、区域编号共用。
 */
@Composable
fun IdChip(
    label: String,
    value: String,
    snack: MaiSnack? = null,
    modifier: Modifier = Modifier
) {
    if (value.isBlank()) return
    val clip = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(cs.surfaceVariant.copy(alpha = 0.45f))
            .bouncyClickable {
                clip.setText(AnnotatedString(value))
                scope.launch { snack?.host?.showSnackbar("$label $value 已复制") }
            }
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "$label $value",
            style = MaterialTheme.typography.labelSmall,
            color = cs.onSurfaceVariant
        )
        Spacer(Modifier.width(4.dp))
        Icon(
            imageVector = Icons.Rounded.ContentCopy,
            contentDescription = "复制$label",
            tint = cs.onSurfaceVariant,
            modifier = Modifier.size(12.dp)
        )
    }
}

/* ──────────────────────────── Snackbar ──────────────────────────── */

class MaiSnack(val host: SnackbarHostState = SnackbarHostState())

@Composable
fun rememberMaiSnack(): MaiSnack = remember { MaiSnack() }

/**
 * 先弹提示，短暂停留后再执行跳转，避免“点了没反应”的错觉。
 * showSnackbar 自身会挂起到消失，所以分成两个协程。
 */
fun kotlinx.coroutines.CoroutineScope.showSnackThen(
    snack: MaiSnack,
    message: String,
    delayMs: Long = 650,
    then: () -> Unit
) {
    launch { snack.host.showSnackbar(message) }
    launch {
        kotlinx.coroutines.delay(delayMs)
        then()
    }
}

@Composable
fun MaiSnackHost(snack: MaiSnack, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    SnackbarHost(hostState = snack.host, modifier = modifier) { data ->
        Snackbar(
            shape = RoundedCornerShape(16.dp),
            containerColor = cs.inverseSurface,
            contentColor = cs.inverseOnSurface
        ) {
            Text(
                text = data.visuals.message,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

/* ──────────────────────────── 滚动联动 ──────────────────────────── */

/** 向下滚动隐藏底栏，任意向上滚动立即恢复。 */
@Composable
fun rememberBarVisibleFor(state: ScrollState): State<Boolean> {
    val visible = remember { mutableStateOf(true) }
    LaunchedEffect(state) {
        var prev = state.value
        snapshotFlow { state.value }.collect { value ->
            val delta = value - prev
            if (delta > 3 && value > 48) visible.value = false
            else if (delta < -3) visible.value = true
            prev = value
        }
    }
    return visible
}

@Composable
fun rememberBarVisibleFor(state: LazyListState): State<Boolean> {
    val visible = remember { mutableStateOf(true) }
    LaunchedEffect(state) {
        var prevIndex = state.firstVisibleItemIndex
        var prevOffset = state.firstVisibleItemScrollOffset
        snapshotFlow { state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset }
            .collect { pair ->
                val index = pair.first
                val offset = pair.second
                val delta = (index - prevIndex) * 1000 + (offset - prevOffset)
                if (delta > 3 && (index > 0 || offset > 48)) visible.value = false
                else if (delta < -3) visible.value = true
                prevIndex = index
                prevOffset = offset
            }
    }
    return visible
}

/** 底栏滑出/滑入，200ms 位移过渡。 */
@Composable
fun BarVisibility(visible: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(animationSpec = tween(200), initialOffsetY = { it }) +
            fadeIn(animationSpec = tween(200)),
        exit = slideOutVertically(animationSpec = tween(200), targetOffsetY = { it }) +
            fadeOut(animationSpec = tween(200))
    ) {
        content()
    }
}
