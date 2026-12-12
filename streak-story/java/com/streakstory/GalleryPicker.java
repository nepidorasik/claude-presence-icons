package com.streakstory;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.DialogInterface;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.util.LruCache;
import android.util.Size;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * A grid of the newest gallery photos to pick an avatar from.
 *
 * The system photo picker answers through onActivityResult, which only TikTok's own activity
 * gets, and a plugin cannot declare an activity of its own. So the plugin reads the gallery
 * itself, with the photo permission TikTok already asks for to upload videos.
 */
final class GalleryPicker {
    interface Picked {
        void picked(Bitmap square);
    }

    private static final int MAX_PHOTOS = 240;

    static void open(final Activity a, final Host host, final Picked picked) {
        String[] needed = permissions();
        if (!granted(a, needed)) {
            if (Build.VERSION.SDK_INT >= 23) a.requestPermissions(needed, 0x5371);
            Toast.makeText(a, T.ALLOW_PHOTOS, Toast.LENGTH_LONG).show();
            return;
        }
        host.away("gallery", new Runnable() {
            @Override public void run() {
                final List<Uri> photos = newest(a.getContentResolver());
                host.onMain(new Runnable() {
                    @Override public void run() {
                        if (a.isFinishing()) return;
                        if (photos.isEmpty()) {
                            Toast.makeText(a, T.NO_PHOTOS, Toast.LENGTH_LONG).show();
                        } else {
                            show(a, host, photos, picked);
                        }
                    }
                });
            }
        });
    }

    private static String[] permissions() {
        if (Build.VERSION.SDK_INT >= 34) {
            return new String[]{"android.permission.READ_MEDIA_IMAGES", "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"};
        }
        if (Build.VERSION.SDK_INT >= 33) return new String[]{"android.permission.READ_MEDIA_IMAGES"};
        return new String[]{"android.permission.READ_EXTERNAL_STORAGE"};
    }

    /** Any one of them is enough: Android 14 may grant only the photos the user selected. */
    private static boolean granted(Activity a, String[] permissions) {
        if (Build.VERSION.SDK_INT < 23) return true;
        for (String p : permissions) {
            if (a.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED) return true;
        }
        return false;
    }

    private static List<Uri> newest(ContentResolver cr) {
        List<Uri> out = new ArrayList<Uri>();
        Cursor c = cr.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                new String[]{MediaStore.Images.Media._ID}, null, null,
                MediaStore.Images.Media.DATE_ADDED + " DESC");
        if (c == null) return out;
        try {
            while (c.moveToNext() && out.size() < MAX_PHOTOS) {
                out.add(ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, c.getLong(0)));
            }
        } finally {
            c.close();
        }
        return out;
    }

    private static void show(final Activity a, final Host host, final List<Uri> photos, final Picked picked) {
        final float dp = a.getResources().getDisplayMetrics().density;
        final int cell = (int) (110 * dp);
        final ExecutorService loader = Executors.newFixedThreadPool(2);
        final LruCache<Uri, Bitmap> cache = new LruCache<Uri, Bitmap>(90);

        GridView grid = new GridView(a);
        grid.setNumColumns(3);
        grid.setHorizontalSpacing((int) (3 * dp));
        grid.setVerticalSpacing((int) (3 * dp));
        grid.setPadding((int) (8 * dp), (int) (8 * dp), (int) (8 * dp), (int) (8 * dp));
        grid.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return photos.size(); }
            @Override public Object getItem(int i) { return photos.get(i); }
            @Override public long getItemId(int i) { return i; }

            @Override public View getView(int i, View reuse, ViewGroup parent) {
                final ImageView v = reuse instanceof ImageView ? (ImageView) reuse : new ImageView(a);
                v.setLayoutParams(new GridView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, cell));
                v.setScaleType(ImageView.ScaleType.CENTER_CROP);
                v.setBackgroundColor(0x22888888);
                final Uri uri = photos.get(i);
                v.setTag(uri);
                Bitmap ready = cache.get(uri);
                v.setImageBitmap(ready);
                if (ready == null) {
                    loader.execute(new Runnable() {
                        @Override public void run() {
                            final Bitmap thumb = thumbnail(a.getContentResolver(), uri, cell);
                            if (thumb == null) return;
                            host.onMain(new Runnable() {
                                @Override public void run() {
                                    cache.put(uri, thumb);
                                    if (uri.equals(v.getTag())) v.setImageBitmap(thumb);
                                }
                            });
                        }
                    });
                }
                return v;
            }
        });

        final AlertDialog dialog = new AlertDialog.Builder(a, Composer.dialogTheme(a))
                .setTitle(T.FROM_GALLERY)
                .setView(grid)
                .setNegativeButton(T.CLOSE, null)
                .create();
        dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override public void onDismiss(DialogInterface d) {
                loader.shutdownNow();
            }
        });
        grid.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> parent, View view, int i, long id) {
                final Uri uri = photos.get(i);
                dialog.dismiss();
                host.away("avatar", new Runnable() {
                    @Override public void run() {
                        try {
                            final Bitmap square = Media.loadSquare(a, uri, 720);
                            host.onMain(new Runnable() {
                                @Override public void run() {
                                    picked.picked(square);
                                }
                            });
                        } catch (Exception e) {
                            host.log("avatar: " + e);
                            host.toast(T.FAILED);
                        }
                    }
                });
            }
        });
        dialog.show();
    }

    @SuppressWarnings("deprecation")
    private static Bitmap thumbnail(ContentResolver cr, Uri uri, int size) {
        try {
            if (Build.VERSION.SDK_INT >= 29) return cr.loadThumbnail(uri, new Size(size, size), null);
            return MediaStore.Images.Thumbnails.getThumbnail(cr, ContentUris.parseId(uri),
                    MediaStore.Images.Thumbnails.MINI_KIND, null);
        } catch (Exception e) {
            return null;
        }
    }

    private GalleryPicker() {}
}
