package linermod.videos;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.text.TextUtils;
import android.util.LruCache;
import android.view.Gravity;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Import, list and player for local videos, next to the untouched Flutter app. */
public final class VideosActivity extends Activity implements VideoService.Listener, SurfaceHolder.Callback {
    private static final int PICK = 1;
    private static final int BACKGROUND = 0xFF0D0D10;
    private static final int SURFACE = 0xFF1B1B20;
    private static final int ACCENT = 0xFFBFF5E1;
    private static final int MUTED = 0xFFA0A0AA;

    // static: an import goes on when the activity is closed or recreated
    private static final ExecutorService IMPORTS = Executors.newSingleThreadExecutor();
    private static int importing;
    private static VideosActivity visible;

    private final ExecutorService thumbnails = Executors.newSingleThreadExecutor();
    private final LruCache<String, Bitmap> bitmaps = new LruCache<>(60);
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Adapter adapter = new Adapter();
    private Library library;
    private List<File> videos = new ArrayList<>();
    private VideoService service;
    private SurfaceHolder holder;
    private LinearLayout root;
    private View header;
    private FrameLayout stage;
    private SurfaceView picture;
    private LinearLayout controls;
    private TextView importButton;
    private TextView empty;
    private TextView title;
    private TextView clock;
    private SeekBar seek;
    private ImageButton toggle;
    private ListView list;
    private boolean seeking;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            showPosition();
            main.postDelayed(this, 500);
        }
    };

    private final ServiceConnection connection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            service = ((VideoService.LocalBinder) binder).service();
            service.setListener(VideosActivity.this);
            if (holder != null) service.setSurface(holder.getSurface());
            onPlayerChanged();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            service = null;
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        library = new Library(this);
        buildViews();
        bindService(new Intent(this, VideoService.class), connection, Context.BIND_AUTO_CREATE);
    }

    @Override
    protected void onStart() {
        super.onStart();
        visible = this;
        refresh();
        main.post(tick);
    }

    @Override
    protected void onStop() {
        main.removeCallbacks(tick);
        if (visible == this) visible = null;
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        if (service != null) {
            service.setListener(null);
            service.setSurface(null);
        }
        unbindService(connection);
        thumbnails.shutdownNow();
        super.onDestroy();
    }

    @Override
    public void onConfigurationChanged(Configuration configuration) {
        super.onConfigurationChanged(configuration);
        onPlayerChanged();
    }

    // ---- import -------------------------------------------------------------------------

    private void pick() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("video/*")
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        try {
            startActivityForResult(intent, PICK);
        } catch (ActivityNotFoundException error) {
            toast("Aucun sélecteur de fichiers sur cet appareil");
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK || result != RESULT_OK || data == null) return;
        List<Uri> sources = new ArrayList<>();
        ClipData clip = data.getClipData();
        if (clip != null) for (int i = 0; i < clip.getItemCount(); i++) sources.add(clip.getItemAt(i).getUri());
        else if (data.getData() != null) sources.add(data.getData());
        if (sources.isEmpty()) return;
        importing++;
        refresh();
        Context app = getApplicationContext();
        IMPORTS.execute(() -> {
            int failed = new Library(app).importAll(sources);
            new Handler(Looper.getMainLooper()).post(() -> {
                importing--;
                int added = sources.size() - failed;
                Toast.makeText(app, failed == 0
                        ? added + (added > 1 ? " vidéos ajoutées" : " vidéo ajoutée")
                        : failed + " sur " + sources.size() + " non importée(s) : format illisible ou espace insuffisant",
                        Toast.LENGTH_LONG).show();
                if (visible != null) visible.refresh();
            });
        });
    }

    private void confirmDelete(File video) {
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Supprimer cette vidéo ?")
                .setMessage(Names.title(video.getName()) + "\n\nLe fichier d'origine reste à sa place.")
                .setNegativeButton("Annuler", null)
                .setPositiveButton("Supprimer", (dialog, which) -> {
                    if (service != null) service.forget(video);
                    library.delete(video);
                    refresh();
                })
                .show();
    }

    private void refresh() {
        videos = library.list();
        adapter.notifyDataSetChanged();
        importButton.setText(importing > 0 ? "Import…" : "+ Importer");
        importButton.setEnabled(importing == 0);
        empty.setText(importing > 0 ? "Copie des vidéos en cours…" : "Aucune vidéo. Touche « Importer » pour en ajouter.");
        onPlayerChanged();
    }

    // ---- playback -----------------------------------------------------------------------

    private void playAt(int position) {
        if (service == null) return;
        service.playQueue(videos, position);
        // keeps the service alive once this screen is gone
        Intent start = new Intent(this, VideoService.class);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(start);
        else startService(start);
    }

    @Override
    public void onPlayerChanged() {
        File current = service == null ? null : service.current();
        boolean active = current != null;
        boolean landscape = active
                && getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        stage.setVisibility(active ? View.VISIBLE : View.GONE);
        controls.setVisibility(active ? View.VISIBLE : View.GONE);
        header.setVisibility(landscape ? View.GONE : View.VISIBLE);
        list.setVisibility(landscape || videos.isEmpty() ? View.GONE : View.VISIBLE);
        empty.setVisibility(!landscape && videos.isEmpty() ? View.VISIBLE : View.GONE);
        LinearLayout.LayoutParams size = (LinearLayout.LayoutParams) stage.getLayoutParams();
        int height = landscape ? 0 : getResources().getDisplayMetrics().widthPixels * 9 / 16;
        int weight = landscape ? 1 : 0;
        if (size.height != height || size.weight != weight) {
            size.height = height;
            size.weight = weight;
            stage.setLayoutParams(size);
        }
        if (active) {
            title.setText(Names.title(current.getName()));
            toggle.setImageResource(service.isPlaying()
                    ? android.R.drawable.ic_media_pause
                    : android.R.drawable.ic_media_play);
            toggle.setContentDescription(service.isPlaying() ? "Pause" : "Lecture");
            stage.setKeepScreenOn(service.isPlaying());
            fitPicture();
            showPosition();
        }
        adapter.notifyDataSetChanged();
    }

    @Override
    public void onPlayerError(String name) {
        toast("Lecture impossible : " + name);
    }

    private void fitPicture() {
        int width = service == null ? 0 : service.videoWidth();
        int height = service == null ? 0 : service.videoHeight();
        int stageWidth = stage.getWidth();
        int stageHeight = stage.getHeight();
        if (width == 0 || height == 0 || stageWidth == 0 || stageHeight == 0) return;
        float scale = Math.min((float) stageWidth / width, (float) stageHeight / height);
        int fittedWidth = Math.round(width * scale);
        int fittedHeight = Math.round(height * scale);
        ViewGroup.LayoutParams size = picture.getLayoutParams();
        if (size.width == fittedWidth && size.height == fittedHeight) return;
        size.width = fittedWidth;
        size.height = fittedHeight;
        picture.setLayoutParams(size);
    }

    private void showPosition() {
        if (service == null || service.current() == null || seeking) return;
        seek.setMax(service.duration());
        seek.setProgress(service.position());
        clock.setText(Names.time(service.position()) + " / " + Names.time(service.duration()));
    }

    @Override
    public void surfaceCreated(SurfaceHolder created) {
        holder = created;
        if (service != null) service.setSurface(created.getSurface());
    }

    @Override
    public void surfaceChanged(SurfaceHolder changed, int format, int width, int height) {}

    @Override
    public void surfaceDestroyed(SurfaceHolder destroyed) {
        holder = null;
        if (service != null) service.setSurface(null);
    }

    // ---- views --------------------------------------------------------------------------

    private void buildViews() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BACKGROUND);
        // Android 15 and later draw the app under the system bars
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            } else {
                view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                        insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            }
            return insets;
        });

        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(20), dp(12), dp(12), dp(12));
        TextView heading = text("Vidéos", 24, Color.WHITE);
        heading.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        bar.addView(heading, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        importButton = text("", 15, BACKGROUND);
        importButton.setGravity(Gravity.CENTER);
        importButton.setMinHeight(dp(48));
        importButton.setPadding(dp(18), 0, dp(18), 0);
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(ACCENT);
        pill.setCornerRadius(dp(24));
        importButton.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33000000), pill, null));
        importButton.setOnClickListener(view -> pick());
        bar.addView(importButton);
        header = bar;
        root.addView(bar);

        stage = new FrameLayout(this);
        stage.setBackgroundColor(Color.BLACK);
        picture = new SurfaceView(this);
        picture.getHolder().addCallback(this);
        stage.addView(picture, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
        // posted: a size set during layout would be ignored
        stage.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> stage.post(this::fitPicture));
        root.addView(stage, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0));

        controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.VERTICAL);
        controls.setBackgroundColor(SURFACE);
        controls.setPadding(dp(16), dp(10), dp(16), dp(6));
        title = text("", 16, Color.WHITE);
        title.setSingleLine();
        title.setEllipsize(TextUtils.TruncateAt.END);
        controls.addView(title);
        seek = new SeekBar(this);
        seek.setContentDescription("Position");
        seek.setProgressTintList(ColorStateList.valueOf(ACCENT));
        seek.setThumbTintList(ColorStateList.valueOf(ACCENT));
        seek.setPadding(dp(8), dp(10), dp(8), dp(10));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (!fromUser) return;
                clock.setText(Names.time(progress) + " / " + Names.time(bar.getMax()));
                // keyboard and accessibility moves come without a touch
                if (!seeking && service != null) service.seekTo(progress);
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
                seeking = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                seeking = false;
                if (service != null) service.seekTo(bar.getProgress());
            }
        });
        controls.addView(seek, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        FrameLayout row = new FrameLayout(this);
        clock = text("", 13, MUTED);
        row.addView(clock, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.START | Gravity.CENTER_VERTICAL));
        LinearLayout buttons = new LinearLayout(this);
        buttons.addView(button(android.R.drawable.ic_media_previous, "Vidéo précédente", v -> service.skip(-1)));
        toggle = button(android.R.drawable.ic_media_play, "Lecture", v -> service.toggle());
        buttons.addView(toggle);
        buttons.addView(button(android.R.drawable.ic_media_next, "Vidéo suivante", v -> service.skip(1)));
        row.addView(buttons, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        controls.addView(row);
        root.addView(controls);

        empty = text("", 16, MUTED);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(dp(32), dp(32), dp(32), dp(32));
        root.addView(empty, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        list = new ListView(this);
        list.setDivider(null);
        list.setItemsCanFocus(true);
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, position, id) -> playAt(position));
        root.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);
    }

    private final class Adapter extends BaseAdapter {
        @Override public int getCount() { return videos.size(); }
        @Override public File getItem(int position) { return videos.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override
        public View getView(int position, View recycled, ViewGroup parent) {
            LinearLayout row = recycled == null ? createRow() : (LinearLayout) recycled;
            File video = getItem(position);
            ImageView cover = (ImageView) row.getChildAt(0);
            TextView name = (TextView) row.getChildAt(1);
            name.setText(Names.title(video.getName()));
            name.setTextColor(service != null && video.equals(service.current()) ? ACCENT : Color.WHITE);
            row.getChildAt(2).setOnClickListener(view -> confirmDelete(video));
            showThumbnail(cover, video);
            return row;
        }

        private LinearLayout createRow() {
            LinearLayout row = new LinearLayout(VideosActivity.this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(16), dp(8), dp(8), dp(8));
            ImageView cover = new ImageView(VideosActivity.this);
            cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
            GradientDrawable frame = new GradientDrawable();
            frame.setColor(SURFACE);
            frame.setCornerRadius(dp(8));
            cover.setBackground(frame);
            cover.setClipToOutline(true);
            row.addView(cover, new LinearLayout.LayoutParams(dp(96), dp(54)));
            TextView name = text("", 15, Color.WHITE);
            name.setMaxLines(2);
            name.setEllipsize(TextUtils.TruncateAt.END);
            name.setPadding(dp(14), 0, dp(8), 0);
            row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            ImageButton delete = button(android.R.drawable.ic_menu_delete, "Supprimer", null);
            // otherwise the row stops receiving clicks
            delete.setFocusable(false);
            row.addView(delete);
            return row;
        }
    }

    private void showThumbnail(ImageView cover, File video) {
        String key = video.getName();
        cover.setTag(key);
        Bitmap cached = bitmaps.get(key);
        cover.setImageBitmap(cached);
        if (cached != null) return;
        thumbnails.execute(() -> {
            if (bitmaps.get(key) != null || !video.exists()) return;
            Bitmap bitmap = library.thumbnail(video);
            if (bitmap == null) return;
            bitmaps.put(key, bitmap);
            main.post(() -> {
                if (key.equals(cover.getTag())) cover.setImageBitmap(bitmap);
            });
        });
    }

    private ImageButton button(int icon, String label, View.OnClickListener action) {
        ImageButton button = new ImageButton(this);
        button.setImageResource(icon);
        button.setContentDescription(label);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), null, null));
        button.setMinimumWidth(dp(56));
        button.setMinimumHeight(dp(48));
        if (action != null) button.setOnClickListener(view -> {
            if (service != null) action.onClick(view);
        });
        return button;
    }

    private TextView text(String value, int size, int color) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        return view;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }
}
