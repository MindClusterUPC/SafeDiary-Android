package com.mindcluster.safediary.assistantai.presentation.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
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

/**
 * Message composer styled according to Figma specifications.
 * Bar: white with 1dp #E2E8F0 border, corner radius 28, height about 62, subtle shadow.
 * Placeholder: "Escribe cómo te sientes hoy…" in #94A3B8, Regular 15.
 * Send button: 44dp circle (Disabled #E0E7F5 / #94A3B8, Enabled #006B5F / White).
 */
@Composable
fun ChatInputBar(
    value: String,
    onValueChange: (String) -> Unit,
    onSend: () -> Unit,
    isTyping: Boolean,
    isEditing: Boolean = false,
    onCancelEdit: () -> Unit = {},
    onStartVoiceMode: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val showVoiceButton = value.isBlank() && !isEditing
    val canSend = value.isNotBlank() && !isTyping
    val canTriggerAction = if (showVoiceButton) !isTyping else canSend
    val buttonColor by animateColorAsState(
        targetValue = when {
            showVoiceButton && !isTyping -> PrimaryNavy
            canSend -> SecondaryTeal
            else -> SendButtonDisabledBg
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
        border = BorderStroke(1.dp, SlateBorder),
        shadowElevation = 2.dp
    ) {
        Column(
            modifier = Modifier.fillMaxWidth()
        ) {
            if (isEditing) {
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
                            if (showVoiceButton) onStartVoiceMode() else onSend()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedContent(
                        targetState = showVoiceButton,
                        transitionSpec = {
                            (fadeIn(tween(180)) + scaleIn(initialScale = 0.8f, animationSpec = tween(180)))
                                .togetherWith(fadeOut(tween(150)) + scaleOut(targetScale = 0.8f, animationSpec = tween(150)))
                        },
                        label = "chatInputActionIcon"
                    ) { isVoiceModeButton ->
                        Icon(
                            imageVector = if (isVoiceModeButton) Icons.Rounded.Mic else Icons.AutoMirrored.Filled.Send,
                            contentDescription = stringResource(
                                if (isVoiceModeButton) R.string.chat_cd_voice_mode else R.string.chat_cd_send
                            ),
                            tint = iconTint,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}
