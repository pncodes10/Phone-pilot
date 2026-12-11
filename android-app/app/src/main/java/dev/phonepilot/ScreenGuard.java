package dev.phonepilot;

import android.view.accessibility.AccessibilityWindowInfo;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Which windows on the screen Phone Pilot may read, tap and put in a screenshot: pure rules, no Android services
 * (so they can be tested on a plain JVM). A window is judged by its app's package:
 *
 *   - the keyboard, the split-screen divider and Phone Pilot's own accessibility overlays (its status strip and cards)
 *     are neutral; another accessibility service's overlay is judged by its package like any other window;
 *   - everything else must be allowed by the Policy (an app switched on in Permissions, the system UI when
 *     Notifications and quick settings is on, Android's install dialogs when Installing apps is on, the home screen).
 *
 * Windows that are not allowed (a chat head, a floating video, a heads-up banner, a chooser) are left out of screen
 * listings, can't be matched by tap_text, are painted black in screenshots, and a tap that would land on one is refused.
 */
final class ScreenGuard {
    private ScreenGuard() { }

    /** Whether a window of this package may be read and acted on. Neutral windows never reach allowed(). */
    interface Policy {
        boolean allowed(String pkg);
        /** Phone Pilot's own package (its accessibility overlays are neutral; its other windows are never allowed). */
        boolean own(String pkg);
    }

    /** One window: its package ("" when Android gave no root), type, layer (higher is on top) and bounds in screen pixels. */
    static final class Win {
        final String pkg;
        final int type, layer, l, t, r, b;

        Win(String pkg, int type, int layer, int l, int t, int r, int b) {
            this.pkg = pkg == null ? "" : pkg;
            this.type = type;
            this.layer = layer;
            this.l = l;
            this.t = t;
            this.r = r;
            this.b = b;
        }

        boolean contains(int x, int y) { return x >= l && x < r && y >= t && y < b; }
    }

    /**
     * The keyboard, the split-screen divider, and accessibility overlays that are Phone Pilot's own (or whose package
     * Android doesn't give, as happens briefly for the strip while it is drawn). Overlays of other accessibility
     * services (an autofill bubble, a floating button) are not neutral: they need their app allowed.
     */
    static boolean neutral(String pkg, int type, Policy p) {
        if (type == AccessibilityWindowInfo.TYPE_INPUT_METHOD || type == AccessibilityWindowInfo.TYPE_SPLIT_SCREEN_DIVIDER)
            return true;
        if (type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) return pkg == null || pkg.isEmpty() || p.own(pkg);
        return false;
    }

    static boolean windowAllowed(String pkg, int type, Policy p) {
        if (neutral(pkg, type, p)) return true;
        return pkg != null && !pkg.isEmpty() && p.allowed(pkg);
    }

    /** Bounds {l, t, r, b} of every window that must be painted over in a screenshot. */
    static List<int[]> hiddenRects(List<Win> wins, Policy p) {
        List<int[]> out = new ArrayList<>();
        for (Win w : wins) {
            if (windowAllowed(w.pkg, w.type, p) || w.r <= w.l || w.b <= w.t) continue;
            out.add(new int[] { w.l, w.t, w.r, w.b });
        }
        return out;
    }

    /**
     * The package of the window a touch at (x, y) would land on, when that window is not allowed; otherwise null.
     * Neutral windows (keyboard, Phone Pilot's strip, divider) and the system UI's bars are looked through: system gestures at the
     * edges are judged by the Notifications and quick settings rules instead.
     */
    static String blockedAt(List<Win> wins, Policy p, int x, int y) {
        Win top = null;
        for (Win w : wins) {
            if (neutral(w.pkg, w.type, p) || w.pkg.equals("com.android.systemui") || !w.contains(x, y)) continue;
            if (top == null || w.layer > top.layer) top = w;
        }
        if (top == null || windowAllowed(top.pkg, top.type, p)) return null;
        return top.pkg.isEmpty() ? "an unknown window" : top.pkg;
    }

    /** A window class or title that names Android's Recents / Overview screen. */
    static boolean looksLikeRecents(CharSequence name) {
        if (name == null) return false;
        String s = name.toString().toLowerCase(Locale.ROOT);
        return s.contains("recents") || s.contains("overview");
    }
}
