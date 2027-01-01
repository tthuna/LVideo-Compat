package linermod.videos;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.drawable.Icon;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.MediaPlayer;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Binder;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.util.Log;
import android.view.Surface;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Plays the queue, with or without the screen: the activity only lends its surface. */
public final class VideoService extends Service {
    private static final String CHANNEL = "linermod_videos";
    // far from the ids used by Liner's own player notification
    private static final int NOTIFICATION_ID = 730214;
    private static final String TOGGLE = "linermod.TOGGLE";
    private static final String NEXT = "linermod.NEXT";
    private static final String PREVIOUS = "linermod.PREVIOUS";
    private static final String STOP = "linermod.STOP";

    interface Listener {
        void onPlayerChanged();
        void onPlayerError(String title);
    }

    final class LocalBinder extends Binder {
        VideoService service() {
            return VideoService.this;
        }
    }

    private final IBinder binder = new LocalBinder();
    private Library library;
    private AudioManager audio;
    private MediaSession session;
    private MediaPlayer player;
    private Surface surface;
    private Listener listener;
    private List<File> queue = new ArrayList<>();
    private int index = -1;
    private boolean prepared;
    private boolean playWhenReady;
    private boolean resumeOnFocus;
    private Bitmap artwork;

    private final AudioManager.OnAudioFocusChangeListener focus = change -> {
        if (change == AudioManager.AUDIOFOCUS_GAIN) {
            if (resumeOnFocus) play();
        } else if (change != AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
            boolean resume = change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT && playWhenReady;
            pause();
            resumeOnFocus = resume;
        }
    };

    private final BroadcastReceiver unplugged = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            pause();
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        library = new Library(this);
        audio = getSystemService(AudioManager.class);
        session = new MediaSession(this, "LinerModVideos");
        session.setSessionActivity(openActivity());
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { play(); }
            @Override public void onPause() { pause(); }
            @Override public void onSkipToNext() { skip(1); }
            @Override public void onSkipToPrevious() { skip(-1); }
            @Override public void onSeekTo(long position) { seekTo((int) position); }
            @Override public void onStop() { stop(); }
        });
        // a system broadcast: no exported flag needed
        registerReceiver(unplugged, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager.class).createNotificationChannel(
                    new NotificationChannel(CHANNEL, "Lecture des vidéos", NotificationManager.IMPORTANCE_LOW));
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // every start may come from startForegroundService, which requires this call
        showNotification();
        String action = intent == null ? null : intent.getAction();
        if (TOGGLE.equals(action)) toggle();
        else if (NEXT.equals(action)) skip(1);
        else if (PREVIOUS.equals(action)) skip(-1);
        else if (STOP.equals(action)) stop();
        if (current() == null) stop();
        return START_NOT_STICKY;
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        if (!playWhenReady) stop();
    }

    @Override
    public void onDestroy() {
        releasePlayer();
        audio.abandonAudioFocus(focus);
        unregisterReceiver(unplugged);
        session.release();
        super.onDestroy();
    }

    void setListener(Listener listener) {
        this.listener = listener;
    }

    void setSurface(Surface surface) {
        this.surface = surface;
        if (player != null) player.setSurface(surface);
    }

    File current() {
        return index >= 0 && index < queue.size() ? queue.get(index) : null;
    }

    boolean isPlaying() {
        return playWhenReady;
    }

    int position() {
        return prepared ? player.getCurrentPosition() : 0;
    }

    int duration() {
        return prepared ? Math.max(0, player.getDuration()) : 0;
    }

    int videoWidth() {
        return prepared ? player.getVideoWidth() : 0;
    }

    int videoHeight() {
        return prepared ? player.getVideoHeight() : 0;
    }

    void playQueue(List<File> files, int start) {
        queue = new ArrayList<>(files);
        open(start);
    }

    /** Takes a deleted file out of the queue, stopping it first if it is the one playing. */
    void forget(File file) {
        int removed = queue.indexOf(file);
        if (removed < 0) return;
        if (removed == index) stop();
        else {
            queue.remove(removed);
            if (removed < index) index--;
        }
    }

    void toggle() {
        if (playWhenReady) pause();
        else play();
    }

    void skip(int step) {
        int target = index + step;
        if (step < 0 && position() > 3000 || target < 0) seekTo(0);
        else if (target < queue.size()) open(target);
    }

    void seekTo(int position) {
        if (!prepared) return;
        player.seekTo(position);
        changed();
    }

    private void open(int target) {
        releasePlayer();
        index = target;
        File file = current();
        if (file == null) return;
        artwork = library.thumbnail(file);
        player = new MediaPlayer();
        player.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK);
        player.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                .build());
        player.setSurface(surface);
        player.setOnPreparedListener(ready -> {
            prepared = true;
            if (playWhenReady) ready.start();
            changed();
        });
        player.setOnVideoSizeChangedListener((source, width, height) -> changed());
        player.setOnSeekCompleteListener(source -> changed());
        player.setOnCompletionListener(source -> {
            if (index + 1 < queue.size()) open(index + 1);
            else {
                pause();
                seekTo(0);
            }
        });
        player.setOnErrorListener((source, what, extra) -> {
            Log.w(Library.TAG, "playback error " + what + "/" + extra);
            fail(file);
            return true;
        });
        try {
            player.setDataSource(file.getPath());
            player.prepareAsync();
            play();
        } catch (IOException | RuntimeException error) {
            Log.w(Library.TAG, "cannot open video", error);
            fail(file);
        }
    }

    private void fail(File file) {
        releasePlayer();
        playWhenReady = false;
        changed();
        if (listener != null) listener.onPlayerError(Names.title(file.getName()));
    }

    private void play() {
        File file = current();
        if (file == null) return;
        if (player == null) {
            open(index);
            return;
        }
        resumeOnFocus = false;
        int granted = audio.requestAudioFocus(focus, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
        playWhenReady = granted == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        if (playWhenReady && prepared) player.start();
        session.setActive(true);
        changed();
    }

    private void pause() {
        resumeOnFocus = false;
        playWhenReady = false;
        if (prepared && player.isPlaying()) player.pause();
        changed();
    }

    private void stop() {
        releasePlayer();
        playWhenReady = false;
        resumeOnFocus = false;
        index = -1;
        queue.clear();
        audio.abandonAudioFocus(focus);
        session.setActive(false);
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
        if (listener != null) listener.onPlayerChanged();
    }

    private void releasePlayer() {
        prepared = false;
        if (player != null) player.release();
        player = null;
    }

    private void changed() {
        File file = current();
        if (file != null) {
            MediaMetadata.Builder metadata = new MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, Names.title(file.getName()))
                    .putLong(MediaMetadata.METADATA_KEY_DURATION, duration());
            if (artwork != null) metadata.putBitmap(MediaMetadata.METADATA_KEY_ART, artwork);
            session.setMetadata(metadata.build());
            session.setPlaybackState(new PlaybackState.Builder()
                    .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE
                            | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_SEEK_TO
                            | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS
                            | PlaybackState.ACTION_STOP)
                    .setState(playWhenReady ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED,
                            position(), 1f)
                    .build());
            getSystemService(NotificationManager.class).notify(NOTIFICATION_ID, notification());
        }
        if (listener != null) listener.onPlayerChanged();
    }

    private void showNotification() {
        if (Build.VERSION.SDK_INT >= 29)
            startForeground(NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        else startForeground(NOTIFICATION_ID, notification());
    }

    private Notification notification() {
        File file = current();
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL)
                : new Notification.Builder(this);
        return builder
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle(file == null ? "Vidéos" : Names.title(file.getName()))
                .setLargeIcon(artwork)
                .setContentIntent(openActivity())
                .setDeleteIntent(command(STOP))
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setShowWhen(false)
                .addAction(action(android.R.drawable.ic_media_previous, "Précédente", PREVIOUS))
                .addAction(playWhenReady
                        ? action(android.R.drawable.ic_media_pause, "Pause", TOGGLE)
                        : action(android.R.drawable.ic_media_play, "Lecture", TOGGLE))
                .addAction(action(android.R.drawable.ic_media_next, "Suivante", NEXT))
                .setStyle(new Notification.MediaStyle()
                        .setMediaSession(session.getSessionToken())
                        .setShowActionsInCompactView(0, 1, 2))
                .build();
    }

    private Notification.Action action(int icon, String label, String command) {
        return new Notification.Action.Builder(Icon.createWithResource(this, icon), label, command(command)).build();
    }

    private PendingIntent command(String action) {
        return PendingIntent.getService(this, 0, new Intent(this, VideoService.class).setAction(action),
                PendingIntent.FLAG_IMMUTABLE);
    }

    private PendingIntent openActivity() {
        return PendingIntent.getActivity(this, 0, new Intent(this, VideosActivity.class), PendingIntent.FLAG_IMMUTABLE);
    }
}
