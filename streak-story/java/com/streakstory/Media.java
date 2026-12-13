package com.streakstory;

import android.app.Activity;
import android.content.ClipData;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ImageDecoder;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** Pictures in and out: the gallery, TikTok's own share screen and the plugin's files. */
final class Media {
    static final String ALBUM = "Streaks";

    /** Puts the card into the gallery (Pictures/Streaks) and returns its content:// address. */
    static Uri save(Context c, Bitmap card, String name) throws IOException {
        return save(c, card, name, Bitmap.CompressFormat.JPEG, "image/jpeg");
    }

    private static Uri save(Context c, Bitmap card, String name, Bitmap.CompressFormat format, String mime) throws IOException {
        int quality = format == Bitmap.CompressFormat.PNG ? 100 : 95;
        ContentResolver cr = c.getContentResolver();
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
            v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/" + ALBUM);
            v.put(MediaStore.MediaColumns.IS_PENDING, 1);
            Uri uri = cr.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
            if (uri == null) throw new IOException("MediaStore refused the picture");
            OutputStream out = cr.openOutputStream(uri);
            if (out == null) throw new IOException("no stream for " + uri);
            try {
                card.compress(format, quality, out);
            } finally {
                out.close();
            }
            v.clear();
            v.put(MediaStore.MediaColumns.IS_PENDING, 0);
            cr.update(uri, v, null, null);
            return uri;
        }
        File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), ALBUM);
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("cannot create " + dir);
        File file = new File(dir, name);
        OutputStream out = new FileOutputStream(file);
        try {
            card.compress(format, quality, out);
        } finally {
            out.close();
        }
        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.DATA, file.getAbsolutePath());
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
        Uri uri = cr.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
        return uri != null ? uri : Uri.fromFile(file);
    }

    /**
     * A file in Downloads, open for writing; call {@link Download#finish} once it is written.
     * Since Android 10 no app may write to the root of the phone's storage without "all files
     * access", which TikTok does not have; Downloads is the top-level folder it may use.
     */
    static final class Download {
        final OutputStream out;
        final String where;
        private final Uri pending;

        private Download(OutputStream out, String where, Uri pending) {
            this.out = out;
            this.where = where;
            this.pending = pending;
        }

        void finish(Context c) {
            if (pending == null || Build.VERSION.SDK_INT < 29) return;
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.IS_PENDING, 0);
            c.getContentResolver().update(pending, v, null, null);
        }
    }

    static Download download(Context c, String name, String mime) throws IOException {
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
            v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
            v.put(MediaStore.MediaColumns.IS_PENDING, 1);
            Uri uri = c.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            if (uri == null) throw new IOException("MediaStore refused " + name);
            OutputStream out = c.getContentResolver().openOutputStream(uri);
            if (out == null) throw new IOException("no stream for " + uri);
            return new Download(out, Environment.DIRECTORY_DOWNLOADS + "/" + name, uri);
        }
        // Before Android 10 an app with the storage permission may still write to the root.
        File[] places = {
                Environment.getExternalStorageDirectory(),
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                c.getExternalFilesDir(null), // no storage permission: TikTok's own folder
        };
        IOException last = null;
        for (File dir : places) {
            if (dir == null) continue;
            try {
                if (!dir.isDirectory()) dir.mkdirs();
                File f = new File(dir, name);
                return new Download(new FileOutputStream(f), f.getAbsolutePath(), null);
            } catch (IOException e) {
                last = e;
            }
        }
        throw last != null ? last : new IOException("no place to save " + name);
    }

    /**
     * Hands the picture to TikTok's own "share to TikTok" screen, the one other apps open, with
     * an ordinary Intent addressed to this very app. Returns false if no screen took it.
     */
    static boolean openInTikTok(Activity a, Uri picture) {
        Intent send = new Intent(Intent.ACTION_SEND)
                .setType("image/jpeg")
                .setPackage(a.getPackageName())
                .putExtra(Intent.EXTRA_STREAM, picture)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        send.setClipData(ClipData.newRawUri("", picture));
        if (send.resolveActivity(a.getPackageManager()) == null) return false;
        try {
            a.startActivity(send);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** A photo from the gallery, cut to a centred square no bigger than size. */
    static Bitmap loadSquare(Context c, Uri uri, final int size) throws IOException {
        ContentResolver cr = c.getContentResolver();
        Bitmap b;
        if (Build.VERSION.SDK_INT >= 28) {
            b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(cr, uri), new ImageDecoder.OnHeaderDecodedListener() {
                @Override public void onHeaderDecoded(ImageDecoder decoder, ImageDecoder.ImageInfo info, ImageDecoder.Source source) {
                    int w = info.getSize().getWidth(), h = info.getSize().getHeight();
                    int min = Math.min(w, h);
                    if (min > size) {
                        float k = size / (float) min;
                        decoder.setTargetSize(Math.max(1, Math.round(w * k)), Math.max(1, Math.round(h * k)));
                    }
                    // A hardware bitmap cannot be drawn on the card's canvas.
                    decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                }
            });
        } else {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            InputStream in = cr.openInputStream(uri);
            try {
                BitmapFactory.decodeStream(in, null, o);
            } finally {
                if (in != null) in.close();
            }
            int sample = 1;
            while (Math.min(o.outWidth, o.outHeight) / (sample * 2) >= size) sample *= 2;
            o = new BitmapFactory.Options();
            o.inSampleSize = sample;
            in = cr.openInputStream(uri);
            try {
                b = BitmapFactory.decodeStream(in, null, o);
            } finally {
                if (in != null) in.close();
            }
            if (b == null) throw new IOException("not a picture: " + uri);
            b = rotate(b, orientation(cr, uri));
        }
        return square(b, size);
    }

    private static int orientation(ContentResolver cr, Uri uri) {
        if (Build.VERSION.SDK_INT < 24) return 0;
        InputStream in = null;
        try {
            in = cr.openInputStream(uri);
            if (in == null) return 0;
            int o = new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            switch (o) {
                case ExifInterface.ORIENTATION_ROTATE_90: return 90;
                case ExifInterface.ORIENTATION_ROTATE_180: return 180;
                case ExifInterface.ORIENTATION_ROTATE_270: return 270;
                default: return 0;
            }
        } catch (IOException e) {
            return 0;
        } finally {
            if (in != null) try { in.close(); } catch (IOException ignored) { }
        }
    }

    private static Bitmap rotate(Bitmap b, int degrees) {
        if (degrees == 0) return b;
        Matrix m = new Matrix();
        m.postRotate(degrees);
        return Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
    }

    /**
     * The centred square of b, scaled down to at most size: always a new software bitmap of our
     * own, never b itself, which may belong to an image library that recycles it later.
     */
    static Bitmap square(Bitmap b, int size) {
        if (Build.VERSION.SDK_INT >= 26 && b.getConfig() == Bitmap.Config.HARDWARE) {
            b = b.copy(Bitmap.Config.ARGB_8888, false); // a software canvas cannot draw it
        }
        int side = Math.min(b.getWidth(), b.getHeight());
        int out = Math.max(1, Math.min(side, size));
        int left = (b.getWidth() - side) / 2, top = (b.getHeight() - side) / 2;
        Bitmap sq = Bitmap.createBitmap(out, out, Bitmap.Config.ARGB_8888);
        new Canvas(sq).drawBitmap(b, new Rect(left, top, left + side, top + side), new Rect(0, 0, out, out),
                new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG));
        return sq;
    }

    static void store(File file, Bitmap b) {
        try {
            File dir = file.getParentFile();
            if (dir != null && !dir.isDirectory()) dir.mkdirs();
            OutputStream out = new FileOutputStream(file);
            try {
                b.compress(Bitmap.CompressFormat.PNG, 100, out);
            } finally {
                out.close();
            }
        } catch (IOException ignored) {
            // only a convenience for next time
        }
    }

    static Bitmap read(File file) {
        return file.isFile() ? BitmapFactory.decodeFile(file.getAbsolutePath()) : null;
    }

    private Media() {}
}
