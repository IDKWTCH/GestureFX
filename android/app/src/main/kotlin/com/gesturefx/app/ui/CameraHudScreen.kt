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
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Camera
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Circle
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.gesturefx.app.R
import com.gesturefx.app.model.CloakMode
import com.gesturefx.app.model.EnergyFxMode
import com.gesturefx.app.model.FreezeRect
import com.gesturefx.app.model.HandTrackingState
import com.gesturefx.app.model.HoloShape
import com.gesturefx.app.model.InteractionMode
import com.gesturefx.app.model.PortalShape
import com.gesturefx.app.model.SegmenterStatus
import com.gesturefx.app.model.ShaderEffect
import com.gesturefx.app.model.StudioUiState
import com.gesturefx.app.model.TimeWarpMode
import com.gesturefx.app.model.TrackingStatus
import com.gesturefx.app.presets.PresetRecipe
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
    handState: HandTrackingState,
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
    onSelectCloakMode: (CloakMode) -> Unit,
    onCaptureCleanPlate: () -> Unit,
    onStampClone: () -> Unit,
    onToggleAutoClone: () -> Unit,
    onClearClones: () -> Unit,
    onSelectTimeWarpMode: (TimeWarpMode) -> Unit,
    onRestartTimeWarp: () -> Unit,
    onToggleFluid: () -> Unit,
    onClearFluid: () -> Unit,
    onToggleDatamosh: () -> Unit,
    onResetDatamosh: () -> Unit,
    onSelectEnergyFx: (EnergyFxMode) -> Unit,
    onToggleAudioReactive: () -> Unit,
    onToggleAirDraw: () -> Unit,
    onClearAirDraw: () -> Unit,
    onAirDrawTouchSegment: (Float, Float, Float, Float) -> Unit,
    onSelectHoloShape: (HoloShape) -> Unit,
    onApplyPreset: (PresetRecipe) -> Unit,
    onSharePreset: () -> Unit,
    onImportPreset: () -> Unit,
    onOpenGuide: () -> Unit,
    onDismissGuide: () -> Unit,
    onToggleHandOverlay: () -> Unit,
    onToggleRemoteGestures: () -> Unit,
    onDismissInlineHint: () -> Unit,
    onDismissError: () -> Unit,
    onCopyDiagnostics: (String) -> Unit,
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

        // Preview-only live hand skeleton + pinch feedback (never recorded into MP4 video).
        if (state.showHandOverlay) {
            HandSkeletonOverlay(
                handState = handState,
                analysisAspect = state.analysisAspect
            )
        }

        // Top subtle vignette for HUD legibility.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
                .background(Brush.verticalGradient(listOf(Color(0xAA000000), Color.Transparent)))
        )

        // Bottom subtle vignette for controls.
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(325.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xDC000000))))
        )

        // Freeze mode touch-drag overlay.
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

        // AirDraw touch drawing overlay when active in Lab mode.
        if (state.interactionMode == InteractionMode.LAB && state.airDrawEnabled) {
            var prevTouch by remember { mutableStateOf<Offset?>(null) }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(viewportSize) {
                        detectDragGestures(
                            onDragStart = { pos -> prevTouch = pos },
                            onDrag = { change, _ ->
                                val p = prevTouch
                                if (p != null && viewportSize.width > 0 && viewportSize.height > 0) {
                                    onAirDrawTouchSegment(
                                        (p.x / viewportSize.width).coerceIn(0f, 1f),
                                        (1f - p.y / viewportSize.height).coerceIn(0f, 1f),
                                        (change.position.x / viewportSize.width).coerceIn(0f, 1f),
                                        (1f - change.position.y / viewportSize.height).coerceIn(0f, 1f)
                                    )
                                }
                                prevTouch = change.position
                            },
                            onDragEnd = { prevTouch = null },
                            onDragCancel = { prevTouch = null }
                        )
                    }
            )
        }

        TopTelemetryBar(
            state = state,
            onOpenGuide = onOpenGuide,
            onToggleHandOverlay = onToggleHandOverlay,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        )

        // Short 1-line contextual Persian explanation for the currently selected tab.
        if (state.showInlineHint && !state.isRecording && !state.showGuideSheet && state.errorMessage == null) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Text(
                    text = GestureGuideTexts.modeHint(state.interactionMode),
                    color = Color.White.copy(alpha = 0.92f),
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = 54.dp, start = 14.dp, end = 14.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xA60E1420))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
                        .clickable { onDismissInlineHint() }
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                )
            }
        }

        // High-visibility dismissible error banner so camera/GL/ML/recorder issues are NEVER silent.
        state.errorMessage?.let { errMsg ->
            Text(
                text = "⚠ $errMsg  (tap to dismiss)",
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 54.dp, start = 12.dp, end = 12.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xE65C0B24))
                    .border(1.dp, NeonMagenta, RoundedCornerShape(12.dp))
                    .clickable { onDismissError() }
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            )
        }

        AnimatedVisibility(
            visible = state.gestureHintToast != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = if ((state.showInlineHint && !state.isRecording) || state.errorMessage != null) 104.dp else 62.dp)
        ) {
            state.gestureHintToast?.let { toast ->
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Text(
                        text = toast,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color(0xE6101622))
                            .border(1.dp, CyberCyan.copy(alpha = 0.72f), RoundedCornerShape(50))
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }
        }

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
            onSelectCloakMode = onSelectCloakMode,
            onCaptureCleanPlate = onCaptureCleanPlate,
            onStampClone = onStampClone,
            onToggleAutoClone = onToggleAutoClone,
            onClearClones = onClearClones,
            onSelectTimeWarpMode = onSelectTimeWarpMode,
            onRestartTimeWarp = onRestartTimeWarp,
            onToggleFluid = onToggleFluid,
            onClearFluid = onClearFluid,
            onToggleDatamosh = onToggleDatamosh,
            onResetDatamosh = onResetDatamosh,
            onSelectEnergyFx = onSelectEnergyFx,
            onToggleAudioReactive = onToggleAudioReactive,
            onToggleAirDraw = onToggleAirDraw,
            onClearAirDraw = onClearAirDraw,
            onSelectHoloShape = onSelectHoloShape,
            onApplyPreset = onApplyPreset,
            onSharePreset = onSharePreset,
            onImportPreset = onImportPreset,
            onToggleRecord = onToggleRecord,
            onSwitchCamera = onSwitchCamera,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 14.dp)
        )

        // Full Quick Guide sheet (auto-shown once on first launch or via '?' button).
        if (state.showGuideSheet) {
            QuickGuideOverlay(
                remoteGesturesEnabled = state.remoteGesturesEnabled,
                showHandOverlay = state.showHandOverlay,
                cameraDiagnostics = state.cameraDiagnostics,
                mlDiagnostics = state.mlDiagnostics,
                segmenterDiagnostics = state.segmenterDiagnostics,
                lastError = state.lastMlError ?: state.errorMessage,
                onCopyDiagnostics = onCopyDiagnostics,
                onToggleRemoteGestures = onToggleRemoteGestures,
                onToggleHandOverlay = onToggleHandOverlay,
                onDismiss = onDismissGuide
            )
        }
    }
}

@Composable
private fun TopTelemetryBar(
    state: StudioUiState,
    onOpenGuide: () -> Unit,
    onToggleHandOverlay: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(GlassSurface)
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(50))
                .padding(horizontal = 9.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (state.previewFps >= 45f) EmeraldLive else SignalGold)
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = "${state.previewFps.toInt()}fps · ML ${state.mlFps.toInt()}Hz",
                color = Color.White,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Medium
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (state.isRecording) {
                val mins = state.recordingElapsedSec / 60
                val secs = state.recordingElapsedSec % 60
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xCC3B0A1A))
                        .border(1.dp, NeonMagenta, RoundedCornerShape(50))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(NeonMagenta)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "REC %02d:%02d".format(mins, secs),
                        color = Color.White,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                }
            } else {
                val showSegStatus = state.interactionMode == InteractionMode.CLOAK
                val (label, statusColor) = if (showSegStatus) {
                    state.segmenterStatus.label to when (state.segmenterStatus) {
                        SegmenterStatus.ACTIVE -> EmeraldLive
                        SegmenterStatus.INITIALIZING -> SignalGold
                        SegmenterStatus.IDLE -> Color.White.copy(alpha = 0.78f)
                        SegmenterStatus.MODEL_MISSING, SegmenterStatus.ERROR -> NeonMagenta
                    }
                } else {
                    val hasMlErr = state.trackingStatus == TrackingStatus.ERROR ||
                        state.trackingStatus == TrackingStatus.MODEL_MISSING ||
                        (state.handsDetected == 0 && state.lastMlError != null && !state.lastMlError.startsWith("Seg"))
                    val color = when {
                        hasMlErr -> NeonMagenta
                        state.trackingStatus == TrackingStatus.ACTIVE -> if (state.handsDetected > 0) CyberCyan else Color.White.copy(alpha = 0.85f)
                        else -> SignalGold
                    }
                    val text = when {
                        state.trackingStatus == TrackingStatus.MODEL_MISSING -> state.trackingStatus.label
                        hasMlErr -> "ML ERR"
                        state.trackingStatus == TrackingStatus.ACTIVE && state.handsDetected > 0 -> {
                            val g = if (state.dominantGesture != "None") {
                                " · ${GestureGuideTexts.gestureLabelFa(state.dominantGesture)}"
                            } else ""
                            "✋${state.handsDetected}$g"
                        }
                        state.trackingStatus == TrackingStatus.ACTIVE -> "ML ${state.activeDelegate}"
                        else -> state.trackingStatus.label
                    }
                    text to color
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
                        .padding(horizontal = 9.dp, vertical = 6.dp)
                )
            }

            IconButton(
                onClick = onToggleHandOverlay,
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(if (state.showHandOverlay) CyberCyan.copy(alpha = 0.25f) else GlassSurface)
                    .border(
                        1.dp,
                        if (state.showHandOverlay) CyberCyan.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.16f),
                        CircleShape
                    )
            ) {
                Icon(
                    imageVector = Icons.Rounded.PanTool,
                    contentDescription = "Toggle hand skeleton overlay",
                    tint = if (state.showHandOverlay) CyberCyan else Color.White.copy(alpha = 0.75f),
                    modifier = Modifier.size(16.dp)
                )
            }

            IconButton(
                onClick = onOpenGuide,
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(GlassSurface)
                    .border(1.dp, SignalGold.copy(alpha = 0.55f), CircleShape)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                    contentDescription = "Open quick guide",
                    tint = SignalGold,
                    modifier = Modifier.size(18.dp)
                )
            }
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
    onSelectCloakMode: (CloakMode) -> Unit,
    onCaptureCleanPlate: () -> Unit,
    onStampClone: () -> Unit,
    onToggleAutoClone: () -> Unit,
    onClearClones: () -> Unit,
    onSelectTimeWarpMode: (TimeWarpMode) -> Unit,
    onRestartTimeWarp: () -> Unit,
    onToggleFluid: () -> Unit,
    onClearFluid: () -> Unit,
    onToggleDatamosh: () -> Unit,
    onResetDatamosh: () -> Unit,
    onSelectEnergyFx: (EnergyFxMode) -> Unit,
    onToggleAudioReactive: () -> Unit,
    onToggleAirDraw: () -> Unit,
    onClearAirDraw: () -> Unit,
    onSelectHoloShape: (HoloShape) -> Unit,
    onApplyPreset: (PresetRecipe) -> Unit,
    onSharePreset: () -> Unit,
    onImportPreset: () -> Unit,
    onToggleRecord: () -> Unit,
    onSwitchCamera: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        when (state.interactionMode) {
            InteractionMode.FREEZE -> {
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
            }

            InteractionMode.CLOAK -> {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CloakMode.entries.forEach { mode ->
                        ShaderChip(
                            label = mode.label,
                            selected = state.cloakMode == mode,
                            accent = when (mode) {
                                CloakMode.OFF -> Color.White
                                CloakMode.INVISIBLE -> CyberCyan
                                CloakMode.PREDATOR -> EmeraldLive
                            },
                            onClick = { onSelectCloakMode(mode) }
                        )
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MiniActionPill(
                        icon = Icons.Rounded.Camera,
                        label = if (state.hasCleanPlate) "Plate ✓" else "Capture Plate",
                        active = state.hasCleanPlate,
                        onClick = onCaptureCleanPlate
                    )
                    MiniActionPill(
                        icon = Icons.Rounded.GroupAdd,
                        label = "Clone (${state.cloneCount})",
                        active = state.cloneCount > 0,
                        onClick = onStampClone
                    )
                    MiniActionPill(
                        icon = Icons.Rounded.Repeat,
                        label = "Auto",
                        active = state.autoCloneTrail,
                        onClick = onToggleAutoClone
                    )
                    if (state.cloneCount > 0) {
                        MiniActionPill(
                            icon = Icons.Rounded.DeleteSweep,
                            label = "Clear",
                            active = false,
                            onClick = onClearClones
                        )
                    }
                }
            }

            InteractionMode.WARP -> {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TimeWarpMode.entries.forEach { mode ->
                        ShaderChip(
                            label = mode.label,
                            selected = state.timeWarpMode == mode,
                            accent = CyberCyan,
                            onClick = { onSelectTimeWarpMode(mode) }
                        )
                    }
                    if (state.timeWarpMode != TimeWarpMode.OFF) {
                        MiniActionPill(
                            icon = Icons.Rounded.Refresh,
                            label = "Restart",
                            active = true,
                            onClick = onRestartTimeWarp
                        )
                    }
                }
            }

            InteractionMode.FX -> {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    EnergyFxMode.entries.forEach { mode ->
                        ShaderChip(
                            label = mode.label,
                            selected = state.energyFxMode == mode,
                            accent = when (mode) {
                                EnergyFxMode.OFF -> Color.White
                                EnergyFxMode.LIGHTNING -> CyberCyan
                                EnergyFxMode.PLASMA_ORB -> NeonMagenta
                                EnergyFxMode.NEON_SCAN -> EmeraldLive
                            },
                            onClick = { onSelectEnergyFx(mode) }
                        )
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MiniActionPill(
                        icon = Icons.Rounded.WaterDrop,
                        label = "Fluids",
                        active = state.fluidEnabled,
                        onClick = onToggleFluid
                    )
                    if (state.fluidEnabled) {
                        MiniActionPill(
                            icon = Icons.Rounded.DeleteSweep,
                            label = "Clear",
                            active = false,
                            onClick = onClearFluid
                        )
                    }
                    MiniActionPill(
                        icon = Icons.Rounded.Waves,
                        label = "Datamosh",
                        active = state.datamoshEnabled,
                        onClick = onToggleDatamosh
                    )
                    if (state.datamoshEnabled) {
                        MiniActionPill(
                            icon = Icons.Rounded.Refresh,
                            label = "Reset",
                            active = false,
                            onClick = onResetDatamosh
                        )
                    }
                    MiniActionPill(
                        icon = if (state.audioReactiveEnabled) Icons.Rounded.GraphicEq else Icons.Rounded.Bolt,
                        label = "Mic FFT",
                        active = state.audioReactiveEnabled,
                        onClick = onToggleAudioReactive
                    )
                }
            }

            InteractionMode.LAB -> {
                // HoloGesture 3D & AirDraw row
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HoloShape.entries.forEach { shape ->
                        ShaderChip(
                            label = if (shape == HoloShape.OFF) "Holo Off" else shape.label,
                            selected = state.holoShape == shape,
                            accent = SignalGold,
                            onClick = { onSelectHoloShape(shape) }
                        )
                    }
                    MiniActionPill(
                        icon = Icons.Rounded.Brush,
                        label = "AirDraw",
                        active = state.airDrawEnabled,
                        onClick = onToggleAirDraw
                    )
                    if (state.airDrawEnabled) {
                        MiniActionPill(
                            icon = Icons.Rounded.DeleteSweep,
                            label = "Clear",
                            active = false,
                            onClick = onClearAirDraw
                        )
                    }
                }
                // Built-in & shareable JSON preset recipes
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items(PresetRecipe.BUILT_IN_PRESETS, key = { "preset_${it.name}" }) { recipe ->
                        MiniActionPill(
                            icon = Icons.Rounded.ViewInAr,
                            label = recipe.name,
                            active = false,
                            onClick = { onApplyPreset(recipe) }
                        )
                    }
                    item {
                        MiniActionPill(
                            icon = Icons.Rounded.Share,
                            label = "Share JSON",
                            active = true,
                            onClick = onSharePreset
                        )
                    }
                    item {
                        MiniActionPill(
                            icon = Icons.Rounded.Download,
                            label = "Paste JSON",
                            active = false,
                            onClick = onImportPreset
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.app_credit),
                    color = Color.White.copy(alpha = 0.58f),
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace
                )
            }

            InteractionMode.PORTAL -> {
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
        }

        // Full-frame background shader carousel.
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

        // Studio mode tabs (Portal | Freeze | Cloak | Warp | FX | Lab).
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(GlassSurface)
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(50))
                .padding(3.dp)
        ) {
            items(InteractionMode.entries, key = { it.name }) { mode ->
                val selected = state.interactionMode == mode
                Text(
                    text = mode.label,
                    color = if (selected) Color.Black else Color.White.copy(alpha = 0.82f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (selected) CyberCyan else Color.Transparent)
                        .clickable { onSelectMode(mode) }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        // Primary action row: Record Shutter | Flip Camera.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 36.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Spacer(Modifier.size(50.dp))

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
    icon: ImageVector,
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
            text = "100% offline GPU camera VFX studio.\nCamera & microphone permissions are needed to render live hand portals, invisibility cloaks, clone trails, AirDraw, holograms, and record MP4 clips with audio.",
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
        Spacer(Modifier.height(28.dp))
        Text(
            text = stringResource(R.string.app_credit),
            color = Color.White.copy(alpha = 0.50f),
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace
        )
    }
}
