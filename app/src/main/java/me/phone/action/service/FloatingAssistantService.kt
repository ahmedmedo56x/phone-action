package me.phone.action.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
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
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import me.phone.action.MainActivity
import me.phone.action.R
import me.phone.action.core.execution.TaskOrchestrator
import me.phone.action.data.model.AssistantState
import javax.inject.Inject

object FloatingOverlayState {
    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running
    internal fun setRunning(value: Boolean) { _running.value = value }
}

@AndroidEntryPoint
class FloatingAssistantService : Service() {

    @Inject
    lateinit var orchestrator: TaskOrchestrator

    private lateinit var windowManager: WindowManager
    private var overlayView: ComposeView? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private val params = lazy {
        WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 24
            y = 220
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager

        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }

        startForegroundNotification()
        try {
            showOverlay()
            FloatingOverlayState.setRunning(true)
        } catch (e: Exception) {
            cleanupOverlay()
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                if (!Settings.canDrawOverlays(this)) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                if (overlayView == null) {
                    try {
                        showOverlay()
                        FloatingOverlayState.setRunning(true)
                    } catch (e: Exception) {
                        stopSelf()
                    }
                }
            }
        }
        return START_STICKY
    }

    private fun showOverlay() {
        val owner = OverlayLifecycleOwner()
        lifecycleOwner = owner

        val view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent {
                MaterialTheme(
                    colorScheme = darkColorScheme(
                        primary = Color(0xFF7C7CFF),
                        surface = Color(0xFF1B1B26)
                    )
                ) {
                    FloatingBubbleContent(
                        orchestrator = orchestrator,
                        onOpenApp = {
                            val i = Intent(this@FloatingAssistantService, MainActivity::class.java).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                            }
                            startActivity(i)
                        },
                        onClose = { stopSelf() }
                    )
                }
            }
        }
        overlayView = view
        windowManager.addView(view, params.value)
        owner.start()
    }

    private fun cleanupOverlay() {
        lifecycleOwner?.stop()
        overlayView?.let { v ->
            try { windowManager.removeView(v) } catch (e: Exception) { }
        }
        overlayView = null
        lifecycleOwner = null
        FloatingOverlayState.setRunning(false)
    }

    override fun onDestroy() {
        cleanupOverlay()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    private fun startForegroundNotification() {
        val channelId = "floating_assistant"
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(channelId, "Floating assistant", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val openIntent = Intent(this, MainActivity::class.java)
        val pi = PendingIntent.getActivity(this, 0, openIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

        val stopIntent = Intent(this, FloatingAssistantService::class.java).apply { action = ACTION_STOP }
        val stopPi = PendingIntent.getService(this, 1, stopIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

        val notification: Notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.floating_assistant_subtitle))
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentIntent(pi)
            .addAction(0, getString(R.string.stop_floating), stopPi)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                1001,
                notification,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(1001, notification)
        }
    }

    companion object {
        const val ACTION_START = "me.phone.action.FLOATING_START"
        const val ACTION_STOP = "me.phone.action.FLOATING_STOP"
    }
}

@Composable
private fun FloatingBubbleContent(
    orchestrator: TaskOrchestrator,
    onOpenApp: () -> Unit,
    onClose: () -> Unit
) {
    val state by orchestrator.assistantState.collectAsState()
    val transcript by orchestrator.liveTranscript.collectAsState()
    var expanded by rememberSaveable { mutableStateOf(false) }

    val accent = when (state) {
        AssistantState.LISTENING -> Color(0xFF22C55E)
        AssistantState.EXECUTING, AssistantState.PROCESSING -> Color(0xFFF59E0B)
        AssistantState.ERROR -> Color(0xFFEF4444)
        else -> Color(0xFF7C7CFF)
    }

    Column(horizontalAlignment = Alignment.End) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(Color(0xFF16161F))
                .clickable { expanded = !expanded },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (state == AssistantState.LISTENING) Icons.Filled.Stop else Icons.Filled.Mic,
                    contentDescription = "Assistant",
                    tint = accent,
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        if (expanded) {
            Spacer(Modifier.height(8.dp))
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color(0xFF1B1B26),
                tonalElevation = 4.dp,
                shadowElevation = 8.dp,
                modifier = Modifier.width(236.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Phone Action", color = Color.White, fontSize = 13.sp, style = MaterialTheme.typography.labelLarge)
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Close",
                            tint = Color(0xFF9CA3AF),
                            modifier = Modifier
                                .size(20.dp)
                                .clickable { onClose() }
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (transcript.isNotBlank()) transcript else state.name.lowercase().replaceFirstChar { it.titlecase() },
                        color = Color(0xFFD1D5DB),
                        fontSize = 12.sp,
                        maxLines = 3
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilledIconButton(
                            onClick = {
                                if (state == AssistantState.LISTENING) orchestrator.stopListening()
                                else orchestrator.startListening()
                            },
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = accent)
                        ) {
                            Icon(
                                if (state == AssistantState.LISTENING) Icons.Filled.Stop else Icons.Filled.Mic,
                                contentDescription = "Mic",
                                tint = Color.White
                            )
                        }
                        FilledTonalIconButton(onClick = { orchestrator.stopSpeaking() }) {
                            Icon(Icons.Filled.Stop, contentDescription = "Stop speaking")
                        }
                        FilledTonalIconButton(onClick = onOpenApp) {
                            Icon(Icons.Filled.OpenInNew, contentDescription = "Open app")
                        }
                    }
                }
            }
        }
    }
}

private class OverlayLifecycleOwner : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val store = ViewModelStore()
    private val savedStateController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore get() = store
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

    fun start() {
        savedStateController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    fun stop() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        store.clear()
    }
}
