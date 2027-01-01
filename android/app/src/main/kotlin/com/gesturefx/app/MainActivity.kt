package com.gesturefx.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gesturefx.app.ui.CameraHudScreen
import com.gesturefx.app.ui.GestureFxViewModel
import com.gesturefx.app.ui.theme.GestureFxTheme

class MainActivity : ComponentActivity() {
    private val viewModel: GestureFxViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContent {
            GestureFxTheme {
                val state by viewModel.uiState.collectAsStateWithLifecycle()
                val handState by viewModel.handOverlayState.collectAsStateWithLifecycle()

                val permissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestMultiplePermissions()
                ) { results ->
                    val camOk = results[Manifest.permission.CAMERA] == true ||
                        hasPermission(Manifest.permission.CAMERA)
                    val audOk = results[Manifest.permission.RECORD_AUDIO] == true ||
                        hasPermission(Manifest.permission.RECORD_AUDIO)
                    viewModel.updatePermissions(camOk, audOk)
                }

                LaunchedEffect(Unit) {
                    val camOk = hasPermission(Manifest.permission.CAMERA)
                    val audOk = hasPermission(Manifest.permission.RECORD_AUDIO)
                    viewModel.bindCameraLifecycle(this@MainActivity)
                    viewModel.updatePermissions(camOk, audOk)
                    if (!camOk) {
                        permissionLauncher.launch(
                            arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
                        )
                    }
                }

                CameraHudScreen(
                    state = state,
                    handState = handState,
                    onRequestPermissions = {
                        permissionLauncher.launch(
                            arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
                        )
                    },
                    onSurfaceCreated = viewModel::onPreviewSurfaceCreated,
                    onSurfaceChanged = viewModel::onPreviewSurfaceChanged,
                    onSurfaceDestroyed = viewModel::onPreviewSurfaceDestroyed,
                    onSelectMode = viewModel::selectInteractionMode,
                    onSelectOuterEffect = viewModel::selectOuterEffect,
                    onSelectPortalEffect = viewModel::selectPortalEffect,
                    onTogglePortalEnabled = viewModel::togglePortalEnabled,
                    onTogglePortalShape = viewModel::togglePortalShape,
                    onToggleDemoPortal = viewModel::togglePreviewPortalFallback,
                    onFeatherChange = viewModel::setFreezeFeather,
                    onFreezeDragUpdate = viewModel::updateFreezeDrag,
                    onFreezeCommit = viewModel::commitFreezeRect,
                    onUndoFreeze = viewModel::undoFreezePatch,
                    onClearFreezes = viewModel::clearFreezePatches,
                    onSelectCloakMode = viewModel::selectCloakMode,
                    onCaptureCleanPlate = viewModel::captureCleanPlate,
                    onStampClone = viewModel::stampClone,
                    onToggleAutoClone = viewModel::toggleAutoCloneTrail,
                    onClearClones = viewModel::clearClones,
                    onSelectTimeWarpMode = viewModel::selectTimeWarpMode,
                    onRestartTimeWarp = viewModel::restartTimeWarp,
                    onToggleFluid = viewModel::toggleFluid,
                    onClearFluid = viewModel::clearFluid,
                    onToggleDatamosh = viewModel::toggleDatamosh,
                    onResetDatamosh = viewModel::resetDatamosh,
                    onSelectEnergyFx = viewModel::selectEnergyFx,
                    onToggleAudioReactive = viewModel::toggleAudioReactive,
                    onToggleAirDraw = viewModel::toggleAirDraw,
                    onClearAirDraw = viewModel::clearAirDraw,
                    onAirDrawTouchSegment = viewModel::pushAirDrawSegment,
                    onSelectHoloShape = viewModel::selectHoloShape,
                    onApplyPreset = viewModel::applyPreset,
                    onSharePreset = {
                        val json = viewModel.exportCurrentPresetJson()
                        val shareIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(android.content.Intent.EXTRA_SUBJECT, "GestureFX Preset Recipe")
                            putExtra(android.content.Intent.EXTRA_TEXT, json)
                        }
                        startActivity(android.content.Intent.createChooser(shareIntent, "Share GestureFX Preset"))
                    },
                    onImportPreset = {
                        val cm = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                        val text = cm?.primaryClip?.getItemAt(0)?.coerceToText(this@MainActivity)?.toString().orEmpty()
                        viewModel.importPresetJson(text)
                    },
                    onOpenGuide = viewModel::openGuide,
                    onDismissGuide = viewModel::dismissGuide,
                    onToggleHandOverlay = viewModel::toggleHandOverlay,
                    onToggleRemoteGestures = viewModel::toggleRemoteGestures,
                    onDismissInlineHint = viewModel::dismissInlineHint,
                    onDismissError = viewModel::dismissError,
                    onCopyDiagnostics = { report ->
                        val cm = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                        cm?.setPrimaryClip(android.content.ClipData.newPlainText("GestureFX Diagnostics", report))
                        viewModel.notifyDiagnosticsCopied()
                    },
                    onToggleRecord = viewModel::toggleRecording,
                    onSwitchCamera = viewModel::switchCamera
                )
            }
        }
    }

    private fun hasPermission(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
    }
}
