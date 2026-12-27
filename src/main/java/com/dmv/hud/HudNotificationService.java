package com.dmv.hud;

import android.app.Notification;
import android.provider.Telephony;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.text.Normalizer;

public class HudNotificationService extends NotificationListenerService {
    private static final String MAPS = "com.google.android.apps.maps";
    private String lastNav = "", lastNoti = "";
    private long lastNotiAt;

    @Override public void onNotificationPosted(StatusBarNotification sbn) {
        String pkg = sbn.getPackageName();
        Notification n = sbn.getNotification();
        String title = clean(n.extras.getCharSequence(Notification.EXTRA_TITLE));
        String body = clean(n.extras.getCharSequence(Notification.EXTRA_TEXT));
        if (title.isEmpty() && body.isEmpty()) return;

        if (pkg.equals(MAPS)) {
            if (!sbn.isOngoing() || !HudService.prefs(this).getBoolean("nav", true)) return;
            String nav = title + " - " + body;
            if (!nav.equals(lastNav)) {
                lastNav = nav;
                HudService.nav(title, body);
            }
            return;
        }
        if (!HudService.prefs(this).getBoolean("noti", true)) return;
        if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;
        boolean call = Notification.CATEGORY_CALL.equals(n.category);
        boolean chat = pkg.equals("com.zing.zalo") || pkg.equals("com.facebook.orca")
                || pkg.equals(Telephony.Sms.getDefaultSmsPackage(this));
        if (!call && (!chat || sbn.isOngoing())) return;

        String msg = (call ? "Cuoc goi " : "") + title + ": " + body;
        if (msg.length() > 90) msg = msg.substring(0, 90);
        long now = System.currentTimeMillis();
        if (msg.equals(lastNoti) && now - lastNotiAt < 10000) return;
        lastNoti = msg;
        lastNotiAt = now;
        HudService.send("NOTI|" + msg);
    }

    @Override public void onNotificationRemoved(StatusBarNotification sbn) {
        if (sbn.getPackageName().equals(MAPS) && sbn.isOngoing()) {
            lastNav = "";
            HudService.clearNav();
        }
    }

    private static String clean(CharSequence c) {
        if (c == null) return "";
        return Normalizer.normalize(c, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").replace('đ', 'd').replace('Đ', 'D')
                .replaceAll("[|\\s]+", " ").replaceAll("[^\\x20-\\x7E]", "").trim();
    }
}
