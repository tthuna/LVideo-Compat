package linermod.videos;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.util.Log;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Imported videos: copies kept in the app's private folder, newest first. */
final class Library {
    static final String TAG = "LinerModVideos";
    private static final int THUMBNAIL_WIDTH = 480;

    private final ContentResolver resolver;
    private final File videos;
    private final File thumbnails;

    Library(Context context) {
        resolver = context.getContentResolver();
        videos = new File(context.getFilesDir(), "linermod/videos");
        thumbnails = new File(context.getFilesDir(), "linermod/thumbnails");
        videos.mkdirs();
        thumbnails.mkdirs();
    }

    List<File> list() {
        File[] files = videos.listFiles((dir, name) -> !name.endsWith(".part"));
        if (files == null) return new ArrayList<>();
        List<File> sorted = new ArrayList<>(Arrays.asList(files));
        Collections.sort(sorted, Collections.reverseOrder());
        return sorted;
    }

    /** Returns the number of files that could not be imported. Call from the import thread only. */
    int importAll(List<Uri> sources) {
        File[] leftovers = videos.listFiles((dir, name) -> name.endsWith(".part"));
        if (leftovers != null) for (File leftover : leftovers) leftover.delete();
        long now = System.currentTimeMillis();
        int failed = 0;
        for (int i = 0; i < sources.size(); i++) {
            File target = new File(videos, Names.stored(now, i, displayName(sources.get(i))));
            File part = new File(videos, now + "-" + i + ".part");
            try {
                copy(sources.get(i), part);
                if (!hasVideo(part) || !part.renameTo(target)) throw new IOException("not a readable video");
            } catch (IOException | RuntimeException error) {
                Log.w(TAG, "import failed", error);
                part.delete();
                failed++;
            }
        }
        return failed;
    }

    void delete(File video) {
        video.delete();
        thumbnailFile(video).delete();
    }

    Bitmap thumbnail(File video) {
        File cached = thumbnailFile(video);
        Bitmap bitmap = BitmapFactory.decodeFile(cached.getPath());
        if (bitmap != null) return bitmap;
        MediaMetadataRetriever reader = new MediaMetadataRetriever();
        try {
            reader.setDataSource(video.getPath());
            String duration = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            long ms = duration == null ? 0 : Long.parseLong(duration);
            Bitmap frame = reader.getFrameAtTime(ms * 250);
            if (frame == null) return null;
            int width = Math.min(THUMBNAIL_WIDTH, frame.getWidth());
            int height = Math.max(1, frame.getHeight() * width / frame.getWidth());
            bitmap = Bitmap.createScaledBitmap(frame, width, height, true);
            try (OutputStream out = new FileOutputStream(cached)) {
                bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out);
            }
            return bitmap;
        } catch (IOException | RuntimeException error) {
            Log.w(TAG, "no thumbnail", error);
            return bitmap;
        } finally {
            release(reader);
        }
    }

    private File thumbnailFile(File video) {
        return new File(thumbnails, video.getName() + ".jpg");
    }

    private static boolean hasVideo(File file) {
        MediaMetadataRetriever reader = new MediaMetadataRetriever();
        try {
            reader.setDataSource(file.getPath());
            return reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) != null;
        } finally {
            release(reader);
        }
    }

    private static void release(MediaMetadataRetriever reader) {
        try {
            reader.release();
        } catch (Exception ignored) {
            // release() declares IOException from API 29 on
        }
    }

    private void copy(Uri source, File target) throws IOException {
        try (InputStream in = resolver.openInputStream(source);
                OutputStream out = new FileOutputStream(target)) {
            if (in == null) throw new IOException("unreadable source");
            byte[] buffer = new byte[1 << 16];
            for (int read; (read = in.read(buffer)) != -1; ) out.write(buffer, 0, read);
        }
    }

    private String displayName(Uri source) {
        try (Cursor cursor = resolver.query(source, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) return cursor.getString(0);
        } catch (RuntimeException error) {
            Log.w(TAG, "no display name", error);
        }
        return null;
    }
}
