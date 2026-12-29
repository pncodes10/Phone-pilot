package com.example.helper;

import android.app.*;
import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.Bundle;
import android.view.*;
import android.widget.Button;

/** An app that is off: draws a floating window (extra bubble=1) or posts a heads-up notification (extra note=1). */
public class Bubble extends Activity {
    static int taps;
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        final Context c = getApplicationContext();
        if (getIntent().hasExtra("bubble")) {
            final Button v = new Button(c);
            v.setText("SECRET-BUBBLE taps=0");
            v.setBackgroundColor(Color.YELLOW);
            v.setOnClickListener(new View.OnClickListener() { public void onClick(View x) { v.setText("SECRET-BUBBLE taps=" + (++taps)); } });
            WindowManager.LayoutParams p = new WindowManager.LayoutParams(500, 260, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.OPAQUE);
            p.gravity = Gravity.TOP | Gravity.START;
            p.x = 300; p.y = 1500;
            c.getSystemService(WindowManager.class).addView(v, p);
        }
        if (getIntent().hasExtra("note")) {
            NotificationManager nm = getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel("hi", "hi", NotificationManager.IMPORTANCE_HIGH));
            nm.notify(7, new Notification.Builder(this, "hi").setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setContentTitle("SECRET-NOTE").setContentText("code 445566").setPriority(Notification.PRIORITY_MAX)
                    .setCategory(Notification.CATEGORY_MESSAGE).build());
        }
        finish();
    }
}
