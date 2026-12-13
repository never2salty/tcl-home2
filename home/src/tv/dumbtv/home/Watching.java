package tv.dumbtv.home;

import android.content.ComponentName;
import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.service.notification.NotificationListenerService;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Notices what other apps are playing, for {@link Watched}.
 *
 * Android hands the list of active media sessions only to an enabled notification listener, so
 * this is one. It reads no notifications at all. tcl.sh switches it on over adb with
 * {@code cmd notification allow_listener tv.dumbtv.home/tv.dumbtv.home.Watching}.
 */
public final class Watching extends NotificationListenerService {
    private final Map<MediaController.Callback, MediaController> watched = new HashMap<>();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private HandlerThread thread;
    private Handler work;
    private MediaSessionManager sessions;
    private final MediaSessionManager.OnActiveSessionsChangedListener changed = this::follow;

    @Override
    public void onListenerConnected() {
        thread = new HandlerThread("watching");
        thread.start();
        work = new Handler(thread.getLooper());
        sessions = (MediaSessionManager) getSystemService(MEDIA_SESSION_SERVICE);
        if (sessions == null) return;
        ComponentName me = new ComponentName(this, Watching.class);
        try {
            sessions.addOnActiveSessionsChangedListener(changed, me, ui);
            follow(sessions.getActiveSessions(me));
        } catch (SecurityException e) {
            // not allowed as a listener after all: the row just stays empty
        }
    }

    @Override
    public void onListenerDisconnected() {
        if (sessions != null) sessions.removeOnActiveSessionsChangedListener(changed);
        unfollowAll();
        if (thread != null) thread.quitSafely();
    }

    private void follow(List<MediaController> list) {
        unfollowAll();
        if (list == null) return;
        for (final MediaController mc : list) {
            MediaController.Callback cb = new MediaController.Callback() {
                @Override
                public void onPlaybackStateChanged(PlaybackState state) {
                    check(mc);
                }

                @Override
                public void onMetadataChanged(MediaMetadata metadata) {
                    check(mc);
                }
            };
            mc.registerCallback(cb, ui);
            watched.put(cb, mc);
            check(mc);
        }
    }

    private void unfollowAll() {
        for (Map.Entry<MediaController.Callback, MediaController> e : watched.entrySet()) {
            e.getValue().unregisterCallback(e.getKey());
        }
        watched.clear();
    }

    private void check(MediaController mc) {
        PlaybackState st = mc.getPlaybackState();
        MediaMetadata md = mc.getMetadata();
        if (st == null || md == null || st.getState() != PlaybackState.STATE_PLAYING || work == null) return;
        final String pkg = mc.getPackageName();
        // films and series only: no music apps, no songs a phone plays over Bluetooth
        if (Watched.audio(pkg)) return;
        CharSequence album = md.getText(MediaMetadata.METADATA_KEY_ALBUM);
        if (album != null && album.toString().trim().length() > 0) return;
        final String title = first(md, MediaMetadata.METADATA_KEY_DISPLAY_TITLE, MediaMetadata.METADATA_KEY_TITLE);
        final String sub = first(md, MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE,
                MediaMetadata.METADATA_KEY_ARTIST);
        Bitmap art = md.getBitmap(MediaMetadata.METADATA_KEY_ART);
        if (art == null) art = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (art == null) art = md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
        final Bitmap picture = art;
        final android.app.PendingIntent resume = mc.getSessionActivity();
        work.post(() -> {
            if (Watched.record(this, pkg, title, sub, picture, resume)) {
                ui.post(() -> {
                    Runnable r = Watched.onChange;
                    if (r != null) r.run();
                });
            }
        });
    }

    private static String first(MediaMetadata md, String... keys) {
        for (String k : keys) {
            CharSequence v = md.getText(k);
            if (v != null && v.toString().trim().length() > 0) return v.toString();
        }
        return "";
    }
}
