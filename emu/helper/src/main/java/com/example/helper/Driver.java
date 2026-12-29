package com.example.helper;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.*;
import android.graphics.Rect;
import android.os.Bundle;
import android.util.Base64;
import android.view.accessibility.*;
import org.json.JSONObject;

/** The person's eyes: lists every window's items without switching accessibility services off (unlike uiautomator dump). */
public class Driver extends Instrumentation {
    @Override public void onCreate(Bundle a) { super.onCreate(a); start(); }
    @Override public void onStart() {
        StringBuilder sb = new StringBuilder();
        try {
            UiAutomation ua = getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
            AccessibilityServiceInfo i = ua.getServiceInfo();
            i.flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS | AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
                    | AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS;
            ua.setServiceInfo(i);
            Thread.sleep(400);
            for (AccessibilityWindowInfo w : ua.getWindows()) {
                Rect r = new Rect();
                w.getBoundsInScreen(r);
                AccessibilityNodeInfo root = w.getRoot();
                line(sb, w.getType(), root == null ? "" : String.valueOf(root.getPackageName()), "WINDOW " + w.getTitle(), "", "", r);
                walk(sb, root, w.getType(), 0);
            }
        } catch (Throwable t) { sb.append("{\"t\":\"ERROR ").append(t.getClass().getSimpleName()).append("\"}\n"); }
        Bundle out = new Bundle();
        out.putString("out", Base64.encodeToString(sb.toString().getBytes(), Base64.NO_WRAP));
        finish(Activity.RESULT_OK, out);
    }
    static void line(StringBuilder sb, int type, String pkg, String t, String d, String id, Rect r) throws Exception {
        sb.append(new JSONObject().put("w", type).put("p", pkg).put("t", t).put("d", d).put("id", id)
                .put("b", new org.json.JSONArray(new int[]{r.left, r.top, r.right, r.bottom}))).append('\n');
    }
    static void walk(StringBuilder sb, AccessibilityNodeInfo n, int type, int depth) throws Exception {
        if (n == null || depth > 60) return;
        String t = n.getText() == null ? "" : n.getText().toString(), d = n.getContentDescription() == null ? "" : n.getContentDescription().toString();
        String id = n.getViewIdResourceName() == null ? "" : n.getViewIdResourceName();
        if (n.isVisibleToUser() && (!t.isEmpty() || !d.isEmpty() || n.isEditable())) {
            Rect r = new Rect();
            n.getBoundsInScreen(r);
            line(sb, type, String.valueOf(n.getPackageName()), t, d, id, r);
        }
        for (int i = 0; i < n.getChildCount(); i++) walk(sb, n.getChild(i), type, depth + 1);
    }
}
