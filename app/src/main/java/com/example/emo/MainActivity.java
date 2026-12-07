package com.example.emo;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public class MainActivity extends Activity {
    private static final int OVERLAY_REQUEST = 4102;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        showHome();
    }

    private void showHome() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(32, 48, 32, 32);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView title = new TextView(this);
        title.setText("EMO Floating Companion");
        title.setTextSize(24);
        title.setPadding(0, 0, 0, 18);
        root.addView(title);
        TextView info = new TextView(this);
        info.setText("Allow display over other apps, then tap Start EMO. The companion can stay visible while you use other apps.");
        info.setTextSize(16);
        root.addView(info);
        Button start = new Button(this);
        start.setText("Start EMO overlay");
        root.addView(start);
        Button stop = new Button(this);
        stop.setText("Stop EMO overlay");
        root.addView(stop);
        start.setOnClickListener(v -> startEmo());
        stop.setOnClickListener(v -> stopService(new Intent(this, EmoOverlayService.class)));
        setContentView(root);
    }

    private void startEmo() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            Intent permission = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            startActivityForResult(permission, OVERLAY_REQUEST);
            return;
        }
        Intent service = new Intent(this, EmoOverlayService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(service);
        else startService(service);
        finish();
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == OVERLAY_REQUEST &&
                (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(this))) {
            startEmo();
        }
    }
}
