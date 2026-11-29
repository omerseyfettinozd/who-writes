package io.whowrites.app.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.whowrites.app.MainActivity
import io.whowrites.app.R
import io.whowrites.model.Notification

/**
 * Posts core notifications (DESIGN §4). One OS notification per core key:
 * tag = key, id = [NOTIFICATION_ID], so "typing" is replaced in place by
 * "typed but didn't send" and dismissed when the message arrives.
 */
class AndroidNotifier(private val context: Context) {

    companion object {
        const val CHANNEL_TYPING = "typing"
        const val CHANNEL_GHOST = "ghost"
        const val CHANNEL_HEALTH = "health"
        const val CHANNEL_SERVICE = "service"
        const val CHANNEL_WATCHDOG = "watchdog"
        private const val NOTIFICATION_ID = 1
        const val ACCENT_COFFEE = 0xFF6F4326.toInt()
        private val TYPING_VIBRATION = longArrayOf(0, 60)

        private val LEADING_EMOJI_PREFIXES = listOf(
            "\u270D\uFE0F",
            "\u270D",
            "\uD83C\uDF99\uFE0F",
            "\uD83C\uDF99",
            "\uD83D\uDC40",
        )

        internal fun stripLeadingNotificationEmoji(title: String): String {
            var current = title.trimStart()
            for (prefix in LEADING_EMOJI_PREFIXES) {
                if (current.startsWith(prefix)) {
                    current = current.removePrefix(prefix).trimStart()
                    break
                }
            }
            return current
        }

        fun ensureChannels(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val nm = context.getSystemService(NotificationManager::class.java)
            val channels = listOf(
                NotificationChannel(
                    CHANNEL_TYPING,
                    context.getString(R.string.channel_typing),
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    description = context.getString(R.string.channel_typing_desc)
                    enableVibration(true)
                    vibrationPattern = TYPING_VIBRATION
                    setSound(null, null)
                },
                NotificationChannel(
                    CHANNEL_GHOST,
                    context.getString(R.string.channel_ghost),
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply { description = context.getString(R.string.channel_ghost_desc) },
                NotificationChannel(
                    CHANNEL_HEALTH,
                    context.getString(R.string.channel_health),
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply { description = context.getString(R.string.channel_health_desc) },
                NotificationChannel(
                    CHANNEL_WATCHDOG,
                    context.getString(R.string.channel_watchdog),
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply { description = context.getString(R.string.channel_watchdog_desc) },
                NotificationChannel(
                    CHANNEL_SERVICE,
                    context.getString(R.string.channel_service),
                    NotificationManager.IMPORTANCE_MIN,
                ).apply {
                    description = context.getString(R.string.channel_service_desc)
                    setShowBadge(false)
                    setSound(null, null)
                },
            )
            nm.createNotificationChannels(channels)
        }

        /** Deep link the UI understands (`App(pendingDeepLink = …)`). */
        fun contactDeepLink(id: String): Uri = Uri.parse("whowrites://contact/${Uri.encode(id)}")

        fun isGroup(chatId: String?): Boolean = chatId?.endsWith("@g.us") == true
    }

    private val manager = NotificationManagerCompat.from(context)

    init {
        ensureChannels(context)
    }

    fun show(n: Notification) {
        if (!canPost()) return
        val channel = when (n.kind) {
            "typing" -> CHANNEL_TYPING
            "ghost" -> CHANNEL_GHOST
            else -> CHANNEL_HEALTH
        }
        val targetId = if (isGroup(n.chatId)) n.chatId else n.senderId ?: n.chatId
        val isAudio = n.media == "audio" || n.media == "mixed"
        val smallIcon = when {
            isAudio -> R.drawable.ic_stat_audio
            n.kind == "ghost" -> R.drawable.ic_stat_ghost
            else -> R.drawable.ic_stat_typing
        }
        val cleanTitle = stripLeadingNotificationEmoji(n.title)
        val builder = NotificationCompat.Builder(context, channel)
            .setSmallIcon(smallIcon)
            .setColor(ACCENT_COFFEE)
            .setContentTitle(cleanTitle)
            .setContentText(n.body.ifBlank { null })
            .setCategory(
                if (n.kind == "health") NotificationCompat.CATEGORY_STATUS else NotificationCompat.CATEGORY_MESSAGE,
            )
            .setPriority(
                if (n.kind == "health") NotificationCompat.PRIORITY_DEFAULT else NotificationCompat.PRIORITY_HIGH,
            )
            .setOnlyAlertOnce(n.kind == "typing")
            .setAutoCancel(true)
            .setSilent(n.silent)
            .setContentIntent(contentIntent(n.key, targetId))

        if (n.kind == "typing") builder.setTimeoutAfter(30_000)

        if (n.kind == "typing" || n.kind == "ghost") {
            builder.addAction(0, context.getString(R.string.action_open_whatsapp), openWhatsAppIntent(n.key))
            val sender = n.senderId
            if (sender != null) {
                builder.addAction(
                    0,
                    context.getString(R.string.action_mute_contact),
                    muteIntent(n.key, n.chatId, sender),
                )
            }
        }
        try {
            manager.notify(n.key, NOTIFICATION_ID, builder.build())
        } catch (_: SecurityException) {
            // Permission revoked between the check and the post; nothing to do.
        }
    }

    fun dismiss(key: String) {
        manager.cancel(key, NOTIFICATION_ID)
    }

    private fun canPost(): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        return manager.areNotificationsEnabled()
    }

    private fun requestCode(key: String, salt: Int) = key.hashCode() * 31 + salt

    private fun contentIntent(key: String, targetId: String?): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            if (targetId != null) data = contactDeepLink(targetId)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return PendingIntent.getActivity(
            context,
            requestCode(key, 1),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun openWhatsAppIntent(key: String): PendingIntent {
        val intent = WhatsAppLauncher.launchIntent(context)
            ?: Intent(context, MainActivity::class.java)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(
            context,
            requestCode(key, 2),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun muteIntent(key: String, chatId: String?, senderId: String): PendingIntent {
        val intent = Intent(context, MuteReceiver::class.java).apply {
            action = MuteReceiver.ACTION_MUTE
            putExtra(MuteReceiver.EXTRA_KEY, key)
            putExtra(MuteReceiver.EXTRA_CONTACT, senderId)
            if (isGroup(chatId)) putExtra(MuteReceiver.EXTRA_GROUP, chatId)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode(key, 3),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}

/** Finds WhatsApp (consumer first, then Business). */
object WhatsAppLauncher {
    private val packages = listOf("com.whatsapp", "com.whatsapp.w4b")

    fun launchIntent(context: Context): Intent? =
        packages.firstNotNullOfOrNull { context.packageManager.getLaunchIntentForPackage(it) }
}
