package com.mindcluster.safediary.assistantai.presentation.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mindcluster.safediary.R
import com.mindcluster.safediary.shared.presentation.theme.DarkText
import com.mindcluster.safediary.shared.presentation.theme.PrimaryNavy
import com.mindcluster.safediary.shared.presentation.theme.SecondaryTeal
import com.mindcluster.safediary.shared.presentation.theme.SendButtonDisabledBg
import com.mindcluster.safediary.shared.presentation.theme.SlateBorder
import com.mindcluster.safediary.shared.presentation.theme.SlatePlaceholder

private enum class ComposerActionMode {
    DICTATING_STOP,
    VOICE_MIC,
    SEND
}

/**
 * Message composer styled according to Figma specifications.
 * When empty (and not editing), shows a Voice-to-Text microphone button;
 * while dictating, shows a live listening strip and Stop button;
 * when text is present, shows the Send button.
 */
@Composable
fun ChatInputBar(
    value: String,
    onValueChange: (String) -> Unit,
    onSend: () -> Unit,
    isTyping: Boolean,
    isEditing: Boolean = false,
    onCancelEdit: () -> Unit = {},
    isDictating: Boolean = false,
    dictationRms: Float = 0f,
    onStartDictation: () -> Unit = {},
    onStopDictation: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val actionMode = when {
        isDictating -> ComposerActionMode.DICTATING_STOP
        value.isBlank() && !isEditing -> ComposerActionMode.VOICE_MIC
        else -> ComposerActionMode.SEND
    }
    val canSend = value.isNotBlank() && !isTyping
    val canTriggerAction = when (actionMode) {
        ComposerActionMode.DICTATING_STOP -> true
        ComposerActionMode.VOICE_MIC -> !isTyping
        ComposerActionMode.SEND -> canSend
    }
    val buttonColor by animateColorAsState(
        targetValue = when (actionMode) {
            ComposerActionMode.DICTATING_STOP -> Color(0xFFDC2626)
            ComposerActionMode.VOICE_MIC -> if (!isTyping) PrimaryNavy else SendButtonDisabledBg
            ComposerActionMode.SEND -> if (canSend) SecondaryTeal else SendButtonDisabledBg
        },
        animationSpec = tween(durationMillis = 180),
        label = "chatActionButtonColor"
    )
    val iconTint = if (canTriggerAction) Color.White else SlatePlaceholder

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(28.dp),
        color = Color.White,
        border = BorderStroke(
            width = if (isDictating) 1.5.dp else 1.dp,
            color = if (isDictating) SecondaryTeal else SlateBorder
        ),
        shadowElevation = 2.dp
    ) {
        Column(
            modifier = Modifier.fillMaxWidth()
        ) {
            if (isDictating) {
                DictationListeningStrip(rmsLevel = dictationRms)
            } else if (isEditing) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(SecondaryTeal.copy(alpha = 0.08f))
                        .padding(horizontal = 18.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.chat_editing_label),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                        color = PrimaryNavy
                    )
                    Text(
                        text = " · ",
                        style = MaterialTheme.typography.labelSmall,
                        color = SlatePlaceholder
                    )
                    Text(
                        text = stringResource(R.string.chat_cancel_edit),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = SecondaryTeal,
                        modifier = Modifier.clickable { onCancelEdit() }
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 62.dp)
                    .padding(start = 18.dp, end = 9.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (value.isEmpty()) {
                        Text(
                            text = stringResource(R.string.chat_input_placeholder),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Normal,
                            color = SlatePlaceholder
                        )
                    }
                    BasicTextField(
                        value = value,
                        onValueChange = onValueChange,
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Normal,
                            color = DarkText
                        ),
                        cursorBrush = SolidColor(PrimaryNavy),
                        maxLines = 6,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(buttonColor)
                        .clickable(enabled = canTriggerAction) {
                            when (actionMode) {
                                ComposerActionMode.DICTATING_STOP -> onStopDictation()
                                ComposerActionMode.VOICE_MIC -> onStartDictation()
                                ComposerActionMode.SEND -> onSend()
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedContent(
                        targetState = actionMode,
                        transitionSpec = {
                            (fadeIn(tween(180)) + scaleIn(initialScale = 0.8f, animationSpec = tween(180)))
                                .togetherWith(fadeOut(tween(150)) + scaleOut(targetScale = 0.8f, animationSpec = tween(150)))
                        },
                        label = "chatInputActionIcon"
                    ) { mode ->
                        val icon = when (mode) {
                            ComposerActionMode.DICTATING_STOP -> Icons.Rounded.Stop
                            ComposerActionMode.VOICE_MIC -> Icons.Rounded.Mic
                            ComposerActionMode.SEND -> Icons.AutoMirrored.Filled.Send
                        }
                        val cd = when (mode) {
                            ComposerActionMode.DICTATING_STOP -> R.string.chat_cd_stop_dictation
                            ComposerActionMode.VOICE_MIC -> R.string.chat_cd_voice_dictation
                            ComposerActionMode.SEND -> R.string.chat_cd_send
                        }
                        Icon(
                            imageVector = icon,
                            contentDescription = stringResource(cd),
                            tint = iconTint,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DictationListeningStrip(rmsLevel: Float) {
    val infiniteTransition = rememberInfiniteTransition(label = "dictationPulse")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 650),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dictationDotAlpha"
    )
    val level = rmsLevel.coerceIn(0f, 1f)
    val multipliers = listOf(0.55f, 0.9f, 1.0f, 0.75f, 0.5f)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(SecondaryTeal.copy(alpha = 0.08f))
            .padding(horizontal = 18.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFDC2626).copy(alpha = pulse))
            )
            Text(
                text = stringResource(R.string.voice_dictation_listening),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                color = PrimaryNavy
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            multipliers.forEach { weight ->
                val barHeight = (5f + (12f * level * weight) + (3f * pulse * weight)).dp
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(barHeight)
                        .clip(RoundedCornerShape(2.dp))
                        .background(SecondaryTeal)
                )
            }
        }
    }
}
