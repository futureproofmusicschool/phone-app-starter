// Keeps the metronome playing with the screen off or the app in the
// background. Android only allows that for a "foreground service", which
// must show a notification. The notification has a Stop button.
//
// It also stops the metronome when headphones are unplugged, so it does
// not suddenly play out loud from the speaker.
//
// Order matters: Android crashes an app whose service is stopped before it
// has called startForeground. So nothing else ever stops this service. It
// first goes into the foreground, then watches the metronome and stops
// itself once the clicks have stopped.
package com.example.pocketstudio.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import com.example.pocketstudio.MainActivity
import com.example.pocketstudio.R

class MetronomeService : Service() {
    private val becomingNoisy = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) MetronomePlayer.stop(context)
        }
    }
    private var receiverRegistered = false
    private val scope = MainScope()
    private var watcher: Job? = null
    private var lastStartId = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        if (intent?.action == ACTION_STOP) {
            MetronomePlayer.stop(this)
            // Only reached from our own notification, so normally the
            // watcher below is running and will close the service.
            if (watcher == null) stopSelf(startId)
            return START_NOT_STICKY
        }
        createChannel()
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            buildNotification(),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0,
        )
        if (!receiverRegistered) {
            ContextCompat.registerReceiver(
                this, becomingNoisy, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            receiverRegistered = true
        }
        // Now that we are in the foreground it is safe to stop. Leave as soon
        // as the metronome is not playing (straight away if it already
        // stopped before this service got going).
        if (watcher == null) {
            watcher = scope.launch {
                while (true) {
                    MetronomePlayer.isPlaying.first { !it }
                    // Fails if Start was pressed again in the meantime; then
                    // keep running and wait for the next stop.
                    if (stopSelfResult(lastStartId)) break
                    MetronomePlayer.isPlaying.first { it }
                }
            }
        }
        // Do not restart by itself after the system kills the app.
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        if (receiverRegistered) unregisterReceiver(becomingNoisy)
        receiverRegistered = false
        super.onDestroy()
    }

    /** The app was swiped away from recents: stop clicking. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        MetronomePlayer.stop(this)
        super.onTaskRemoved(rootIntent)
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(CHANNEL_ID, "Metronome", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Shows while the metronome is playing"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, MetronomeService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Metronome playing")
            .setContentText("${MetronomePlayer.bpm.value.toInt()} BPM")
            .setContentIntent(openApp)
            .addAction(0, "Stop", stop)
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "metronome"
        private const val NOTIFICATION_ID = 1
        private const val ACTION_STOP = "com.example.pocketstudio.STOP_METRONOME"

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, MetronomeService::class.java))
        }

    }
}
