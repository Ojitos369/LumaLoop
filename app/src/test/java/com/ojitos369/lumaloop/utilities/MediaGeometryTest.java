package com.ojitos369.lumaloop.utilities;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.exifinterface.media.ExifInterface;

import org.junit.Test;

/** EXIF orientation, inSampleSize and color-bitmap size used by the wallpaper decoder. */
public class MediaGeometryTest {

    @Test
    public void rotatedOrientationsSwapSize() {
        // 4000x3000 raw sensor data shot in portrait (ROTATE_90) must be shown as 3000x4000
        assertArrayEquals(new int[] { 3000, 4000 },
                MediaGeometry.orientedSize(ExifInterface.ORIENTATION_ROTATE_90, 4000, 3000));
        assertArrayEquals(new int[] { 3000, 4000 },
                MediaGeometry.orientedSize(ExifInterface.ORIENTATION_ROTATE_270, 4000, 3000));
        assertArrayEquals(new int[] { 3000, 4000 },
                MediaGeometry.orientedSize(ExifInterface.ORIENTATION_TRANSPOSE, 4000, 3000));
        assertArrayEquals(new int[] { 3000, 4000 },
                MediaGeometry.orientedSize(ExifInterface.ORIENTATION_TRANSVERSE, 4000, 3000));
    }

    @Test
    public void nonRotatedOrientationsKeepSize() {
        int[] same = { 4000, 3000 };
        assertArrayEquals(same, MediaGeometry.orientedSize(ExifInterface.ORIENTATION_NORMAL, 4000, 3000));
        assertArrayEquals(same, MediaGeometry.orientedSize(ExifInterface.ORIENTATION_UNDEFINED, 4000, 3000));
        assertArrayEquals(same, MediaGeometry.orientedSize(ExifInterface.ORIENTATION_ROTATE_180, 4000, 3000));
        assertArrayEquals(same, MediaGeometry.orientedSize(ExifInterface.ORIENTATION_FLIP_HORIZONTAL, 4000, 3000));
        assertArrayEquals(same, MediaGeometry.orientedSize(ExifInterface.ORIENTATION_FLIP_VERTICAL, 4000, 3000));
        assertFalse(MediaGeometry.swapsDimensions(42)); // garbage value
    }

    @Test
    public void orientationTransformMatchesExifSpec() {
        assertArrayEquals(new int[] { 0, 0 }, MediaGeometry.orientationTransform(ExifInterface.ORIENTATION_NORMAL));
        assertArrayEquals(new int[] { 0, 1 },
                MediaGeometry.orientationTransform(ExifInterface.ORIENTATION_FLIP_HORIZONTAL));
        assertArrayEquals(new int[] { 180, 0 },
                MediaGeometry.orientationTransform(ExifInterface.ORIENTATION_ROTATE_180));
        assertArrayEquals(new int[] { 180, 1 },
                MediaGeometry.orientationTransform(ExifInterface.ORIENTATION_FLIP_VERTICAL));
        assertArrayEquals(new int[] { 90, 1 },
                MediaGeometry.orientationTransform(ExifInterface.ORIENTATION_TRANSPOSE));
        assertArrayEquals(new int[] { 90, 0 },
                MediaGeometry.orientationTransform(ExifInterface.ORIENTATION_ROTATE_90));
        assertArrayEquals(new int[] { 270, 1 },
                MediaGeometry.orientationTransform(ExifInterface.ORIENTATION_TRANSVERSE));
        assertArrayEquals(new int[] { 270, 0 },
                MediaGeometry.orientationTransform(ExifInterface.ORIENTATION_ROTATE_270));
        // Rotation by 90/270 is exactly the set that swaps dimensions
        for (int o = 0; o <= 8; o++) {
            int deg = MediaGeometry.orientationTransform(o)[0];
            assertEquals(deg == 90 || deg == 270, MediaGeometry.swapsDimensions(o));
        }
    }

    @Test
    public void rotatedPhotoUsesRotatedSizeForDisplayMode() {
        // Portrait photo stored as 4000x3000 + ROTATE_90 on a 1080x2400 portrait screen, Fill:
        // with the rotated size (3000x4000) the crop is horizontal-only and small.
        int[] o = MediaGeometry.orientedSize(ExifInterface.ORIENTATION_ROTATE_90, 4000, 3000);
        float[] s = new float[2];
        GLWallpaperRenderer.computeScale(GLWallpaperRenderer.MODE_FILL, o[0], o[1], 1080, 2400, s);
        assertEquals((1080f / 2400f) / (3000f / 4000f), s[0], 1e-4f);
        assertEquals(1f, s[1], 1e-4f);
    }

    @Test
    public void sampleKeepsBothSidesAtLeastTheSurface() {
        // 4000x3000 on 1080x2400: halving once gives 2000x1500, 1500 < 2400 -> stays 1
        assertEquals(1, MediaGeometry.sampleSize(4000, 3000, 1080, 2400, false, 4096));
        // 3000x4000 (rotated) on 1080x2400: halving once gives 1500x2000 < 2400 -> 1
        assertEquals(1, MediaGeometry.sampleSize(3000, 4000, 1080, 2400, false, 4096));
        // 8000x8000 on 1080x2400: 4000x4000 ok, 2000x2000 < 2400 -> 2
        assertEquals(2, MediaGeometry.sampleSize(8000, 8000, 1080, 2400, false, 4096));
        // 12000x9000 capped by max texture: 1 -> 6000 > 4096 -> 2 -> 6000/... -> 4
        assertEquals(4, MediaGeometry.sampleSize(12000, 9000, 100, 100, true, 4096));
        assertEquals(1, MediaGeometry.sampleSize(0, 0, 1080, 2400, false, 4096));
    }

    @Test
    public void rotatingTheScreenCanRequireFinerSample() {
        // 9000x4000 panorama: on portrait 1080x2400 sample 1 (4000/2=2000 < 2400);
        // a smaller surface allows coarser sampling, a bigger one needs a finer one.
        int portraitSmall = MediaGeometry.sampleSize(9000, 4000, 540, 1200, false, 0);
        int portraitBig = MediaGeometry.sampleSize(9000, 4000, 1080, 2400, false, 0);
        assertEquals(2, portraitSmall);
        assertEquals(1, portraitBig);
        assertTrue(portraitBig < portraitSmall); // -> re-decode when the surface grows
    }

    @Test
    public void colorBitmapIsSmallAndKeepsAspect() {
        assertArrayEquals(new int[] { 112, 84 }, MediaGeometry.colorSize(4000, 3000, 112));
        assertArrayEquals(new int[] { 50, 112 }, MediaGeometry.colorSize(1080, 2400, 112));
        assertArrayEquals(new int[] { 100, 80 }, MediaGeometry.colorSize(100, 80, 112));
        assertArrayEquals(new int[] { 112, 1 }, MediaGeometry.colorSize(100000, 10, 112));
    }
}
