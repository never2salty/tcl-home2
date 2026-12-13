package tv.dumbtv.home;

import android.app.PendingIntent;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The last few things watched, for the "Zuletzt geschaut" row above the apps.
 *
 * {@link Watching} reports whatever an app plays through a media session (title, subtitle,
 * artwork). Only the newest {@link #MAX} distinct titles are kept, in private preferences, with
 * their artwork as small JPEGs in the app's files. Apps that publish no media session (or no
 * title) never show up here: there is nothing for the launcher to read from them.
 */
final class Watched {
    static final int MAX = 3;
    private static final String PREFS = "watched";
    private static final String KEY = "list";

    /** The player screens of sessions seen in this process, to jump back right into them. */
    private static final Map<String, PendingIntent> RESUME = new HashMap<>();
    /** Called on the UI thread whenever the list changes. */
    static Runnable onChange;

    static final class Entry {
        final String pkg, title, sub, art;
        final long at;

        Entry(String pkg, String title, String sub, String art, long at) {
            this.pkg = pkg;
            this.title = title;
            this.sub = sub;
            this.art = art;
            this.at = at;
        }

        String key() {
            return pkg + "\n" + title;
        }
    }

    private Watched() {}

    static synchronized List<Entry> list(Context c) {
        List<Entry> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString(KEY, "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                out.add(new Entry(o.optString("pkg"), o.optString("title"), o.optString("sub"),
                        o.optString("art"), o.optLong("at")));
            }
        } catch (JSONException e) {
            // a broken list starts over
        }
        return out;
    }

    /** Puts {@code title} first; the art is written only when it is new. Call off the UI thread. */
    static synchronized boolean record(Context c, String pkg, String title, String sub, Bitmap art,
            PendingIntent resume) {
        if (title == null || title.trim().isEmpty() || c.getPackageName().equals(pkg)) return false;
        title = title.trim();
        sub = sub == null ? "" : sub.trim();
        if (resume != null) RESUME.put(pkg + "\n" + title, resume);
        List<Entry> now = list(c);
        Entry old = null;
        for (Entry e : now) if (e.pkg.equals(pkg) && e.title.equals(title)) old = e;
        if (old != null && now.indexOf(old) == 0 && old.sub.equals(sub) && (art == null || !old.art.isEmpty())) {
            return false;
        }
        String file = old != null ? old.art : "";
        if (art != null) file = save(c, pkg + "\n" + title, art, file);
        now.remove(old);
        now.add(0, new Entry(pkg, title, sub, file, System.currentTimeMillis()));
        while (now.size() > MAX) {
            Entry gone = now.remove(now.size() - 1);
            if (!gone.art.isEmpty()) new File(gone.art).delete();
        }
        store(c, now);
        return true;
    }

    static synchronized void remove(Context c, Entry gone) {
        List<Entry> now = list(c);
        for (int i = now.size() - 1; i >= 0; i--) {
            if (now.get(i).key().equals(gone.key())) {
                if (!now.get(i).art.isEmpty()) new File(now.get(i).art).delete();
                now.remove(i);
            }
        }
        store(c, now);
    }

    static synchronized PendingIntent resume(Entry e) {
        return RESUME.get(e.key());
    }

    private static void store(Context c, List<Entry> list) {
        JSONArray a = new JSONArray();
        try {
            for (Entry e : list) {
                a.put(new JSONObject().put("pkg", e.pkg).put("title", e.title).put("sub", e.sub)
                        .put("art", e.art).put("at", e.at));
            }
        } catch (JSONException e) {
            return;
        }
        prefs(c).edit().putString(KEY, a.toString()).apply();
    }

    /** Writes a 640 px wide JPEG of {@code art}; returns its path, or {@code keep} on failure. */
    private static String save(Context c, String key, Bitmap art, String keep) {
        File dir = new File(c.getFilesDir(), "watched");
        if (!dir.isDirectory() && !dir.mkdirs()) return keep;
        File f = new File(dir, Integer.toHexString(key.hashCode()) + "-" + System.currentTimeMillis() + ".jpg");
        try {
            Bitmap small = art;
            if (art.getWidth() > 640) {
                small = Bitmap.createScaledBitmap(art, 640,
                        Math.max(1, Math.round(art.getHeight() * 640f / art.getWidth())), true);
            }
            try (FileOutputStream out = new FileOutputStream(f)) {
                small.compress(Bitmap.CompressFormat.JPEG, 85, out);
            }
            if (small != art) small.recycle();
            if (keep != null && !keep.isEmpty()) new File(keep).delete();
            return f.getPath();
        } catch (IOException | RuntimeException e) {
            f.delete();
            return keep;
        }
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
