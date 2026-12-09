package com.example.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.example.JoyaApplication
import com.example.MainActivity
import com.example.R
import com.example.commands.InputSource
import com.example.model.OrbListeningState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Foreground Service powering the floating JOYA purple orb over other apps (e.g., YouTube),
 * persistent Pause/Stop notification controls, and optional continuous wake-word listening.
 */
class JoyaOverlayService : Service(), LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val store = ViewModelStore()
    private val savedStateController = SavedStateRegistryController.create(this)
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var windowManager: WindowManager? = null
    private var overlayView: ComposeView? = null
    private var overlayParams: WindowManager.LayoutParams? = null
    private var isPaused = false
    private var wakeWordEnabled = false

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore get() = store
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

    override fun onCreate() {
        super.onCreate()
        savedStateController.performRestore(null)
        lifecycleRegistry.currentState = Lifecycle.State.CREATED
        createNotificationChannel()
        windowManager = getSystemService(WINDOW_SERVICE) as? WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSessionCompletely()
                return START_NOT_STICKY
            }
            ACTION_PAUSE -> {
                isPaused = true
                val container = (application as? JoyaApplication)?.container
                container?.speechCaptureManager?.pauseListening()
                container?.voiceManager?.stopSpeaking()
                updateNotification()
                return START_STICKY
            }
            ACTION_RESUME -> {
                isPaused = false
                val container = (application as? JoyaApplication)?.container
                if (wakeWordEnabled) {
                    container?.speechCaptureManager?.resumeListening()
                } else {
                    container?.speechCaptureManager?.markIdleOverlayOnly()
                }
                updateNotification()
                return START_STICKY
            }
            else -> {
                wakeWordEnabled = intent?.getBooleanExtra(EXTRA_WAKE_WORD, false) ?: false
                isPaused = false
                startForegroundSafe()
                lifecycleRegistry.currentState = Lifecycle.State.RESUMED
                attachOverlayIfPermitted()
                startListeningIfEnabled()
                _isOverlayRunning.value = true
            }
        }
        return START_STICKY
    }

    private fun startForegroundSafe() {
        val notification = buildNotification()
        val hasMic = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val fgsType = if (hasMic) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            }
            startForeground(NOTIFICATION_ID, notification, fgsType)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun startListeningIfEnabled() {
        val container = (application as? JoyaApplication)?.container ?: return
        if (wakeWordEnabled) {
            serviceScope.launch {
                container.speechCaptureManager.startContinuousWakeWord(
                    languageTag = "hinglish",
                    onWakeCommand = { spoken ->
                        container.submitExternalCommand(spoken, InputSource.USER_VOICE)
                    },
                    onError = { err ->
                        _lastOverlayStatus.value = err
                    }
                )
            }
        } else {
            container.speechCaptureManager.markIdleOverlayOnly()
        }
    }

    private fun attachOverlayIfPermitted() {
        if (!Settings.canDrawOverlays(this) || overlayView != null) return
        val wm = windowManager ?: return

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 32
            y = 260
        }
        overlayParams = params

        val composeView = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@JoyaOverlayService)
            setViewTreeViewModelStoreOwner(this@JoyaOverlayService)
            setViewTreeSavedStateRegistryOwner(this@JoyaOverlayService)
            setContent {
                FloatingOrbOverlayContent(
                    onUpdateDrag = { dx, dy ->
                        val p = overlayParams ?: return@FloatingOrbOverlayContent
                        p.x = (p.x + dx.toInt()).coerceAtLeast(0)
                        p.y = (p.y + dy.toInt()).coerceAtLeast(80)
                        runCatching { wm.updateViewLayout(this, p) }
                    },
                    onSetFocusable = { focusable ->
                        val p = overlayParams ?: return@FloatingOrbOverlayContent
                        p.flags = if (focusable) {
                            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        } else {
                            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        }
                        runCatching { wm.updateViewLayout(this, p) }
                    },
                    onStopService = { stopSessionCompletely() }
                )
            }
        }

        runCatching {
            wm.addView(composeView, params)
            overlayView = composeView
        }.onFailure {
            _lastOverlayStatus.value = "Could not attach overlay: ${it.message}"
        }
    }

    @Composable
    private fun FloatingOrbOverlayContent(
        onUpdateDrag: (Float, Float) -> Unit,
        onSetFocusable: (Boolean) -> Unit,
        onStopService: () -> Unit
    ) {
        val container = (application as? JoyaApplication)?.container
        val listeningState by (container?.speechCaptureManager?.listeningState
            ?: MutableStateFlow(OrbListeningState.IDLE)).collectAsState()
        val lastReply by (container?.lastAssistantReply
            ?: MutableStateFlow("Tap mic or type a command for JOYA.")).collectAsState()
        val statusNote by _lastOverlayStatus.collectAsState()

        var expanded by remember { mutableStateOf(false) }
        var draftText by remember { mutableStateOf("") }

        Column(horizontalAlignment = Alignment.Start) {
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(Color(0xFFD69BFF), Color(0xFF7B2CBF), Color(0xFF240046))
                        )
                    )
                    .border(2.dp, Color(0xFF6FE3FF), CircleShape)
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            onUpdateDrag(dragAmount.x, dragAmount.y)
                        }
                    }
                    .clickable {
                        expanded = !expanded
                        onSetFocusable(expanded)
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.AutoAwesome,
                    contentDescription = "JOYA Floating Orb",
                    tint = Color.White,
                    modifier = Modifier.size(26.dp)
                )
            }

            AnimatedVisibility(visible = expanded) {
                Surface(
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .widthIn(min = 270.dp, max = 320.dp),
                    shape = RoundedCornerShape(18.dp),
                    color = Color(0xF0130E24),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF7B4DFF))
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "JOYA • ${listeningState.label}",
                                color = Color(0xFF6FE3FF),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = {
                                    expanded = false
                                    onSetFocusable(false)
                                },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = "Minimize panel", tint = Color.White)
                            }
                        }

                        if (!statusNote.isNullOrBlank()) {
                            Text(
                                text = statusNote!!,
                                color = Color(0xFFFF7AC6),
                                fontSize = 11.sp,
                                modifier = Modifier.padding(bottom = 4.dp)
                            )
                        }

                        Text(
                            text = lastReply.take(180),
                            color = Color(0xFFEAE4FF),
                            fontSize = 12.sp,
                            maxLines = 4,
                            modifier = Modifier.padding(vertical = 6.dp)
                        )

                        OutlinedTextField(
                            value = draftText,
                            onValueChange = { draftText = it },
                            placeholder = { Text("YouTube kholo / Ask JOYA…", fontSize = 12.sp) },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = Color(0xFFB967FF),
                                unfocusedBorderColor = Color(0xFF4B358A)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = {
                                    container?.speechCaptureManager?.startSingleCapture(
                                        languageTag = "hinglish",
                                        onPartial = { _lastOverlayStatus.value = it },
                                        onFinal = { spoken ->
                                            _lastOverlayStatus.value = "Heard: $spoken"
                                            container.submitExternalCommand(spoken, InputSource.USER_VOICE)
                                        },
                                        onError = { _lastOverlayStatus.value = it }
                                    )
                                }
                            ) {
                                Icon(Icons.Filled.Mic, contentDescription = "Speak command", tint = Color(0xFF6FE3FF))
                            }

                            IconButton(
                                onClick = {
                                    val cmd = draftText.trim()
                                    if (cmd.isNotEmpty()) {
                                        draftText = ""
                                        container?.submitExternalCommand(cmd, InputSource.USER_TYPED)
                                    }
                                }
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.Send,
                                    contentDescription = "Send command",
                                    tint = Color(0xFFB967FF)
                                )
                            }

                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0x33FF5C7A))
                                    .clickable { onStopService() }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Filled.Stop,
                                    contentDescription = "Stop JOYA orb and mic",
                                    tint = Color(0xFFFF5C7A),
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Stop", color = Color(0xFFFF5C7A), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun stopSessionCompletely() {
        val container = (application as? JoyaApplication)?.container
        container?.speechCaptureManager?.stopAndRelease()
        container?.voiceManager?.stopSpeaking()
        removeOverlay()
        _isOverlayRunning.value = false
        _lastOverlayStatus.value = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun removeOverlay() {
        overlayView?.let { view ->
            runCatching { windowManager?.removeView(view) }
        }
        overlayView = null
    }

    private fun updateNotification() {
        val nm = getSystemService(NotificationManager::class.java)
        nm?.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val pauseOrResumeIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, JoyaOverlayService::class.java).apply {
                action = if (isPaused) ACTION_RESUME else ACTION_PAUSE
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, JoyaOverlayService::class.java).apply {
                action = ACTION_STOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stateLabel = when {
            isPaused -> "Paused"
            wakeWordEnabled -> "Wake-word listening active"
            else -> "Floating orb active"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("JOYA AI Assistant")
            .setContentText(stateLabel)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, if (isPaused) "Resume" else "Pause", pauseOrResumeIntent)
            .addAction(0, "Stop", stopIntent)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "JOYA Floating Session",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Controls JOYA floating orb and optional microphone listening"
            }
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        val container = (application as? JoyaApplication)?.container
        container?.speechCaptureManager?.stopAndRelease()
        removeOverlay()
        store.clear()
        serviceScope.cancel()
        _isOverlayRunning.value = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "com.joya.assistant.action.START_ORB"
        const val ACTION_PAUSE = "com.joya.assistant.action.PAUSE_ORB"
        const val ACTION_RESUME = "com.joya.assistant.action.RESUME_ORB"
        const val ACTION_STOP = "com.joya.assistant.action.STOP_ORB"
        const val EXTRA_WAKE_WORD = "extra_wake_word"

        private const val CHANNEL_ID = "joya_orb_channel"
        private const val NOTIFICATION_ID = 7071

        private val _isOverlayRunning = MutableStateFlow(false)
        val isOverlayRunning: StateFlow<Boolean> = _isOverlayRunning.asStateFlow()

        private val _lastOverlayStatus = MutableStateFlow<String?>(null)
        val lastOverlayStatus: StateFlow<String?> = _lastOverlayStatus.asStateFlow()
    }
}
