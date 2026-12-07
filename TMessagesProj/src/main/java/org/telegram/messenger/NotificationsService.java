/*
 * This is the source code of Telegram for Android v. 1.3.x.
 * It is licensed under GNU GPL v. 2 or later.
 * You should have received a copy of the license in this archive (see LICENSE).
 *
 * Copyright Nikolai Kudashov, 2013-2018.
 */

package org.telegram.messenger;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;
import android.util.Log;

import androidx.core.app.NotificationCompat;

import xyz.nextalone.nagram.NaConfig;

public class NotificationsService extends Service {

    private static final String CHANNEL_ID = "push_service_channel";
    private static final String CHANNEL_ID_QUIET = "push_service_channel_min";
    // the quiet notification's channel is made switched off: it never shows, the service keeps running
    private static final String CHANNEL_ID_HIDDEN = "push_service_channel_off";

    @Override
    public void onCreate() {
        super.onCreate();
        ApplicationLoader.postInitApplication();
        goForeground();
    }

    private void goForeground() {
        final boolean lowPowerBg = app.exteraless.general.GeneralConfig.backgroundKeepAlive();
        final boolean visible = !lowPowerBg && NaConfig.INSTANCE.getPushServiceTypeInAppDialog().Bool();
        if (visible) {
            goForeground(CHANNEL_ID, true, lowPowerBg);
        } else if (!goForeground(CHANNEL_ID_HIDDEN, false, lowPowerBg)) {
            // a firmware that refuses a service with its notification off still gets the quiet one
            goForeground(CHANNEL_ID_QUIET, false, lowPowerBg);
        }
    }

    private boolean goForeground(String channelId, boolean visible, boolean lowPowerBg) {
        NotificationManager notificationManager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && notificationManager != null) {
            NotificationChannel channel = new NotificationChannel(channelId,
                    LocaleController.getString(R.string.NagramXPushService),
                    visible ? NotificationManager.IMPORTANCE_DEFAULT
                            : CHANNEL_ID_HIDDEN.equals(channelId) ? NotificationManager.IMPORTANCE_NONE : NotificationManager.IMPORTANCE_MIN);
            channel.setShowBadge(false);
            if (!visible) {
                channel.setSound(null, null);
                channel.enableVibration(false);
            }
            notificationManager.createNotificationChannel(channel);
        }
        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, channelId)
                .setShowWhen(false)
                // Android 14+ lets a non-ongoing service notification be swiped away; the service keeps running
                .setOngoing(visible)
                .setSilent(!visible)
                .setPriority(visible ? NotificationCompat.PRIORITY_DEFAULT : NotificationCompat.PRIORITY_MIN)
                .setSmallIcon(app.exteraless.appicons.NotificationIconHelper.currentSmallIcon())
                .setContentText(LocaleController.getString(lowPowerBg ? R.string.OEGeneralBgKeepAliveNotif : R.string.NagramXPushService));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            // the app may not drop a foreground service's notification, the user may turn its channel off
            Intent channelSettings = new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName())
                    .putExtra(Settings.EXTRA_CHANNEL_ID, channelId)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            PendingIntent hide = PendingIntent.getActivity(this, 9999, channelSettings,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            builder.setContentIntent(hide)
                    .addAction(0, LocaleController.getString(R.string.OEGeneralBgKeepAliveHide), hide);
        }
        Notification notification = builder.build();
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(9999, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING);
            } else {
                startForeground(9999, notification);
            }
            return true;
        } catch (Throwable e) {
            Log.e("TFOSS", "Failed to start push service", e);
            if (!CHANNEL_ID_HIDDEN.equals(channelId)) {
                stopSelf();
            }
            return false;
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        goForeground();
        return START_STICKY;
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        super.onTaskRemoved(rootIntent);
        requestRestart();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    public void onDestroy() {
        super.onDestroy();
        try {
            stopForeground(true);
        } catch (Throwable ignore) {
        }
        requestRestart();
    }

    private void requestRestart() {
        if (ApplicationLoader.shouldRunPushService()) {
            Intent intent = new Intent("org.telegram.start");
            intent.setPackage(getPackageName());
            try {
                sendBroadcast(intent);
            } catch (Exception ex) {
                // 辣鷄miui 就你事最多.jpg
            }
        }
    }
}
