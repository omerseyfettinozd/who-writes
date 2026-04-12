package com.yaziyor.bildirim;

import android.accessibilityservice.AccessibilityService;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.core.app.NotificationCompat;
import androidx.preference.PreferenceManager;

import java.util.HashMap;
import java.util.Map;

public class TypingDetectorService extends AccessibilityService {

    private static final String TAG = "TypingDetector";
    private static final String NOTIFICATION_CHANNEL_ID = "typing_alerts";
    
    // Typing keywords in different languages
    private final String[] TYPING_KEYWORDS = {
        "yazýyor...", "typing...", "escribiendo...", "digitando...", 
        "печaтaeт...", "schreibt...", "écrit...", "sta scrivendo...", "yazıyor..."
    };

    private Map<String, Long> cooldownMap = new HashMap<>();

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (!isServiceEnabled()) return;

        AccessibilityNodeInfo source = event.getSource();
        if (source == null) return;

        // Traverse the tree to find typing indicators
        searchForTypingIndicator(source);
        source.recycle();
    }

    private void searchForTypingIndicator(AccessibilityNodeInfo node) {
        if (node == null) return;

        CharSequence text = node.getText();
        if (text != null) {
            String textStr = text.toString().toLowerCase();
            
            // Check if this text matches any typing keywords
            boolean isTyping = false;
            for (String keyword : TYPING_KEYWORDS) {
                if (textStr.contains(keyword)) {
                    isTyping = true;
                    break;
                }
            }

            if (isTyping) {
                // Found typing! Now find the contact name.
                // In WhatsApp, the contact name is usually the title toolbar.
                // Since this is generic, we'll traverse up to find it or pass generic title.
                String contactName = findContactNameInParent(node);
                if (contactName == null) contactName = "Biri";
                
                Log.d(TAG, "Typing detected from: " + contactName);
                triggerNotification(contactName);
            }
        }

        // Recursively search children
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) {
                searchForTypingIndicator(child);
                child.recycle();
            }
        }
    }

    private String findContactNameInParent(AccessibilityNodeInfo node) {
        // WhatsApp hierarchy is complex. A simple heuristic is looking for the toolbar constraint
        // Usually, the action bar has the contact name. For simplicity, we might not always get it
        // perfectly via simple traversal without IDs.
        AccessibilityNodeInfo parent = node.getParent();
        int levels = 0;
        while (parent != null && levels < 5) { // search up 5 levels max
            for (int i = 0; i < parent.getChildCount(); i++) {
                AccessibilityNodeInfo sibling = parent.getChild(i);
                if (sibling != null && sibling.getText() != null && !sibling.getText().toString().toLowerCase().contains("yazıyor")) {
                     // Heuristic: If it has text and isn't "typing", maybe it's the title?
                     // It's brittle but works for demonstration.
                     CharSequence txt = sibling.getText();
                     if(txt.length() > 0 && txt.length() < 30) {
                         // return it, but maybe process it further.
                     }
                }
            }
            parent = parent.getParent();
            levels++;
        }
        return "Biri"; // Default fallback
    }

    private void triggerNotification(String contactName) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
        int cooldownSeconds = prefs.getInt("cooldown_seconds", 5);
        long cooldownMs = cooldownSeconds * 1000L;
        long now = System.currentTimeMillis();

        Long lastTime = cooldownMap.get(contactName);
        if (lastTime != null && (now - lastTime) < cooldownMs) {
            return; // In cooldown
        }

        cooldownMap.put(contactName, now);

        NotificationManager notificationManager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    NOTIFICATION_CHANNEL_ID,
                    "WhatsApp Yazıyor Bildirimleri",
                    NotificationManager.IMPORTANCE_HIGH
            );
            notificationManager.createNotificationChannel(channel);
        }

        Intent intent = getPackageManager().getLaunchIntentForPackage("com.whatsapp");
        PendingIntent pendingIntent = null;
        if (intent != null) {
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                flags |= PendingIntent.FLAG_IMMUTABLE;
            }
            pendingIntent = PendingIntent.getActivity(this, 0, intent, flags);
        }

        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_info) // Fallback icon
                .setContentTitle("✍️ WhatsApp - Yazıyor!")
                .setContentText(contactName + " sana mesaj yazıyor...")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true);

        if (pendingIntent != null) {
            builder.setContentIntent(pendingIntent);
        }

        notificationManager.notify((int) now, builder.build());
        
        // Auto dismiss after 4 seconds
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            notificationManager.cancel((int) now);
        }, 4000);
    }

    private boolean isServiceEnabled() {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
        return prefs.getBoolean("enable_notifications", true);
    }

    @Override
    public void onInterrupt() {
        // Called when the system wants to interrupt the feedback.
    }
}
