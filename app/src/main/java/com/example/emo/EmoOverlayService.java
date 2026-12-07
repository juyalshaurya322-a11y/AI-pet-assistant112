package com.example.emo;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.IBinder;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.LinearLayout;
import android.widget.TextView;

public class EmoOverlayService extends Service {
    private static final String CHANNEL = "emo_overlay_channel";
    private WindowManager windowManager;
    private View overlay;

    @Override public void onCreate() {
        super.onCreate();
        createNotificationChannel();
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent pending = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
        Notification notification;
        if (Build.VERSION.SDK_INT >= 26) {
            notification = new Notification.Builder(this, CHANNEL)
                    .setContentTitle("EMO is active")
                    .setContentText("Tap to open EMO controls")
                    .setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setContentIntent(pending).build();
        } else {
            notification = new Notification.Builder(this)
                    .setContentTitle("EMO is active")
                    .setContentText("Tap to open EMO controls")
                    .setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setContentIntent(pending).build();
        }
        startForeground(71, notification);
        showOverlay();
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(CHANNEL, "EMO overlay", NotificationManager.IMPORTANCE_LOW);
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.createNotificationChannel(channel);
        }
    }

    private void showOverlay() {
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        LinearLayout shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setBackgroundColor(Color.TRANSPARENT);

        TextView handle = new TextView(this);
        handle.setText("  EMO  •  drag here       ✕  ");
        handle.setTextColor(Color.WHITE);
        handle.setTextSize(14);
        handle.setPadding(14, 9, 14, 9);
        handle.setBackgroundColor(Color.rgb(35, 42, 55));
        shell.addView(handle);

        WebView web = new WebView(this);
        web.setBackgroundColor(Color.TRANSPARENT);
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(true);
        web.setVerticalScrollBarEnabled(false);
        web.setHorizontalScrollBarEnabled(false);
        web.loadUrl("file:///android_asset/index.html");
        shell.addView(web, new LinearLayout.LayoutParams(dp(300), dp(360)));

        final WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                dp(300), WindowManager.LayoutParams.WRAP_CONTENT,
                Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        params.y = dp(90);
        handle.setOnTouchListener(new View.OnTouchListener() {
            private int startX, startY;
            private float downX, downY;
            @Override public boolean onTouch(View v, MotionEvent event) {
                if (event.getAction() == MotionEvent.ACTION_DOWN) {
                    startX = params.x; startY = params.y;
                    downX = event.getRawX(); downY = event.getRawY();
                    return true;
                } else if (event.getAction() == MotionEvent.ACTION_MOVE) {
                    params.x = startX + (int)(event.getRawX() - downX);
                    params.y = startY + (int)(event.getRawY() - downY);
                    windowManager.updateViewLayout(overlay, params);
                    return true;
                } else if (event.getAction() == MotionEvent.ACTION_UP) {
                    if (Math.abs(event.getRawX() - downX) < dp(8) && Math.abs(event.getRawY() - downY) < dp(8)) stopSelf();
                    return true;
                }
                return false;
            }
        });
        overlay = shell;
        windowManager.addView(overlay, params);
    }

    private int dp(int value) { return (int)(value * getResources().getDisplayMetrics().density + 0.5f); }

    @Override public void onDestroy() {
        if (windowManager != null && overlay != null) {
            try { windowManager.removeView(overlay); } catch (Exception ignored) { }
        }
        overlay = null;
        stopForeground(true);
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
