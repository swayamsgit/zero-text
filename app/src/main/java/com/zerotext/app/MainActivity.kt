package com.zerotext.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.zerotext.app.camera.CameraSession
import com.zerotext.app.session.CoachEngine
import com.zerotext.app.ui.LiveScreen

/**
 * One activity, one screen, no text.
 *
 * It owns the camera session and the coach engine for the lifetime of the activity and
 * hands the preview to Compose so the diagram overlay can sit on top of it.
 */
class MainActivity : ComponentActivity() {

    private var engine: CoachEngine? = null
    private var camera: CameraSession? = null
    private var previewView: PreviewView? = null
    private val permissionsGranted = mutableStateOf(false)

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        permissionsGranted.value = grants.values.all { it }
        if (permissionsGranted.value) maybeStartCamera()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        val coach = CoachEngine(this, lifecycleScope)
        engine = coach
        EngineLocator.engine = coach
        permissionsGranted.value = hasPermissions()

        setContent {
            LiveScreen(
                engine = coach,
                permissionsGranted = permissionsGranted.value,
                onPreviewCreated = { view ->
                    previewView = view
                    maybeStartCamera()
                }
            )
        }

        if (!permissionsGranted.value) {
            permissionLauncher.launch(REQUIRED_PERMISSIONS)
        }
    }

    override fun onResume() {
        super.onResume()
        engine?.start()
        maybeStartCamera()
    }

    override fun onPause() {
        super.onPause()
        camera?.stop()
        camera = null
        engine?.stop()
    }

    override fun onDestroy() {
        super.onDestroy()
        engine?.release()
        if (EngineLocator.engine === engine) EngineLocator.engine = null
        engine = null
    }

    private fun hasPermissions(): Boolean = REQUIRED_PERMISSIONS.all { permission ->
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
    }

    private fun maybeStartCamera() {
        val view = previewView ?: return
        if (!hasPermissions() || camera != null) return
        val coach = engine ?: return
        val session = CameraSession(this, this, view) { bitmap, _rotation, timestamp ->
            coach.onFrame(bitmap, timestamp)
        }
        session.start(useFrontCamera = false)
        camera = session
    }

    companion object {
        private val REQUIRED_PERMISSIONS = arrayOf(
            Manifest.permission.CAMERA,
            Manifest.permission.RECORD_AUDIO
        )
    }
}
