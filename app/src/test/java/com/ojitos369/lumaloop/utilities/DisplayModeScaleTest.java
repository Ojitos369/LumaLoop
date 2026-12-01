package com.ojitos369.lumaloop.utilities;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Checks the screen-to-content scale of each Display Mode (contract of too_wide_images_rule). */
public class DisplayModeScaleTest {
    private static final float EPS = 1e-4f;

    private float[] scale(int mode, int cw, int ch, int sw, int sh) {
        float[] out = new float[2];
        GLWallpaperRenderer.computeScale(mode, cw, ch, sw, sh, out);
        return out;
    }

    @Test
    public void preferenceValuesMapToModes() {
        assertEquals(GLWallpaperRenderer.MODE_FIT, GLWallpaperRenderer.displayModeFromPreference("scale_down"));
        assertEquals(GLWallpaperRenderer.MODE_FILL, GLWallpaperRenderer.displayModeFromPreference("scale_up"));
        assertEquals(GLWallpaperRenderer.MODE_STRETCH, GLWallpaperRenderer.displayModeFromPreference("stretch"));
        assertEquals(GLWallpaperRenderer.MODE_CENTER, GLWallpaperRenderer.displayModeFromPreference("center"));
        assertEquals(GLWallpaperRenderer.MODE_FILL, GLWallpaperRenderer.displayModeFromPreference("scroll_forward"));
        assertEquals(GLWallpaperRenderer.MODE_FILL, GLWallpaperRenderer.displayModeFromPreference("scroll_backward"));
        assertEquals(GLWallpaperRenderer.MODE_FILL, GLWallpaperRenderer.displayModeFromPreference(null));
        assertEquals(GLWallpaperRenderer.MODE_FILL, GLWallpaperRenderer.displayModeFromPreference("xyz"));
    }

    @Test
    public void fillCropsWideImageHorizontally() {
        // 2000x1000 image on a 1000x2000 portrait screen: aspect 2 vs 0.5
        float[] s = scale(GLWallpaperRenderer.MODE_FILL, 2000, 1000, 1000, 2000);
        assertEquals(0.25f, s[0], EPS); // only the central quarter of the width is visible
        assertEquals(1f, s[1], EPS);
    }

    @Test
    public void fitAddsBarsForWideImage() {
        float[] s = scale(GLWallpaperRenderer.MODE_FIT, 2000, 1000, 1000, 2000);
        assertEquals(1f, s[0], EPS);
        assertEquals(4f, s[1], EPS); // image covers 1/4 of the height, rest black
    }

    @Test
    public void fitAndFillForTallImage() {
        // 1000x4000 (aspect 0.25) on 1000x2000 (aspect 0.5)
        float[] fit = scale(GLWallpaperRenderer.MODE_FIT, 1000, 4000, 1000, 2000);
        assertEquals(2f, fit[0], EPS);
        assertEquals(1f, fit[1], EPS);
        float[] fill = scale(GLWallpaperRenderer.MODE_FILL, 1000, 4000, 1000, 2000);
        assertEquals(1f, fill[0], EPS);
        assertEquals(0.5f, fill[1], EPS);
    }

    @Test
    public void stretchIsIdentity() {
        float[] s = scale(GLWallpaperRenderer.MODE_STRETCH, 2000, 1000, 1000, 2000);
        assertEquals(1f, s[0], EPS);
        assertEquals(1f, s[1], EPS);
    }

    @Test
    public void centerIsOnePixelPerPixel() {
        // Small image: 500x500 on 1000x2000 -> occupies half the width, quarter of the height
        float[] small = scale(GLWallpaperRenderer.MODE_CENTER, 500, 500, 1000, 2000);
        assertEquals(2f, small[0], EPS);
        assertEquals(4f, small[1], EPS);
        // Big image: 4000x4000 -> central 1000x2000 pixels visible (cropped)
        float[] big = scale(GLWallpaperRenderer.MODE_CENTER, 4000, 4000, 1000, 2000);
        assertEquals(0.25f, big[0], EPS);
        assertEquals(0.5f, big[1], EPS);
    }

    @Test
    public void unknownSizeCoversSurface() {
        float[] s = scale(GLWallpaperRenderer.MODE_FIT, 0, 0, 1000, 2000);
        assertEquals(1f, s[0], EPS);
        assertEquals(1f, s[1], EPS);
    }
}
