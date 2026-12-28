package org.leanbitlab.files2.host

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import org.leanbitlab.files2.MainActivity

/**
 * Keeps the process in the foreground while a copy, move, extract or archive runs, so Android does not
 * kill it mid-transfer once the user leaves the app. It does no work itself.
 */
class TransferService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Every startForegroundService call must be answered by startForeground, also the stop request.
        try {
            promote()
        } catch (e: IllegalStateException) {
            // Android 15+ refuses once the daily background limit is used up; the transfer itself still runs.
            Log.w("LF_TRANSFER", "foreground refused", e)
            stopSelf(startId)
            return START_NOT_STICKY
        }
        if (intent?.getBooleanExtra(EXTRA_BUSY, true) == false) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            // With the id, a newer start that still waits keeps the service; without it Android crashes the app.
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    /** Android 15+ allows six hours a day in the background, then the service must stop at once or the app crashes. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        Log.w("LF_TRANSFER", "foreground time limit reached")
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf(startId)
    }

    private fun promote() {
        NotificationManagerCompat.from(this).createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_LOW).setName("File operations").build(),
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("LeanFiles")
            .setContentText("Working on your files")
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        private const val CHANNEL_ID = "file_operations"
        private const val NOTIFICATION_ID = 1
        private const val EXTRA_BUSY = "busy"

        fun setBusy(context: Context, busy: Boolean) {
            val intent = Intent(context, TransferService::class.java).putExtra(EXTRA_BUSY, busy)
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (e: IllegalStateException) {
                // Android 12+ refuses a foreground start from the background; the transfer itself still runs.
                Log.w("LF_TRANSFER", "foreground service not started", e)
            }
        }
    }
}
