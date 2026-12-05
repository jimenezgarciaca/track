package dev.samuelq.gpx.data.record

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.VibrationEffect
import android.os.VibratorManager
import androidx.annotation.StringRes
import androidx.core.app.NotificationCompat
import androidx.core.content.getSystemService
import dev.samuelq.gpx.MainActivity
import dev.samuelq.gpx.R
import dev.samuelq.gpx.core.analysis.FollowStatus

/**
 * Says so when a followed route is left, walked the wrong way or finished: a vibration and a
 * notification with the channel's sound, so it's noticed with the phone in a pocket. Coming
 * back onto the route clears it with a short buzz.
 */
internal class FollowAlerts(private val context: Context) {

    private var last: Alert? = null

    private enum class Alert(@param:StringRes val text: Int) {
        OFF_ROUTE(R.string.follow_off_route_alert),
        WRONG_WAY(R.string.follow_wrong_way_alert),
        ARRIVED(R.string.follow_arrived),
    }

    fun update(status: FollowStatus) {
        val now = when {
            status.offRoute -> Alert.OFF_ROUTE
            status.wrongWay -> Alert.WRONG_WAY
            status.arrived -> Alert.ARRIVED
            else -> null
        }
        val before = last
        if (now == before) return
        // Arrival is said once: walking past the end and back doesn't repeat it.
        if (now == null && before == Alert.ARRIVED) return
        last = now
        when (now) {
            null -> {
                cancel()
                vibrate(BACK_ON_ROUTE)
            }
            else -> {
                notify(now.text)
                vibrate(if (now == Alert.ARRIVED) ARRIVED else WARNING)
            }
        }
    }

    fun clear() {
        last = null
        cancel()
    }

    private fun vibrate(pattern: LongArray) {
        val vibrator = context.getSystemService<VibratorManager>()?.defaultVibrator ?: return
        if (vibrator.hasVibrator()) vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
    }

    private fun notify(@StringRes text: Int) {
        val manager = context.getSystemService<NotificationManager>() ?: return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.follow_channel),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                // The app vibrates itself, with its own patterns.
                enableVibration(false)
                setShowBadge(false)
            },
        )
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_warning)
            .setContentTitle(context.getString(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        runCatching { manager.notify(NOTIFICATION_ID, notification) }
    }

    private fun cancel() {
        context.getSystemService<NotificationManager>()?.cancel(NOTIFICATION_ID)
    }

    private companion object {
        const val CHANNEL_ID = "follow"
        const val NOTIFICATION_ID = 3

        val WARNING = longArrayOf(0, 500, 200, 500, 200, 500)
        val ARRIVED = longArrayOf(0, 300, 150, 300)
        val BACK_ON_ROUTE = longArrayOf(0, 150)
    }
}
