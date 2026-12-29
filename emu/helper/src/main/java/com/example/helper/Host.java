package com.example.helper;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.*;

/** The app under test: a plain field, a password field, a counter, a popup, a share button. */
public class Host extends Activity {
    int n;
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(40, 200, 40, 40);
        TextView t = new TextView(this);
        t.setText("HOST-READY " + getPackageName());
        l.addView(t);
        final Button c = new Button(this);
        c.setText("Count 0");
        c.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { c.setText("Count " + (++n)); } });
        l.addView(c);
        EditText plain = new EditText(this);
        plain.setHint("plain field");
        plain.setSingleLine();
        l.addView(plain);
        EditText pw = new EditText(this);
        pw.setHint("secret field");
        pw.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        pw.setText("hunter2secret");
        l.addView(pw);
        Button p = new Button(this);
        p.setText("Popup");
        p.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            new AlertDialog.Builder(Host.this).setMessage("Rate this app").setPositiveButton("Allow", null).setNegativeButton("Not now", null).show();
        } });
        l.addView(p);
        Button s = new Button(this);
        s.setText("Share it");
        s.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "x"), "CHOOSER-TITLE"));
        } });
        l.addView(s);
        Button u = new Button(this);
        u.setText("Other app");
        u.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            startActivity(new Intent(Intent.ACTION_DELETE, android.net.Uri.parse("package:com.example.newb")));
        } });
        l.addView(u);
        setContentView(l);
    }
}
