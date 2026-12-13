package tv.dumbtv.home;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;

/**
 * Waste collection days from {@code muell.txt} in the app's media folder
 * (/sdcard/Android/media/tv.dumbtv.home), one line per pickup:
 *
 * <pre>
 * 2026-12-16 M
 * 2026-12-17 P
 * </pre>
 *
 * M = Restmüll, B = Biotonne, W = Gelbe Tonne (Wertstoff), P = Papiertonne. Lines starting with
 * # are ignored. The file is per household, so it is pushed with adb, never part of the repo:
 * {@code adb push muell.txt /sdcard/Android/media/tv.dumbtv.home/muell.txt}.
 */
final class Muell {
    static final String FILE = "muell.txt";
    /** From this many days ahead the reminder is shown on the home screen too. */
    static final int AHEAD = 3;

    /** The next pickup: in how many days, the weekday and what goes out. */
    static final class Next {
        final int days;
        final Calendar day;
        final String bins;

        Next(int days, Calendar day, String bins) {
            this.days = days;
            this.day = day;
            this.bins = bins;
        }

        /** "Morgen: Biotonne – heute Abend rausstellen", or null when not within {@link #AHEAD}. */
        String reminder() {
            if (days > AHEAD) return null;
            if (days == 0) return "Heute Müllabfuhr: " + bins;
            if (days == 1) return "Morgen: " + bins + " – heute Abend rausstellen";
            return weekday() + " (in " + days + " Tagen): " + bins;
        }

        /** Always something, for the lock screen: the reminder, or the next date. */
        String line() {
            String r = reminder();
            if (r != null) return r;
            return "Nächste Müllabfuhr: " + weekday().substring(0, 2) + ". "
                    + day.get(Calendar.DAY_OF_MONTH) + "." + (day.get(Calendar.MONTH) + 1) + ".  " + bins;
        }

        boolean soon() {
            return days <= 1;
        }

        private String weekday() {
            return day.getDisplayName(Calendar.DAY_OF_WEEK, Calendar.LONG, Locale.GERMAN);
        }
    }

    private static long readAt = -1;
    private static TreeMap<String, String> days = new TreeMap<>();

    private Muell() {}

    /** The next pickup from today on, or null without a file or without future dates. */
    static synchronized Next next(Context c) {
        File f = file(c);
        if (f == null || !f.isFile()) return null;
        long at = f.lastModified() * 31 + f.length();
        if (at != readAt) {
            days = parse(f);
            readAt = at;
        }
        Calendar today = Calendar.getInstance();
        String key = key(today);
        java.util.Map.Entry<String, String> e = days.ceilingEntry(key);
        if (e == null) return null;
        Calendar day = Calendar.getInstance();
        String[] p = e.getKey().split("-");
        day.clear();
        day.set(Integer.parseInt(p[0]), Integer.parseInt(p[1]) - 1, Integer.parseInt(p[2]));
        Calendar start = Calendar.getInstance();
        start.clear();
        start.set(today.get(Calendar.YEAR), today.get(Calendar.MONTH), today.get(Calendar.DAY_OF_MONTH));
        int diff = (int) Math.round((day.getTimeInMillis() - start.getTimeInMillis()) / 86_400_000.0);
        return new Next(diff, day, e.getValue());
    }

    private static File file(Context c) {
        File[] media = c.getExternalMediaDirs();
        if (media == null || media.length == 0 || media[0] == null) return null;
        return new File(media[0], FILE);
    }

    private static String key(Calendar d) {
        return String.format(Locale.ROOT, "%04d-%02d-%02d", d.get(Calendar.YEAR),
                d.get(Calendar.MONTH) + 1, d.get(Calendar.DAY_OF_MONTH));
    }

    private static TreeMap<String, String> parse(File f) {
        TreeMap<String, List<String>> raw = new TreeMap<>();
        try (BufferedReader r = new BufferedReader(
                new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
            for (String line; (line = r.readLine()) != null; ) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                String[] p = line.split("\\s+");
                if (p.length < 2 || !p[0].matches("\\d{4}-\\d{2}-\\d{2}")) continue;
                String name = name(p[1]);
                if (name == null) continue;
                List<String> l = raw.get(p[0]);
                if (l == null) raw.put(p[0], l = new ArrayList<>());
                if (!l.contains(name)) l.add(name);
            }
        } catch (IOException e) {
            return new TreeMap<>();
        }
        TreeMap<String, String> out = new TreeMap<>();
        for (java.util.Map.Entry<String, List<String>> e : raw.entrySet()) {
            out.put(e.getKey(), android.text.TextUtils.join(" + ", e.getValue()));
        }
        return out;
    }

    private static String name(String code) {
        switch (code.toUpperCase(Locale.ROOT).charAt(0)) {
            case 'M': return "Restmüll";
            case 'B': return "Biotonne";
            case 'W': return "Gelbe Tonne";
            case 'P': return "Papiertonne";
            default: return null;
        }
    }
}
