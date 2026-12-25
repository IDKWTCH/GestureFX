package com.gesturefx.app.ui

import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Circle
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.gesturefx.app.model.FreezeRect
import com.gesturefx.app.model.InteractionMode
import com.gesturefx.app.model.PortalShape
import com.gesturefx.app.model.ShaderEffect
import com.gesturefx.app.model.StudioUiState
import com.gesturefx.app.model.TrackingStatus
import com.gesturefx.app.ui.theme.CyberCyan
import com.gesturefx.app.ui.theme.EmeraldLive
import com.gesturefx.app.ui.theme.GlassSurface
import com.gesturefx.app.ui.theme.NeonMagenta
import com.gesturefx.app.ui.theme.ObsidianBg
import com.gesturefx.app.ui.theme.SignalGold
import kotlin.math.abs

@Composable
fun CameraHudScreen(
    state: StudioUiState,
    onRequestPermissions: () -> Unit,
    onSurfaceCreated: (android.view.Surface, Int, Int) -> Unit,
    onSurfaceChanged: (Int, Int) -> Unit,
    onSurfaceDestroyed: () -> Unit,
    onSelectMode: (InteractionMode) -> Unit,
    onSelectOuterEffect: (ShaderEffect) -> Unit,
    onSelectPortalEffect: (ShaderEffect) -> Unit,
    onTogglePortalEnabled: () -> Unit,
    onTogglePortalShape: () -> Unit,
    onToggleDemoPortal: () -> Unit,
    onFeatherChange: (Float) -> Unit,
    onFreezeDragUpdate: (FreezeRect?) -> Unit,
    onFreezeCommit: (FreezeRect) -> Unit,
    onUndoFreeze: () -> Unit,
    onClearFreezes: () -> Unit,
    onToggleRecord: () -> Unit,
    onSwitchCamera: () -> Unit
) {
    if (!state.hasCameraPermission) {
        PermissionGateScreen(onRequestPermissions = onRequestPermissions)
        return
    }

    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var dragStart by remember { mutableStateOf<Offset?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .onSizeChanged { viewportSize = it }
    ) {
        // Full-bleed zero-copy GLES 3.0 viewfinder surface.
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                SurfaceView(ctx).apply {
                    holder.addCallback(object : SurfaceHolder.Callback {
                        override fun surfaceCreated(holder: SurfaceHolder) {
                            onSurfaceCreated(holder.surface, width.coerceAtLeast(1), height.coerceAtLeast(1))
                        }

                        override fun surfaceChanged(
                            holder: SurfaceHolder,
                            format: Int,
                            width: Int,
                            height: Int
                        ) {
                            onSurfaceChanged(width.coerceAtLeast(1), height.coerceAtLeast(1))
                        }

                        override fun surfaceDestroyed(holder: SurfaceHolder) {
                            onSurfaceDestroyed()
                        }
                    })
                }
            }
        )

        // Top subtle vignette for HUD legibility.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp)
                .background(
                    Brush.verticalGradient(listOf(Color(0x99000000), Color.Transparent))
                )
        )

        // Bottom subtle vignette for controls.
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(270.dp)
                .background(
                    Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000)))
                )
        )

        // Freeze mode robust drag tracker (commits final rect accurately on release).
        if (state.interactionMode == InteractionMode.FREEZE) {
            var currentRect by remember { mutableStateOf<FreezeRect?>(null) }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(viewportSize) {
                        detectDragGestures(
                            onDragStart = { start ->
                                dragStart = start
                                currentRect = null
                            },
                            onDrag = { change, _ ->
                                val s = dragStart ?: return@detectDragGestures
                                if (viewportSize.width <= 0 || viewportSize.height <= 0) return@detectDragGestures
                                val rect = FreezeRect.fromScreenCoords(
                                    x1 = s.x / viewportSize.width,
                                    y1 = s.y / viewportSize.height,
                                    x2 = change.position.x / viewportSize.width,
                                    y2 = change.position.y / viewportSize.height
                                )
                                currentRect = rect
                                onFreezeDragUpdate(rect)
                            },
                            onDragEnd = {
                                val r = currentRect
                                if (r != null && abs(r.width) > 0.03f && abs(r.height) > 0.03f) {
                                    onFreezeCommit(r)
                                } else {
                                    onFreezeDragUpdate(null)
                                }
                                dragStart = null
                                currentRect = null
                            },
                            onDragCancel = {
                                dragStart = null
                                currentRect = null
                                onFreezeDragUpdate(null)
                            }
                        )
                    }
            )
        }

        // Top telemetry & mode bar.
        TopTelemetryBar(
            state = state,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        )

        // Floating toast feedback for gestures / saved videos.
        AnimatedVisibility(
            visible = state.gestureHintToast != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 62.dp)
        ) {
            state.gestureHintToast?.let { toast ->
                Text(
                    text = toast,
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xD9101622))
                        .border(1.dp, CyberCyan.copy(alpha = 0.65f), RoundedCornerShape(50))
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }
        }

        // Bottom control deck.
        BottomStudioDeck(
            state = state,
            onSelectMode = onSelectMode,
            onSelectOuterEffect = onSelectOuterEffect,
            onSelectPortalEffect = onSelectPortalEffect,
            onTogglePortalEnabled = onTogglePortalEnabled,
            onTogglePortalShape = onTogglePortalShape,
            onToggleDemoPortal = onToggleDemoPortal,
            onFeatherChange = onFeatherChange,
            onUndoFreeze = onUndoFreeze,
            onClearFreezes = onClearFreezes,
            onToggleRecord = onToggleRecord,
            onSwitchCamera = onSwitchCamera,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 14.dp)
        )
    }
}

@Composable
private fun TopTelemetryBar(
    state: StudioUiState,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // FPS + ML cadence chip
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(GlassSurface)
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(50))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (state.previewFps >= 45f) EmeraldLive else SignalGold)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "${state.previewFps.toInt()} FPS · ML ${state.mlFps.toInt()}Hz",
                color = Color.White,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Medium
            )
        }

        // Recording timer pill or tracking status chip
        if (state.isRecording) {
            val mins = state.recordingElapsedSec / 60
            val secs = state.recordingElapsedSec % 60
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xCC3B0A1A))
                    .border(1.dp, NeonMagenta, RoundedCornerShape(50))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(NeonMagenta)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "REC %02d:%02d".format(mins, secs),
                    color = Color.White,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )
            }
        } else {
            val statusColor = when (state.trackingStatus) {
                TrackingStatus.ACTIVE -> if (state.handsDetected > 0) CyberCyan else Color.White.copy(alpha = 0.78f)
                TrackingStatus.INITIALIZING -> SignalGold
                TrackingStatus.MODEL_MISSING, TrackingStatus.ERROR -> NeonMagenta
            }
            val label = when {
                state.trackingStatus == TrackingStatus.ACTIVE && state.handsDetected > 0 ->
                    "Hands: ${state.handsDetected}" +
                        if (state.dominantGesture != "None") " · ${state.dominantGesture}" else ""
                else -> state.trackingStatus.label
            }
            Text(
                text = label,
                color = statusColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(GlassSurface)
                    .border(1.dp, statusColor.copy(alpha = 0.35f), RoundedCornerShape(50))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }
    }
}

@Composable
private fun BottomStudioDeck(
    state: StudioUiState,
    onSelectMode: (InteractionMode) -> Unit,
    onSelectOuterEffect: (ShaderEffect) -> Unit,
    onSelectPortalEffect: (ShaderEffect) -> Unit,
    onTogglePortalEnabled: () -> Unit,
    onTogglePortalShape: () -> Unit,
    onToggleDemoPortal: () -> Unit,
    onFeatherChange: (Float) -> Unit,
    onUndoFreeze: () -> Unit,
    onClearFreezes: () -> Unit,
    onToggleRecord: () -> Unit,
    onSwitchCamera: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Contextual controls for Freeze Patch OR Hand Portal.
        if (state.interactionMode == InteractionMode.FREEZE) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(GlassSurface)
                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Feather",
                    color = Color.White.copy(alpha = 0.8f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
                Slider(
                    value = state.freezeFeather,
                    onValueChange = onFeatherChange,
                    valueRange = 0.004f..0.10f,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp),
                    colors = SliderDefaults.colors(
                        thumbColor = CyberCyan,
                        activeTrackColor = CyberCyan
                    )
                )
                IconButton(
                    onClick = onUndoFreeze,
                    enabled = state.freezeCount > 0,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Undo,
                        contentDescription = "Undo freeze patch",
                        tint = if (state.freezeCount > 0) Color.White else Color.Gray
                    )
                }
                IconButton(
                    onClick = onClearFreezes,
                    enabled = state.freezeCount > 0,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteSweep,
                        contentDescription = "Clear freeze patches",
                        tint = if (state.freezeCount > 0) NeonMagenta else Color.Gray
                    )
                }
            }
            Text(
                text = "Drag anywhere on preview to freeze a region (${state.freezeCount}/6)",
                color = SignalGold.copy(alpha = 0.9f),
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            )
        } else {
            // Portal quick toggles row
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MiniActionPill(
                    icon = Icons.Rounded.Layers,
                    label = if (state.portalEnabled) "Portal ON" else "Portal OFF",
                    active = state.portalEnabled,
                    onClick = onTogglePortalEnabled
                )
                MiniActionPill(
                    icon = if (state.portalShape == PortalShape.CIRCLE) Icons.Rounded.Circle else Icons.Rounded.CropFree,
                    label = state.portalShape.label,
                    active = true,
                    onClick = onTogglePortalShape
                )
                MiniActionPill(
                    icon = Icons.Rounded.Visibility,
                    label = "Demo Frame",
                    active = state.previewPortalFallback,
                    onClick = onToggleDemoPortal
                )
            }

            // Inner portal shader selector carousel (includes Past-Time ring buffer!)
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(ShaderEffect.portalEffects, key = { "portal_${it.id}" }) { effect ->
                    ShaderChip(
                        label = effect.label,
                        selected = state.portalEffect == effect,
                        accent = Color(
                            red = effect.rimColorRgb.first,
                            green = effect.rimColorRgb.second,
                            blue = effect.rimColorRgb.third
                        ),
                        onClick = { onSelectPortalEffect(effect) }
                    )
                }
            }
        }

        // Full-frame background shader carousel
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(ShaderEffect.fullFrameEffects, key = { "outer_${it.id}" }) { effect ->
                ShaderChip(
                    label = "BG: ${effect.label}",
                    selected = state.activeEffect == effect,
                    accent = Color.White,
                    onClick = { onSelectOuterEffect(effect) }
                )
            }
        }

        // Bottom primary action row: Mode switch | Record Shutter | Flip camera
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Interaction Mode switcher (Portal <-> Freeze)
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(GlassSurface)
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(50))
                    .padding(3.dp)
            ) {
                InteractionMode.entries.forEach { mode ->
                    val selected = state.interactionMode == mode
                    Text(
                        text = mode.label,
                        color = if (selected) Color.Black else Color.White.copy(alpha = 0.8f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (selected) CyberCyan else Color.Transparent)
                            .clickable { onSelectMode(mode) }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            // Record shutter button
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .border(3.dp, Color.White, CircleShape)
                    .clickable(onClick = onToggleRecord),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(if (state.isRecording) 30.dp else 56.dp)
                        .clip(RoundedCornerShape(if (state.isRecording) 8.dp else 50.dp))
                        .background(if (state.isRecording) NeonMagenta else Color(0xFFFF3355))
                )
            }

            // Flip camera button
            IconButton(
                onClick = onSwitchCamera,
                modifier = Modifier
                    .size(50.dp)
                    .clip(CircleShape)
                    .background(GlassSurface)
                    .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Cameraswitch,
                    contentDescription = "Switch camera",
                    tint = Color.White
                )
            }
        }
    }
}

@Composable
private fun ShaderChip(
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Text(
        text = label,
        color = if (selected) Color.Black else Color.White.copy(alpha = 0.9f),
        fontSize = 12.sp,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) accent else GlassSurface)
            .border(
                width = 1.dp,
                color = if (selected) accent else Color.White.copy(alpha = 0.16f),
                shape = RoundedCornerShape(50)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 7.dp)
    )
}

@Composable
private fun MiniActionPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (active) CyberCyan.copy(alpha = 0.22f) else GlassSurface)
            .border(
                1.dp,
                if (active) CyberCyan.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.16f),
                RoundedCornerShape(50)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) CyberCyan else Color.White.copy(alpha = 0.75f),
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = label,
            color = if (active) Color.White else Color.White.copy(alpha = 0.75f),
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun PermissionGateScreen(onRequestPermissions: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Rounded.AutoFixHigh,
            contentDescription = null,
            tint = CyberCyan,
            modifier = Modifier.size(56.dp)
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = "GestureFX",
            color = Color.White,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "100% offline GPU camera VFX studio.\nCamera & microphone permissions are needed to render live hand portals, freeze patches, and record MP4 clips with audio.",
            color = Color.White.copy(alpha = 0.75f),
            fontSize = 14.sp,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = onRequestPermissions,
            colors = ButtonDefaults.buttonColors(containerColor = CyberCyan, contentColor = Color.Black)
        ) {
            Text("Enable Camera & Mic", fontWeight = FontWeight.Bold)
        }
    }
}
