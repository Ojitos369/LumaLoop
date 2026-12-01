package com.ojitos369.lumaloop.utilities;

import androidx.exifinterface.media.ExifInterface;

/**
 * Pure size math used by the wallpaper decoder (no Android runtime calls, so it is
 * unit-testable): EXIF orientation, inSampleSize and the small bitmap used for colors.
 */
public final class MediaGeometry {
    private MediaGeometry() {
    }

    /** True if the EXIF orientation turns the picture by 90 or 270 degrees (width and height swap). */
    public static boolean swapsDimensions(int exifOrientation) {
        switch (exifOrientation) {
            case ExifInterface.ORIENTATION_TRANSPOSE:
            case ExifInterface.ORIENTATION_ROTATE_90:
            case ExifInterface.ORIENTATION_TRANSVERSE:
            case ExifInterface.ORIENTATION_ROTATE_270:
                return true;
            default:
                return false;
        }
    }

    /** {width, height} of the picture as it must be shown, after applying the EXIF orientation. */
    public static int[] orientedSize(int exifOrientation, int rawW, int rawH) {
        return swapsDimensions(exifOrientation) ? new int[] { rawH, rawW } : new int[] { rawW, rawH };
    }

    /**
     * Rotation (degrees, clockwise) and mirror to apply to the decoded bitmap, as
     * {degrees, flipX} where flipX is 1 if the result must be mirrored horizontally
     * after the rotation. Same mapping Glide/ExifInterface use.
     */
    public static int[] orientationTransform(int exifOrientation) {
        switch (exifOrientation) {
            case ExifInterface.ORIENTATION_FLIP_HORIZONTAL:
                return new int[] { 0, 1 };
            case ExifInterface.ORIENTATION_ROTATE_180:
                return new int[] { 180, 0 };
            case ExifInterface.ORIENTATION_FLIP_VERTICAL:
                return new int[] { 180, 1 };
            case ExifInterface.ORIENTATION_TRANSPOSE:
                return new int[] { 90, 1 };
            case ExifInterface.ORIENTATION_ROTATE_90:
                return new int[] { 90, 0 };
            case ExifInterface.ORIENTATION_TRANSVERSE:
                return new int[] { 270, 1 };
            case ExifInterface.ORIENTATION_ROTATE_270:
                return new int[] { 270, 0 };
            default:
                return new int[] { 0, 0 };
        }
    }

    /**
     * Power-of-two inSampleSize for a picture of (already oriented) size srcW x srcH:
     * keeps both sides >= the surface (Fill/Fit lose no visible detail) and never above
     * maxSide. In Center mode the picture is shown 1:1, so it is only capped.
     */
    public static int sampleSize(int srcW, int srcH, int reqW, int reqH, boolean centerMode, int maxSide) {
        if (srcW <= 0 || srcH <= 0) {
            return 1;
        }
        int sample = 1;
        if (!centerMode && reqW > 0 && reqH > 0) {
            while ((srcW / (sample * 2)) >= reqW && (srcH / (sample * 2)) >= reqH) {
                sample *= 2;
            }
        }
        if (maxSide > 0) {
            while ((srcW / sample) > maxSide || (srcH / sample) > maxSide) {
                sample *= 2;
            }
        }
        return sample;
    }

    /** Size of the small copy used for WallpaperColors: longest side at most maxSide, aspect kept. */
    public static int[] colorSize(int w, int h, int maxSide) {
        if (w <= 0 || h <= 0) {
            return new int[] { 1, 1 };
        }
        int longest = Math.max(w, h);
        if (longest <= maxSide) {
            return new int[] { w, h };
        }
        float s = (float) maxSide / longest;
        return new int[] { Math.max(1, Math.round(w * s)), Math.max(1, Math.round(h * s)) };
    }
}
