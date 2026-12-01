package com.ojitos369.lumaloop.utilities;

import android.content.Context;
import android.graphics.Bitmap;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.opengl.GLUtils;
import android.opengl.Matrix;
import android.util.Log;
import android.view.SurfaceHolder;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

import javax.microedition.khronos.egl.EGL10;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.egl.EGLContext;
import javax.microedition.khronos.egl.EGLDisplay;
import javax.microedition.khronos.egl.EGLSurface;

public class GLWallpaperRenderer {
    private static final String TAG = "GLWallpaperRenderer";

    private static final int EGL_CONTEXT_CLIENT_VERSION = 0x3098;
    private static final int EGL_OPENGL_ES2_BIT = 4;

    /** Display modes, from the preference too_wide_images_rule. */
    public static final int MODE_FIT = 0;      // scale_down: whole content visible, black bars
    public static final int MODE_FILL = 1;     // scale_up: fills the screen, crops the edges (default)
    public static final int MODE_STRETCH = 2;  // stretch: deforms to fill
    public static final int MODE_CENTER = 3;   // center: original size, centered, cropped if bigger

    private EGL10 egl;
    private EGLDisplay eglDisplay;
    private EGLContext eglContext;
    private EGLSurface eglSurface;
    private EGLConfig eglConfig;

    private int programImage;
    private int programVideo;
    private int textureIdImage = -1;
    private int textureIdImageNext = -1;
    private int textureIdVideo = -1;

    private FloatBuffer vertexBuffer;
    private FloatBuffer textureBuffer;
    private FloatBuffer videoTexBuffer;

    private int displayMode = MODE_FILL;

    // Logical (original) size of the content of each image texture; drives the
    // aspect and Center math. The uploaded bitmap itself may be downsampled.
    private int imageW = 0, imageH = 0;
    private int nextImageW = 0, nextImageH = 0;
    private int videoW = 0, videoH = 0;
    private final float[] videoSTMatrix = new float[16];
    private boolean videoFrameAvailable = false;

    private final int[] surfaceSize = new int[2];
    private final float[] scaleTmp = new float[2];

    private static final float[] VERTICES = {
            -1.0f, -1.0f,
            1.0f, -1.0f,
            -1.0f, 1.0f,
            1.0f, 1.0f
    };

    // Bitmap textures: row 0 is the top of the image, so t is flipped against the screen.
    private static final float[] TEX_COORDS = {
            0.0f, 1.0f,
            1.0f, 1.0f,
            0.0f, 0.0f,
            1.0f, 0.0f
    };

    // SurfaceTexture: standard coords; orientation comes from its transform matrix.
    private static final float[] VIDEO_TEX_COORDS = {
            0.0f, 0.0f,
            1.0f, 0.0f,
            0.0f, 1.0f,
            1.0f, 1.0f
    };

    // uScale / uScaleNext map screen coords to content coords around the center:
    // content = (screen - 0.5) * scale + 0.5. Content outside [0,1] is drawn black.
    private static final String VERTEX_SHADER_IMAGE = "attribute vec4 aPosition;\n" +
            "attribute vec2 aTexCoord;\n" +
            "uniform vec2 uScale;\n" +
            "uniform vec2 uScaleNext;\n" +
            "varying vec2 vTexCoord;\n" +
            "varying vec2 vTexCoordNext;\n" +
            "void main() {\n" +
            "  gl_Position = aPosition;\n" +
            "  vTexCoord = (aTexCoord - 0.5) * uScale + 0.5;\n" +
            "  vTexCoordNext = (aTexCoord - 0.5) * uScaleNext + 0.5;\n" +
            "}\n";

    private static final String FRAGMENT_SHADER_IMAGE = "precision mediump float;\n" +
            "uniform sampler2D uTexture;\n" +
            "uniform sampler2D uTextureNext;\n" +
            "uniform float uMix;\n" +
            "varying vec2 vTexCoord;\n" +
            "varying vec2 vTexCoordNext;\n" +
            "float inside(vec2 c) {\n" +
            "  vec2 s = step(vec2(0.0), c) * step(c, vec2(1.0));\n" +
            "  return s.x * s.y;\n" +
            "}\n" +
            "void main() {\n" +
            "  vec4 color1 = vec4(texture2D(uTexture, vTexCoord).rgb * inside(vTexCoord), 1.0);\n" +
            "  vec4 color2 = vec4(texture2D(uTextureNext, vTexCoordNext).rgb * inside(vTexCoordNext), 1.0);\n" +
            "  gl_FragColor = mix(color1, color2, uMix);\n" +
            "}\n";

    private static final String VERTEX_SHADER_VIDEO = "attribute vec4 aPosition;\n" +
            "attribute vec2 aTexCoord;\n" +
            "uniform vec2 uScale;\n" +
            "uniform mat4 uSTMatrix;\n" +
            "varying vec2 vContent;\n" +
            "varying vec2 vTexCoord;\n" +
            "void main() {\n" +
            "  gl_Position = aPosition;\n" +
            "  vContent = (aTexCoord - 0.5) * uScale + 0.5;\n" +
            "  vTexCoord = (uSTMatrix * vec4(vContent, 0.0, 1.0)).xy;\n" +
            "}\n";

    private static final String FRAGMENT_SHADER_VIDEO = "#extension GL_OES_EGL_image_external : require\n" +
            "precision mediump float;\n" +
            "uniform samplerExternalOES uTexture;\n" +
            "varying vec2 vContent;\n" +
            "varying vec2 vTexCoord;\n" +
            "void main() {\n" +
            "  vec2 s = step(vec2(0.0), vContent) * step(vContent, vec2(1.0));\n" +
            "  gl_FragColor = vec4(texture2D(uTexture, vTexCoord).rgb * (s.x * s.y), 1.0);\n" +
            "}\n";

    public GLWallpaperRenderer(Context context) {
        vertexBuffer = ByteBuffer.allocateDirect(VERTICES.length * 4)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
        vertexBuffer.put(VERTICES).position(0);

        textureBuffer = ByteBuffer.allocateDirect(TEX_COORDS.length * 4)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
        textureBuffer.put(TEX_COORDS).position(0);

        videoTexBuffer = ByteBuffer.allocateDirect(VIDEO_TEX_COORDS.length * 4)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
        videoTexBuffer.put(VIDEO_TEX_COORDS).position(0);

        Matrix.setIdentityM(videoSTMatrix, 0);
    }

    /**
     * Maps a too_wide_images_rule preference value to a display mode.
     * scroll_forward / scroll_backward are legacy values treated as Fill;
     * absent or unknown values are Fill too.
     */
    public static int displayModeFromPreference(String value) {
        if ("scale_down".equals(value)) return MODE_FIT;
        if ("stretch".equals(value)) return MODE_STRETCH;
        if ("center".equals(value)) return MODE_CENTER;
        return MODE_FILL;
    }

    public void setDisplayMode(int mode) {
        displayMode = mode;
    }

    public int getDisplayMode() {
        return displayMode;
    }

    /**
     * Scale from screen coords to content coords for a content of the given size.
     * Package-visible and static so it can be reasoned about / tested in isolation.
     */
    static void computeScale(int mode, int contentW, int contentH, int surfaceW, int surfaceH, float[] out) {
        out[0] = 1f;
        out[1] = 1f;
        if (contentW <= 0 || contentH <= 0 || surfaceW <= 0 || surfaceH <= 0) {
            return; // Unknown size: cover the whole surface
        }
        float contentAspect = (float) contentW / contentH;
        float surfaceAspect = (float) surfaceW / surfaceH;
        switch (mode) {
            case MODE_STRETCH:
                break;
            case MODE_CENTER:
                // 1 content pixel = 1 screen pixel; content bigger than the screen is cropped
                out[0] = (float) surfaceW / contentW;
                out[1] = (float) surfaceH / contentH;
                break;
            case MODE_FIT:
                if (contentAspect > surfaceAspect) {
                    out[1] = contentAspect / surfaceAspect; // black bars top and bottom
                } else {
                    out[0] = surfaceAspect / contentAspect; // black bars left and right
                }
                break;
            case MODE_FILL:
            default:
                if (contentAspect > surfaceAspect) {
                    out[0] = surfaceAspect / contentAspect; // crop left and right
                } else {
                    out[1] = contentAspect / surfaceAspect; // crop top and bottom
                }
                break;
        }
    }

    /** Reads the current EGL surface size and sets the viewport to it. */
    private boolean updateViewport() {
        int[] value = new int[1];
        if (!egl.eglQuerySurface(eglDisplay, eglSurface, EGL10.EGL_WIDTH, value)) return false;
        surfaceSize[0] = value[0];
        if (!egl.eglQuerySurface(eglDisplay, eglSurface, EGL10.EGL_HEIGHT, value)) return false;
        surfaceSize[1] = value[0];
        GLES20.glViewport(0, 0, surfaceSize[0], surfaceSize[1]);
        return true;
    }

    public void setSurface(SurfaceHolder holder) {
        boolean newContext = eglContext == null;
        if (newContext) {
            initEGL();
        }
        createWindowSurface(holder);
        if (newContext) {
            // Programs and textures live in the context: build them once per context,
            // so a surface re-created on resize keeps the current image.
            initGL();
        }
    }

    /**
     * The surface changed size: re-creates the EGL window surface (like GLSurfaceView
     * does) so the next draw uses the new size, keeping the context and its textures.
     */
    public void resizeSurface(SurfaceHolder holder) {
        if (eglContext == null) {
            setSurface(holder);
            return;
        }
        createWindowSurface(holder);
    }

    private void createWindowSurface(SurfaceHolder holder) {
        if (eglSurface != null) {
            egl.eglMakeCurrent(eglDisplay, EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_CONTEXT);
            egl.eglDestroySurface(eglDisplay, eglSurface);
            eglSurface = null;
        }

        EGLSurface surface = egl.eglCreateWindowSurface(eglDisplay, eglConfig, holder, null);
        if (surface == null || surface == EGL10.EGL_NO_SURFACE) {
            throw new RuntimeException("eglCreateWindowSurface failed");
        }
        eglSurface = surface;

        if (!egl.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) {
            throw new RuntimeException("eglMakeCurrent failed");
        }
    }

    /**
     * Binds this renderer's context and surface to the calling (main) thread. Every engine
     * (home screen and the picker preview) has its own renderer on the same thread, so the
     * context left current by another engine must be replaced before any GL call here,
     * including SurfaceTexture.updateTexImage() of our video texture.
     */
    public boolean makeCurrent() {
        if (egl == null || eglDisplay == null || eglContext == null || eglSurface == null) {
            return false;
        }
        if (eglContext.equals(egl.eglGetCurrentContext())
                && eglSurface.equals(egl.eglGetCurrentSurface(EGL10.EGL_DRAW))) {
            return true;
        }
        return egl.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext);
    }

    private void initEGL() {
        egl = (EGL10) EGLContext.getEGL();
        eglDisplay = egl.eglGetDisplay(EGL10.EGL_DEFAULT_DISPLAY);

        if (eglDisplay == EGL10.EGL_NO_DISPLAY) {
            throw new RuntimeException("eglGetDisplay failed");
        }

        int[] version = new int[2];
        if (!egl.eglInitialize(eglDisplay, version)) {
            throw new RuntimeException("eglInitialize failed");
        }

        int[] configSpec = {
                EGL10.EGL_RED_SIZE, 8,
                EGL10.EGL_GREEN_SIZE, 8,
                EGL10.EGL_BLUE_SIZE, 8,
                EGL10.EGL_ALPHA_SIZE, 8,
                EGL10.EGL_RENDERABLE_TYPE, EGL_OPENGL_ES2_BIT,
                EGL10.EGL_NONE
        };

        EGLConfig[] configs = new EGLConfig[1];
        int[] numConfig = new int[1];
        if (!egl.eglChooseConfig(eglDisplay, configSpec, configs, 1, numConfig)) {
            throw new IllegalArgumentException("eglChooseConfig failed");
        }
        eglConfig = configs[0];

        int[] attrib_list = { EGL_CONTEXT_CLIENT_VERSION, 2, EGL10.EGL_NONE };
        eglContext = egl.eglCreateContext(eglDisplay, eglConfig, EGL10.EGL_NO_CONTEXT, attrib_list);
    }

    private void initGL() {
        programImage = createProgram(VERTEX_SHADER_IMAGE, FRAGMENT_SHADER_IMAGE);
        programVideo = createProgram(VERTEX_SHADER_VIDEO, FRAGMENT_SHADER_VIDEO);

        int[] textures = new int[3];
        GLES20.glGenTextures(3, textures, 0);
        textureIdImage = textures[0];
        textureIdImageNext = textures[1];
        textureIdVideo = textures[2];

        // Setup Image Textures (2D)
        setupTexture2D(textureIdImage);
        setupTexture2D(textureIdImageNext);

        // Setup Video Texture (OES)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureIdVideo);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
    }

    private void setupTexture2D(int textureId) {
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureId);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
    }

    public int getVideoTextureId() {
        return textureIdVideo;
    }

    /**
     * Uploads the current image. {@code logicalW/H} is the original size of the
     * picture (the bitmap may be downsampled); 0 means "use the bitmap size".
     */
    public void uploadImage(Bitmap bitmap, int logicalW, int logicalH) {
        if (bitmap == null || bitmap.isRecycled() || !makeCurrent())
            return;
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureIdImage);
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0);
        imageW = logicalW > 0 ? logicalW : bitmap.getWidth();
        imageH = logicalH > 0 ? logicalH : bitmap.getHeight();
    }

    public void uploadNextImage(Bitmap bitmap, int logicalW, int logicalH) {
        if (bitmap == null || bitmap.isRecycled() || !makeCurrent())
            return;
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureIdImageNext);
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0);
        nextImageW = logicalW > 0 ? logicalW : bitmap.getWidth();
        nextImageH = logicalH > 0 ? logicalH : bitmap.getHeight();
    }

    public void swapTextures() {
        int temp = textureIdImage;
        textureIdImage = textureIdImageNext;
        textureIdImageNext = temp;
        temp = imageW;
        imageW = nextImageW;
        nextImageW = temp;
        temp = imageH;
        imageH = nextImageH;
        nextImageH = temp;
    }

    /** Display size of the video (rotation and pixel aspect already applied). */
    public void setVideoSize(int width, int height) {
        videoW = width;
        videoH = height;
    }

    /** Transform matrix of the SurfaceTexture, read right after updateTexImage(). */
    public void setVideoTransform(float[] matrix) {
        if (matrix != null && matrix.length >= 16) {
            System.arraycopy(matrix, 0, videoSTMatrix, 0, 16);
            videoFrameAvailable = true;
        }
    }

    /** Forget the previous video (size and frame) before a new one starts. */
    public void resetVideo() {
        videoW = 0;
        videoH = 0;
        videoFrameAvailable = false;
        Matrix.setIdentityM(videoSTMatrix, 0);
    }

    public boolean hasVideoFrame() {
        return videoFrameAvailable;
    }

    public void drawVideo() {
        if (eglSurface == null || !makeCurrent())
            return;
        if (!updateViewport())
            return;

        GLES20.glUseProgram(programVideo);

        int positionHandle = GLES20.glGetAttribLocation(programVideo, "aPosition");
        GLES20.glEnableVertexAttribArray(positionHandle);
        GLES20.glVertexAttribPointer(positionHandle, 2, GLES20.GL_FLOAT, false, 0, vertexBuffer);

        int texCoordHandle = GLES20.glGetAttribLocation(programVideo, "aTexCoord");
        GLES20.glEnableVertexAttribArray(texCoordHandle);
        GLES20.glVertexAttribPointer(texCoordHandle, 2, GLES20.GL_FLOAT, false, 0, videoTexBuffer);

        computeScale(displayMode, videoW, videoH, surfaceSize[0], surfaceSize[1], scaleTmp);
        GLES20.glUniform2f(GLES20.glGetUniformLocation(programVideo, "uScale"), scaleTmp[0], scaleTmp[1]);
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(programVideo, "uSTMatrix"), 1, false,
                videoSTMatrix, 0);

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureIdVideo);
        GLES20.glUniform1i(GLES20.glGetUniformLocation(programVideo, "uTexture"), 0);

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);

        GLES20.glDisableVertexAttribArray(positionHandle);
        GLES20.glDisableVertexAttribArray(texCoordHandle);

        egl.eglSwapBuffers(eglDisplay, eglSurface);
    }

    public void drawImage() {
        drawImageInternal(0.0f);
    }

    public void drawImageTransition(float mix) {
        drawImageInternal(mix);
    }

    private void drawImageInternal(float mix) {
        if (eglSurface == null || !makeCurrent())
            return;
        if (!updateViewport())
            return;

        GLES20.glUseProgram(programImage);

        int positionHandle = GLES20.glGetAttribLocation(programImage, "aPosition");
        GLES20.glEnableVertexAttribArray(positionHandle);
        GLES20.glVertexAttribPointer(positionHandle, 2, GLES20.GL_FLOAT, false, 0, vertexBuffer);

        int texCoordHandle = GLES20.glGetAttribLocation(programImage, "aTexCoord");
        GLES20.glEnableVertexAttribArray(texCoordHandle);
        GLES20.glVertexAttribPointer(texCoordHandle, 2, GLES20.GL_FLOAT, false, 0, textureBuffer);

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureIdImage);
        GLES20.glUniform1i(GLES20.glGetUniformLocation(programImage, "uTexture"), 0);

        GLES20.glActiveTexture(GLES20.GL_TEXTURE1);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureIdImageNext);
        GLES20.glUniform1i(GLES20.glGetUniformLocation(programImage, "uTextureNext"), 1);

        GLES20.glUniform1f(GLES20.glGetUniformLocation(programImage, "uMix"), mix);

        computeScale(displayMode, imageW, imageH, surfaceSize[0], surfaceSize[1], scaleTmp);
        GLES20.glUniform2f(GLES20.glGetUniformLocation(programImage, "uScale"), scaleTmp[0], scaleTmp[1]);
        computeScale(displayMode, nextImageW, nextImageH, surfaceSize[0], surfaceSize[1], scaleTmp);
        GLES20.glUniform2f(GLES20.glGetUniformLocation(programImage, "uScaleNext"), scaleTmp[0], scaleTmp[1]);

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);

        GLES20.glDisableVertexAttribArray(positionHandle);
        GLES20.glDisableVertexAttribArray(texCoordHandle);

        egl.eglSwapBuffers(eglDisplay, eglSurface);
    }

    /**
     * Frees the EGL surface and context (textures and programs go with the context).
     * Must be called before the SurfaceHolder's surface is destroyed.
     */
    public void release() {
        if (egl == null || eglDisplay == null) {
            return;
        }
        egl.eglMakeCurrent(eglDisplay, EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_CONTEXT);
        if (eglSurface != null) {
            egl.eglDestroySurface(eglDisplay, eglSurface);
            eglSurface = null;
        }
        if (eglContext != null) {
            egl.eglDestroyContext(eglDisplay, eglContext);
            eglContext = null;
        }
        egl.eglTerminate(eglDisplay);
        eglDisplay = null;
        videoFrameAvailable = false;
        imageW = imageH = nextImageW = nextImageH = 0;
    }

    private int createProgram(String vertexSource, String fragmentSource) {
        int vertexShader = loadShader(GLES20.GL_VERTEX_SHADER, vertexSource);
        int fragmentShader = loadShader(GLES20.GL_FRAGMENT_SHADER, fragmentSource);
        int program = GLES20.glCreateProgram();
        GLES20.glAttachShader(program, vertexShader);
        GLES20.glAttachShader(program, fragmentShader);
        GLES20.glLinkProgram(program);
        int[] linked = new int[1];
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, linked, 0);
        if (linked[0] == 0) {
            Log.e(TAG, "Program link failed: " + GLES20.glGetProgramInfoLog(program));
        }
        return program;
    }

    private int loadShader(int type, String source) {
        int shader = GLES20.glCreateShader(type);
        GLES20.glShaderSource(shader, source);
        GLES20.glCompileShader(shader);
        int[] compiled = new int[1];
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compiled, 0);
        if (compiled[0] == 0) {
            Log.e(TAG, "Shader compile failed: " + GLES20.glGetShaderInfoLog(shader));
        }
        return shader;
    }
}
