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
import androidx.compose.material.icons.rounded.GraphicEq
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
import com.mindcluster.safediary.shared.presentation.theme.SlateMenuIcon
import com.mindcluster.safediary.shared.presentation.theme.SlatePlaceholder

private enum class PrimaryComposerAction {
    LIVE_VOICE,
    SEND
}

/**
 * Dual-voice message composer:
 * - Dedicated Mic button next to the primary action toggles Voice-to-Text dictation into the input field.
 * - Primary circular button displays the Live Voice waveform when the input is empty (and not editing),
 *   and smoothly transitions to Send whenever text is present or editing a message.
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
    onStartLiveVoice: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val primaryAction = if (value.isBlank() && !isEditing) {
        PrimaryComposerAction.LIVE_VOICE
    } else {
        PrimaryComposerAction.SEND
    }
    val canSend = value.isNotBlank() && !isTyping
    val canTriggerPrimary = when (primaryAction) {
        PrimaryComposerAction.LIVE_VOICE -> !isTyping
        PrimaryComposerAction.SEND -> canSend
    }
    val primaryButtonColor by animateColorAsState(
        targetValue = when (primaryAction) {
            PrimaryComposerAction.LIVE_VOICE -> if (!isTyping) PrimaryNavy else SendButtonDisabledBg
            PrimaryComposerAction.SEND -> if (canSend) SecondaryTeal else SendButtonDisabledBg
        },
        animationSpec = tween(durationMillis = 180),
        label = "chatPrimaryButtonColor"
    )
    val primaryIconTint = if (canTriggerPrimary) Color.White else SlatePlaceholder

    val micButtonColor by animateColorAsState(
        targetValue = if (isDictating) Color(0xFFDC2626) else Color.Transparent,
        animationSpec = tween(durationMillis = 160),
        label = "chatDictationButtonColor"
    )
    val micIconTint = when {
        isDictating -> Color.White
        isTyping -> SlatePlaceholder
        else -> SlateMenuIcon
    }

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

                Spacer(modifier = Modifier.width(6.dp))

                // Voice-to-Text dictation button (Mic when idle, Stop when recording)
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(micButtonColor)
                        .clickable(enabled = !isTyping || isDictating) {
                            if (isDictating) onStopDictation() else onStartDictation()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isDictating) Icons.Rounded.Stop else Icons.Rounded.Mic,
                        contentDescription = stringResource(
                            if (isDictating) R.string.chat_cd_stop_dictation else R.string.chat_cd_voice_dictation
                        ),
                        tint = micIconTint,
                        modifier = Modifier.size(21.dp)
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                // Primary circular action button: Live Voice waveform when empty, Send when text exists
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(primaryButtonColor)
                        .clickable(enabled = canTriggerPrimary) {
                            when (primaryAction) {
                                PrimaryComposerAction.LIVE_VOICE -> onStartLiveVoice()
                                PrimaryComposerAction.SEND -> onSend()
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedContent(
                        targetState = primaryAction,
                        transitionSpec = {
                            (fadeIn(tween(180)) + scaleIn(initialScale = 0.8f, animationSpec = tween(180)))
                                .togetherWith(fadeOut(tween(150)) + scaleOut(targetScale = 0.8f, animationSpec = tween(150)))
                        },
                        label = "chatPrimaryActionIcon"
                    ) { action ->
                        val icon = when (action) {
                            PrimaryComposerAction.LIVE_VOICE -> Icons.Rounded.GraphicEq
                            PrimaryComposerAction.SEND -> Icons.AutoMirrored.Filled.Send
                        }
                        val cd = when (action) {
                            PrimaryComposerAction.LIVE_VOICE -> R.string.chat_cd_live_voice
                            PrimaryComposerAction.SEND -> R.string.chat_cd_send
                        }
                        Icon(
                            imageVector = icon,
                            contentDescription = stringResource(cd),
                            tint = primaryIconTint,
                            modifier = Modifier.size(21.dp)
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
