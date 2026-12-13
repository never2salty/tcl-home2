package tv.dumbtv.home;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Outline;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executor;

/**
 * "Zuletzt geschaut": up to three wide cards above the apps, one per title that {@link Watching}
 * saw playing. OK opens the player screen again while the app still has it, otherwise the app;
 * holding OK removes the card. Hidden while empty or with Options › Zuletzt geschaut › Aus.
 */
final class WatchRow {
    private static final int CARD_W = 300, CARD_H = 169;

    final TextView title;
    final LinearLayout strip;
    private final Activity a;
    private final Executor io;
    private final android.os.Handler ui;
    private int generation;

    WatchRow(Activity a, LinearLayout parent, Executor io, android.os.Handler ui) {
        this.a = a;
        this.io = io;
        this.ui = ui;
        int edge = dp(56);
        title = Ui.text(a, 12, Ui.FAINT, Ui.MEDIUM);
        title.setText("ZULETZT GESCHAUT");
        title.setLetterSpacing(0.14f);
        title.setPadding(edge, dp(4), edge, dp(2));
        strip = new LinearLayout(a);
        strip.setClipChildren(false);
        strip.setClipToPadding(false);
        strip.setPadding(edge, dp(12), edge, dp(10));
        parent.addView(title, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        parent.addView(strip, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        show(false);
    }

    boolean visible() {
        return strip.getVisibility() == View.VISIBLE && strip.getChildCount() > 0;
    }

    /** Reloads the cards from {@link Watched}; {@code on} follows the option. */
    void refresh(boolean on) {
        int gen = ++generation;
        if (!on) {
            strip.removeAllViews();
            show(false);
            return;
        }
        io.execute(() -> {
            List<Watched.Entry> list = Watched.list(a);
            Bitmap[] art = new Bitmap[list.size()];
            Drawable[] icon = new Drawable[list.size()];
            CharSequence[] app = new CharSequence[list.size()];
            PackageManager pm = a.getPackageManager();
            for (int i = 0; i < list.size(); i++) {
                Watched.Entry e = list.get(i);
                if (!e.art.isEmpty()) art[i] = Ui.decodeFit(new File(e.art), dp(CARD_W), dp(CARD_H));
                try {
                    app[i] = pm.getApplicationLabel(pm.getApplicationInfo(e.pkg, 0));
                    if (art[i] == null) {
                        icon[i] = pm.getApplicationBanner(e.pkg);
                        if (icon[i] == null) icon[i] = pm.getApplicationIcon(e.pkg);
                    }
                } catch (PackageManager.NameNotFoundException ex) {
                    app[i] = null; // uninstalled since: dropped below
                }
            }
            ui.post(() -> {
                if (gen != generation || a.isDestroyed()) return;
                boolean hadFocus = strip.findFocus() != null;
                int focusAt = hadFocus ? strip.indexOfChild(strip.findFocus()) : -1;
                strip.removeAllViews();
                for (int i = 0; i < list.size(); i++) {
                    if (app[i] == null) continue;
                    strip.addView(card(list.get(i), art[i], icon[i], app[i]));
                }
                show(strip.getChildCount() > 0);
                if (hadFocus && strip.getChildCount() > 0) {
                    strip.getChildAt(Math.max(0, Math.min(focusAt, strip.getChildCount() - 1))).requestFocus();
                }
            });
        });
    }

    private void show(boolean on) {
        title.setVisibility(on ? View.VISIBLE : View.GONE);
        strip.setVisibility(on ? View.VISIBLE : View.GONE);
    }

    private View card(Watched.Entry e, Bitmap art, Drawable icon, CharSequence app) {
        final float radius = dp(14);
        FrameLayout card = new FrameLayout(a);
        card.setFocusable(true);
        card.setClickable(true);
        card.setClipToOutline(true);
        card.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius);
            }
        });
        card.setBackground(Ui.round(0xFF1C2028, radius));

        ImageView pic = new ImageView(a);
        if (art != null) {
            pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
            pic.setImageBitmap(art);
        } else {
            pic.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int pad = dp(30);
            pic.setPadding(pad, pad / 2, pad, pad + dp(18));
            pic.setImageDrawable(icon);
        }
        card.addView(pic, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        View fade = new View(a);
        fade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {0x00000000, 0x33000000, 0xD9000000}));
        card.addView(fade, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout text = new LinearLayout(a);
        text.setOrientation(LinearLayout.VERTICAL);
        text.setPadding(dp(14), 0, dp(14), dp(11));
        TextView name = Ui.text(a, 15, Ui.TEXT, Ui.MEDIUM);
        name.setText(e.title);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        TextView from = Ui.text(a, 11, 0xB3FFFFFF, Ui.MEDIUM);
        String line = app.toString().toUpperCase(Locale.GERMAN);
        if (!e.sub.isEmpty()) line += "  ·  " + e.sub;
        from.setText(line);
        from.setSingleLine(true);
        from.setEllipsize(TextUtils.TruncateAt.END);
        from.setPadding(0, dp(4), 0, 0);
        text.addView(name);
        text.addView(from);
        card.addView(text, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));

        View rim = new View(a);
        GradientDrawable ring = new GradientDrawable();
        ring.setCornerRadius(radius);
        ring.setStroke(dp(2), 0xE6FFFFFF);
        rim.setBackground(ring);
        rim.setVisibility(View.INVISIBLE);
        card.addView(rim, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        card.setOnFocusChangeListener((v, has) -> {
            v.animate().scaleX(has ? 1.07f : 1f).scaleY(has ? 1.07f : 1f)
                    .translationZ(has ? dp(10) : 0).setDuration(140).start();
            rim.setVisibility(has ? View.VISIBLE : View.INVISIBLE);
        });
        card.setOnClickListener(v -> open(e));
        card.setOnLongClickListener(v -> {
            io.execute(() -> {
                Watched.remove(a, e);
                ui.post(() -> refresh(true));
            });
            Toast.makeText(a, "Aus „Zuletzt geschaut“ entfernt", Toast.LENGTH_SHORT).show();
            return true;
        });

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(CARD_W), dp(CARD_H));
        lp.rightMargin = dp(22);
        card.setLayoutParams(lp);
        return card;
    }

    /** The player screen while the app's session still exists, otherwise the app itself. */
    private void open(Watched.Entry e) {
        PendingIntent back = Watched.resume(e);
        if (back != null) {
            try {
                back.send();
                return;
            } catch (PendingIntent.CanceledException ex) {
                // the session is gone: open the app instead
            }
        }
        PackageManager pm = a.getPackageManager();
        Intent i = pm.getLeanbackLaunchIntentForPackage(e.pkg);
        if (i == null) i = pm.getLaunchIntentForPackage(e.pkg);
        if (i == null) {
            Toast.makeText(a, "Lässt sich nicht öffnen", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            a.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED));
            Recent.opened(a, e.pkg);
        } catch (ActivityNotFoundException | SecurityException ex) {
            Toast.makeText(a, "Lässt sich nicht öffnen", Toast.LENGTH_SHORT).show();
        }
    }

    private int dp(float v) {
        return Ui.dp(a, v);
    }
}
