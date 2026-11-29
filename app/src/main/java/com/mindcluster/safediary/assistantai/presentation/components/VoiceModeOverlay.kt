package com.mindcluster.safediary.assistantai.presentation.components

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.ClosedCaptionDisabled
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.mindcluster.safediary.R
import com.mindcluster.safediary.assistantai.domain.model.DiaritoPersonality
import com.mindcluster.safediary.assistantai.domain.model.VoiceErrorReason
import com.mindcluster.safediary.assistantai.domain.model.VoicePhase
import com.mindcluster.safediary.assistantai.domain.model.VoiceUiState
import com.mindcluster.safediary.shared.presentation.theme.DeleteActionRed
import com.mindcluster.safediary.shared.presentation.theme.DrawerBackground
import com.mindcluster.safediary.shared.presentation.theme.DrawerBorder
import com.mindcluster.safediary.shared.presentation.theme.DrawerSurface
import com.mindcluster.safediary.shared.presentation.theme.DrawerTealAccent
import com.mindcluster.safediary.shared.presentation.theme.DrawerTitleLight
import com.mindcluster.safediary.shared.presentation.theme.MicGradientEnd
import com.mindcluster.safediary.shared.presentation.theme.MicGradientStart
import com.mindcluster.safediary.shared.presentation.theme.SecondaryTeal
import com.mindcluster.safediary.shared.presentation.theme.SlatePlaceholder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Full-screen immersive ChatGPT-style live voice overlay with organic morphing orb,
 * live captions, instant barge-in interruption, mute, and recoverable error actions.
 */
@Composable
fun VoiceModeOverlay(
    state: VoiceUiState,
    personality: DiaritoPersonality,
    onToggleMute: () -> Unit,
    onInterrupt: () -> Unit,
    onToggleCaptions: () -> Unit,
    onRetry: () -> Unit,
    onEditInChat: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(enabled = state.isActive) {
        onClose()
    }

    val view = LocalView.current
    DisposableEffect(Unit) {
        val window = (view.context as? Activity)?.window
        window?.let {
            val controller = WindowCompat.getInsetsController(it, view)
            controller.isAppearanceLightStatusBars = false
            controller.isAppearanceLightNavigationBars = false
        }
        onDispose {
            val w = (view.context as? Activity)?.window
            w?.let {
                val controller = WindowCompat.getInsetsController(it, view)
                controller.isAppearanceLightStatusBars = true
                controller.isAppearanceLightNavigationBars = true
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        DrawerBackground,
                        Color(0xFF071A2E),
                        DrawerBackground
                    )
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .displayCutoutPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar: Title + personality pill + captions toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.chat_header_diarito),
                        color = DrawerTitleLight,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = stringResource(R.string.voice_header_subtitle, personality.apiName),
                        color = DrawerTealAccent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = DrawerSurface,
                    border = BorderStroke(1.dp, DrawerBorder)
                ) {
                    IconButton(
                        onClick = onToggleCaptions,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            imageVector = if (state.showCaptions) {
                                Icons.Rounded.ClosedCaption
                            } else {
                                Icons.Rounded.ClosedCaptionDisabled
                            },
                            contentDescription = stringResource(R.string.voice_cd_toggle_captions),
                            tint = if (state.showCaptions) DrawerTealAccent else SlatePlaceholder
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.weight(0.6f))

            // Centerpiece morphing orb
            VoiceOrb(
                phase = state.phase,
                rmsLevel = state.rmsLevel,
                onClick = {
                    when (state.phase) {
                        VoicePhase.SPEAKING -> onInterrupt()
                        VoicePhase.MUTED -> onToggleMute()
                        VoicePhase.ERROR -> onRetry()
                        else -> Unit
                    }
                }
            )

            Spacer(modifier = Modifier.height(24.dp))

            // Status label
            AnimatedContent(
                targetState = state.phase,
                transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(150)) },
                label = "voicePhaseLabel"
            ) { phase ->
                val statusText = when (phase) {
                    VoicePhase.IDLE,
                    VoicePhase.INITIALIZING -> stringResource(R.string.voice_status_initializing)
                    VoicePhase.LISTENING -> stringResource(R.string.voice_status_listening)
                    VoicePhase.THINKING -> stringResource(R.string.voice_status_thinking)
                    VoicePhase.SPEAKING -> stringResource(R.string.voice_status_speaking)
                    VoicePhase.MUTED -> stringResource(R.string.voice_status_muted)
                    VoicePhase.ERROR -> errorTextFor(state.errorReason)
                }
                Text(
                    text = statusText,
                    color = if (phase == VoicePhase.ERROR) Color(0xFFFCA5A5) else DrawerTitleLight,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Subtle contextual hint
            val hintText = when (state.phase) {
                VoicePhase.SPEAKING -> stringResource(R.string.voice_hint_tap_to_interrupt)
                VoicePhase.LISTENING -> stringResource(R.string.voice_hint_speak_naturally)
                else -> ""
            }
            AnimatedVisibility(visible = hintText.isNotEmpty()) {
                Text(
                    text = hintText,
                    color = SlatePlaceholder,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Live captions / transcripts or Error recovery card
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.TopCenter
            ) {
                if (state.phase == VoicePhase.ERROR) {
                    VoiceErrorRecoveryCard(
                        transcript = state.lastSentTranscript,
                        onRetry = onRetry,
                        onEditInChat = { onEditInChat(state.lastSentTranscript) }
                    )
                } else if (state.showCaptions) {
                    val captionText = when (state.phase) {
                        VoicePhase.LISTENING,
                        VoicePhase.THINKING -> state.liveUserTranscript
                        VoicePhase.SPEAKING -> state.assistantCaption
                        else -> state.assistantCaption.ifBlank { state.liveUserTranscript }
                    }
                    if (captionText.isNotBlank()) {
                        val scrollState = rememberScrollState()
                        LaunchedEffect(captionText) {
                            scrollState.animateScrollTo(scrollState.maxValue)
                        }
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = DrawerSurface.copy(alpha = 0.72f),
                            border = BorderStroke(1.dp, DrawerBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 180.dp)
                        ) {
                            Text(
                                text = captionText,
                                color = if (state.phase == VoicePhase.SPEAKING) {
                                    DrawerTitleLight
                                } else {
                                    DrawerTealAccent.copy(alpha = 0.95f)
                                },
                                fontSize = 15.sp,
                                lineHeight = 22.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .verticalScroll(scrollState)
                                    .padding(horizontal = 18.dp, vertical = 14.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Bottom control bar: Mute/Unmute | Contextual Interrupt Pill | Close
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Mute / Unmute button
                Surface(
                    shape = CircleShape,
                    color = if (state.isMuted) Color(0xFF334155) else DrawerSurface,
                    border = BorderStroke(
                        1.dp,
                        if (state.isMuted) SlatePlaceholder.copy(alpha = 0.6f) else DrawerBorder
                    ),
                    modifier = Modifier
                        .size(62.dp)
                        .clip(CircleShape)
                        .clickable { onToggleMute() }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (state.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                            contentDescription = stringResource(
                                if (state.isMuted) R.string.voice_cd_unmute else R.string.voice_cd_mute
                            ),
                            tint = if (state.isMuted) Color(0xFFFCA5A5) else DrawerTitleLight,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }

                // Center Interrupt pill when AI is speaking
                Box(
                    modifier = Modifier.width(128.dp),
                    contentAlignment = Alignment.Center
                ) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = state.phase == VoicePhase.SPEAKING,
                        enter = fadeIn(tween(150)),
                        exit = fadeOut(tween(150))
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = DrawerSurface,
                            border = BorderStroke(1.dp, DrawerTealAccent.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable { onInterrupt() }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.GraphicEq,
                                    contentDescription = null,
                                    tint = DrawerTealAccent,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = stringResource(R.string.voice_action_interrupt),
                                    color = DrawerTitleLight,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }

                // Close Voice Mode button
                Surface(
                    shape = CircleShape,
                    color = DeleteActionRed.copy(alpha = 0.18f),
                    border = BorderStroke(1.dp, DeleteActionRed.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .size(62.dp)
                        .clip(CircleShape)
                        .clickable { onClose() }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.voice_cd_close),
                            tint = Color(0xFFFCA5A5),
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VoiceOrb(
    phase: VoicePhase,
    rmsLevel: Float,
    onClick: () -> Unit
) {
    val smoothedRms by animateFloatAsState(
        targetValue = rmsLevel.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 90),
        label = "voiceRmsSmooth"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "voiceOrbLoop")
    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orbWavePhase"
    )
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orbPulse"
    )

    val (coreColor, outerColor) = when (phase) {
        VoicePhase.LISTENING,
        VoicePhase.INITIALIZING,
        VoicePhase.IDLE -> MicGradientEnd to MicGradientStart
        VoicePhase.THINKING -> Color(0xFF7DD3FC) to Color(0xFF14B8A6)
        VoicePhase.SPEAKING -> Color(0xFFA7F3D0) to SecondaryTeal
        VoicePhase.MUTED -> Color(0xFF475569) to Color(0xFF334155)
        VoicePhase.ERROR -> Color(0xFFFCA5A5) to DeleteActionRed
    }

    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = Modifier
            .size(230.dp)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val baseRadius = size.minDimension * 0.28f

            val dynamicBoost = when (phase) {
                VoicePhase.LISTENING -> smoothedRms * baseRadius * 0.42f
                VoicePhase.SPEAKING -> ((sin(wavePhase * 2f) * 0.5f + 0.5f) * baseRadius * 0.30f)
                VoicePhase.THINKING -> (pulse - 1f) * baseRadius * 1.4f
                else -> 0f
            }

            // Outer ambient halo
            val haloRadius = (baseRadius * 1.55f) + dynamicBoost * 1.3f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        outerColor.copy(alpha = if (phase == VoicePhase.MUTED) 0.14f else 0.34f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = haloRadius
                ),
                radius = haloRadius,
                center = center
            )

            // Secondary acoustic ripple ring for listening/speaking
            if (phase == VoicePhase.LISTENING || phase == VoicePhase.SPEAKING) {
                val ringRadius = baseRadius * 1.25f + dynamicBoost
                drawCircle(
                    color = coreColor.copy(alpha = 0.26f),
                    radius = ringRadius,
                    center = center,
                    style = Stroke(width = 2.dp.toPx())
                )
            }

            // Spinning orbital arc while thinking
            if (phase == VoicePhase.THINKING) {
                val orbitRadius = baseRadius * 1.26f
                drawCircle(
                    color = coreColor.copy(alpha = 0.22f),
                    radius = orbitRadius,
                    center = center,
                    style = Stroke(width = 2.dp.toPx())
                )
                val dotAngle = wavePhase * 1.5f
                val dotCenter = Offset(
                    x = center.x + cos(dotAngle) * orbitRadius,
                    y = center.y + sin(dotAngle) * orbitRadius
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.9f),
                    radius = 5.dp.toPx(),
                    center = dotCenter
                )
            }

            // Organic fluid blob core
            val blobRadius = baseRadius * (if (phase == VoicePhase.MUTED) 0.9f else pulse) + dynamicBoost * 0.55f
            val lobeAmplitude = when (phase) {
                VoicePhase.LISTENING -> blobRadius * (0.04f + smoothedRms * 0.10f)
                VoicePhase.SPEAKING -> blobRadius * 0.09f
                VoicePhase.THINKING -> blobRadius * 0.06f
                else -> blobRadius * 0.02f
            }

            val path = buildOrganicBlobPath(
                center = center,
                baseRadius = blobRadius,
                lobeAmplitude = lobeAmplitude,
                phase = wavePhase
            )
            drawPath(
                path = path,
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = if (phase == VoicePhase.MUTED) 0.25f else 0.85f),
                        coreColor,
                        outerColor
                    ),
                    center = Offset(center.x - blobRadius * 0.2f, center.y - blobRadius * 0.2f),
                    radius = blobRadius * 1.35f
                )
            )
        }
    }
}

private fun buildOrganicBlobPath(
    center: Offset,
    baseRadius: Float,
    lobeAmplitude: Float,
    phase: Float
): Path {
    val steps = 64
    val path = Path()
    for (i in 0..steps) {
        val theta = (i.toFloat() / steps) * (2f * PI.toFloat())
        val offset =
            sin(theta * 3f + phase) * lobeAmplitude +
                cos(theta * 5f - phase * 1.4f) * (lobeAmplitude * 0.5f)
        val r = baseRadius + offset
        val x = center.x + cos(theta) * r
        val y = center.y + sin(theta) * r
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    return path
}

@Composable
private fun VoiceErrorRecoveryCard(
    transcript: String,
    onRetry: () -> Unit,
    onEditInChat: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = DrawerSurface,
        border = BorderStroke(1.dp, DrawerBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (transcript.isNotBlank()) {
                Text(
                    text = "“$transcript”",
                    color = DrawerTitleLight.copy(alpha = 0.88f),
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onRetry,
                    colors = ButtonDefaults.buttonColors(containerColor = SecondaryTeal),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(R.string.voice_action_retry))
                }

                OutlinedButton(
                    onClick = onEditInChat,
                    border = BorderStroke(1.dp, DrawerBorder),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = null,
                        tint = DrawerTitleLight,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (transcript.isNotBlank()) {
                            stringResource(R.string.voice_action_edit_in_chat)
                        } else {
                            stringResource(R.string.voice_action_type_instead)
                        },
                        color = DrawerTitleLight
                    )
                }
            }
        }
    }
}

@Composable
private fun errorTextFor(reason: VoiceErrorReason?): String = when (reason) {
    VoiceErrorReason.PERMISSION_DENIED -> stringResource(R.string.voice_error_permission_denied)
    VoiceErrorReason.RECOGNIZER_UNAVAILABLE -> stringResource(R.string.voice_error_recognizer_unavailable)
    VoiceErrorReason.AUDIO_ERROR -> stringResource(R.string.voice_error_audio)
    VoiceErrorReason.OFFLINE -> stringResource(R.string.voice_error_offline)
    VoiceErrorReason.NETWORK_OR_AI_ERROR, null -> stringResource(R.string.voice_error_network)
}
