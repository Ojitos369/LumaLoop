/*
 * Slideshow Wallpaper: An Android live wallpaper displaying custom images and videos.
 * Copyright (C) 2022  Doubi88 <tobis_mail@yahoo.de>
 *
 * Slideshow Wallpaper is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Slideshow Wallpaper is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 *
 */
package com.ojitos369.lumaloop.utilities;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.exifinterface.media.ExifInterface;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;

/**
 * Decoding for the wallpaper engine. Every method here does I/O and must run off the
 * main thread (CurrentMediaHandler calls them from its single-thread executor).
 */
public final class MediaLoader {
    private static final String TAG = "MediaLoader";

    /** Longest side of the small copy used only to compute WallpaperColors. */
    public static final int COLOR_BITMAP_SIDE = 112;

    private MediaLoader() {
    }

    /** A picture ready to upload as a texture. */
    public static final class DecodedImage {
        /** Downsampled bitmap, already rotated/mirrored per EXIF. */
        public final Bitmap bitmap;
        /** Original size of the picture after the EXIF orientation (drives the Display Mode math). */
        public final int width;
        public final int height;
        /** inSampleSize used: lets the caller tell whether a bigger surface needs a re-decode. */
        public final int sample;
        /** Small independent copy for WallpaperColors (may be null). Never the same object as bitmap. */
        @Nullable
        public final Bitmap colorBitmap;

        DecodedImage(Bitmap bitmap, int width, int height, int sample, @Nullable Bitmap colorBitmap) {
            this.bitmap = bitmap;
            this.width = width;
            this.height = height;
            this.sample = sample;
            this.colorBitmap = colorBitmap;
        }
    }

    /**
     * Decodes {@code uri} downsampled for a reqW x reqH surface (see
     * {@link MediaGeometry#sampleSize}), applies the EXIF orientation and builds the small
     * color bitmap from the same decode (no second full decode).
     */
    public static DecodedImage decodeImage(Context context, Uri uri, int reqW, int reqH, boolean centerMode,
            int maxSide) throws IOException {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream in = open(context, uri)) {
            BitmapFactory.decodeStream(in, null, bounds);
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw new IOException("Not a decodable image: " + uri);
        }

        int orientation = readExifOrientation(context, uri);
        int[] oriented = MediaGeometry.orientedSize(orientation, bounds.outWidth, bounds.outHeight);
        int sample = MediaGeometry.sampleSize(oriented[0], oriented[1], reqW, reqH, centerMode, maxSide);

        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sample;
        Bitmap bitmap;
        try (InputStream in = open(context, uri)) {
            bitmap = BitmapFactory.decodeStream(in, null, options);
        }
        if (bitmap == null) {
            throw new IOException("Decoder returned null for " + uri);
        }
        bitmap = applyOrientation(bitmap, orientation);
        return new DecodedImage(bitmap, oriented[0], oriented[1], sample, createColorBitmap(bitmap));
    }

    private static InputStream open(Context context, Uri uri) throws IOException {
        InputStream in;
        try {
            in = context.getContentResolver().openInputStream(uri);
        } catch (SecurityException | IllegalArgumentException e) {
            // Permission revoked / foreign URI: report it as a load failure.
            throw new IOException("Cannot read " + uri, e);
        }
        if (in == null) {
            throw new FileNotFoundException("No stream for " + uri);
        }
        return in;
    }

    /** EXIF orientation, or ORIENTATION_NORMAL if the file has none or cannot be parsed. */
    static int readExifOrientation(Context context, Uri uri) {
        try (InputStream in = open(context, uri)) {
            return new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL);
        } catch (Exception e) {
            Log.w(TAG, "Cannot read EXIF orientation of " + uri + ": " + e);
            return ExifInterface.ORIENTATION_NORMAL;
        }
    }

    /** Rotates/mirrors the bitmap per EXIF; recycles the input if a new bitmap is created. */
    static Bitmap applyOrientation(Bitmap bitmap, int orientation) {
        int[] t = MediaGeometry.orientationTransform(orientation);
        if (t[0] == 0 && t[1] == 0) {
            return bitmap;
        }
        Matrix m = new Matrix();
        m.setRotate(t[0]);
        if (t[1] != 0) {
            m.postScale(-1f, 1f);
        }
        Bitmap rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), m, true);
        if (rotated != bitmap) {
            bitmap.recycle();
        }
        return rotated;
    }

    /** Small independent copy (longest side COLOR_BITMAP_SIDE) for WallpaperColors; null on failure. */
    @Nullable
    static Bitmap createColorBitmap(Bitmap src) {
        if (src == null || src.isRecycled()) {
            return null;
        }
        try {
            int[] size = MediaGeometry.colorSize(src.getWidth(), src.getHeight(), COLOR_BITMAP_SIDE);
            Bitmap small = Bitmap.createScaledBitmap(src, size[0], size[1], true);
            if (small == src) {
                // Already small: createScaledBitmap returned the input, which the caller recycles.
                small = src.copy(Bitmap.Config.ARGB_8888, false);
            }
            return small;
        } catch (Exception | OutOfMemoryError e) {
            Log.w(TAG, "Cannot build color bitmap", e);
            return null;
        }
    }

    /** Small frame of the video for WallpaperColors; null if it cannot be read (playback decides). */
    @Nullable
    public static Bitmap loadVideoColorBitmap(Context context, Uri uri) {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(context, uri);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                return retriever.getScaledFrameAtTime(-1, MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                        COLOR_BITMAP_SIDE, COLOR_BITMAP_SIDE);
            }
            Bitmap frame = retriever.getFrameAtTime();
            if (frame == null) {
                return null;
            }
            Bitmap small = createColorBitmap(frame);
            frame.recycle();
            return small;
        } catch (Exception | OutOfMemoryError e) {
            Log.w(TAG, "Cannot read video thumbnail " + uri, e);
            return null;
        } finally {
            try {
                retriever.release();
            } catch (Exception e) {
                Log.w(TAG, "Error releasing retriever", e);
            }
        }
    }
}
