package com.donzyx.ide.engine.phonecontrol;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Ephemeral in-memory screen & UI hierarchy capture engine.
 * ZERO RETENTION GUARANTEE: NEVER writes screenshots, recordings, or XML dumps to disk.
 * Downscales screenshots cleanly to <=1080px height JPEG 70%, converts to Base64,
 * and immediately recycles Bitmaps and clears temporary byte buffers.
 */
public class ScreenVisionCaptureManager {
    private static final int MAX_HEIGHT_PX = 1080;
    private static final int JPEG_QUALITY = 70;
    private static final Pattern NODE_PATTERN = Pattern.compile("<node\\s+([^>]+?)/?>");
    private static final Pattern ATTR_PATTERN = Pattern.compile("(\\w[\\w-]*)=\"([^\"]*)\"");
    private static final Pattern BOUNDS_PATTERN = Pattern.compile("\\[(\\d+),(\\d+)]\\[(\\d+),(\\d+)]");

    public static class EncodedFrame {
        public final String base64Jpeg;
        public final int width;
        public final int height;

        public EncodedFrame(String base64Jpeg, int width, int height) {
            this.base64Jpeg = base64Jpeg != null ? base64Jpeg : "";
            this.width = width;
            this.height = height;
        }
    }

    public static class ScreenSnapshot {
        public String base64Jpeg;
        public String uiTreeJson;
        public int screenWidth;
        public int screenHeight;
        public int imageWidth;
        public int imageHeight;
        public boolean blockedByPrivacy;

        public ScreenSnapshot(String base64Jpeg, String uiTreeJson, int screenWidth, int screenHeight) {
            this(base64Jpeg, uiTreeJson, screenWidth, screenHeight, screenWidth, screenHeight, false);
        }

        public ScreenSnapshot(
                String base64Jpeg,
                String uiTreeJson,
                int screenWidth,
                int screenHeight,
                int imageWidth,
                int imageHeight,
                boolean blockedByPrivacy
        ) {
            this.base64Jpeg = base64Jpeg != null ? base64Jpeg : "";
            this.uiTreeJson = uiTreeJson != null ? uiTreeJson : "[]";
            this.screenWidth = screenWidth;
            this.screenHeight = screenHeight;
            this.imageWidth = imageWidth;
            this.imageHeight = imageHeight;
            this.blockedByPrivacy = blockedByPrivacy;
        }

        public void clear() {
            this.base64Jpeg = "";
            this.uiTreeJson = "[]";
        }
    }

    private final ShizukuSetupManager shizuku;
    private final RealTouchEngine touchEngine;
    private volatile Context appContext;
    private volatile int projectionResultCode = 0;
    private volatile Intent projectionData = null;

    // Persistent reusable Android 14/15-safe MediaProjection session (ephemeral RAM frames only)
    private final Object projectionLock = new Object();
    private MediaProjection activeProjection;
    private VirtualDisplay activeVirtualDisplay;
    private ImageReader activeReader;
    private HandlerThread activeThread;
    private Handler activeHandler;
    private int activeWidth = 0;
    private int activeHeight = 0;

    public ScreenVisionCaptureManager(ShizukuSetupManager shizuku, RealTouchEngine touchEngine) {
        this.shizuku = shizuku;
        this.touchEngine = touchEngine;
    }

    public void setMediaProjectionConsent(Context context, int resultCode, Intent data) {
        releaseProjectionSession();
        this.appContext = context != null ? context.getApplicationContext() : null;
        this.projectionResultCode = resultCode;
        this.projectionData = data;
    }

    public boolean hasMediaProjectionConsent() {
        return appContext != null && (projectionData != null || activeProjection != null);
    }

    public void clearMediaProjectionConsent() {
        releaseProjectionSession();
        this.projectionData = null;
        this.projectionResultCode = 0;
    }

    public void releaseProjectionSession() {
        synchronized (projectionLock) {
            if (activeVirtualDisplay != null) {
                try { activeVirtualDisplay.release(); } catch (Exception ignored) {}
                activeVirtualDisplay = null;
            }
            if (activeReader != null) {
                try { activeReader.setOnImageAvailableListener(null, null); } catch (Exception ignored) {}
                try { activeReader.close(); } catch (Exception ignored) {}
                activeReader = null;
            }
            if (activeProjection != null) {
                try { activeProjection.stop(); } catch (Exception ignored) {}
                activeProjection = null;
            }
            if (activeThread != null) {
                try { activeThread.quitSafely(); } catch (Exception ignored) {}
                activeThread = null;
            }
            activeHandler = null;
            activeWidth = 0;
            activeHeight = 0;
        }
    }

    public ScreenSnapshot captureEphemeral() {
        return captureEphemeral(null);
    }

    public ScreenSnapshot captureEphemeral(OverlayThemePrefs privacyPrefs) {
        int[] sz = touchEngine.getScreenSize();
        String base64 = "";
        int imgW = sz[0];
        int imgH = sz[1];
        String uiTree = "[]";

        PhoneControlAccessibilityService acc = PhoneControlAccessibilityService.getInstance();
        if (privacyPrefs != null && acc != null && privacyPrefs.isPackageBlocked(acc.getActivePackageName())) {
            return new ScreenSnapshot("", "[]", sz[0], sz[1], 0, 0, true);
        }

        IPhoneControlService svc = shizuku.getUserService();
        if (svc != null) {
            byte[] rawPng = null;
            try {
                rawPng = svc.captureScreenPng();
                if (rawPng != null && rawPng.length > 0) {
                    base64 = encodeAndRecycle(rawPng);
                }
            } catch (Exception ignored) {
            } finally {
                if (rawPng != null) {
                    Arrays.fill(rawPng, (byte) 0);
                }
            }

            try {
                String xml = svc.execCapture("uiautomator dump /dev/tty");
                if (xml != null && !xml.isEmpty()) {
                    uiTree = parseUiDumpXmlToJson(xml);
                }
            } catch (Exception ignored) {
            }
        }

        // Priority 2 (Android 11+): Zero-popup AccessibilityService.takeScreenshot() — no Shizuku or MediaProjection prompt needed!
        if (base64.isEmpty() && acc != null) {
            EncodedFrame accFrame = acc.takeScreenshotSync(MAX_HEIGHT_PX, JPEG_QUALITY);
            if (accFrame != null && !accFrame.base64Jpeg.isEmpty()) {
                base64 = accFrame.base64Jpeg;
                imgW = accFrame.width;
                imgH = accFrame.height;
            }
        }

        // Priority 3 (Android 8–10 fallback): Ephemeral MediaProjection ImageReader
        if (base64.isEmpty() && hasMediaProjectionConsent()) {
            base64 = captureViaMediaProjection(sz[0], sz[1]);
        }

        if ("[]".equals(uiTree) && acc != null) {
            uiTree = acc.dumpUiTreeJson();
        }

        return new ScreenSnapshot(base64, uiTree, sz[0], sz[1], imgW, imgH, false);
    }

    private String captureViaMediaProjection(int width, int height) {
        synchronized (projectionLock) {
            Context ctx = appContext;
            if (ctx == null) return "";
            int capW = Math.max(1, width);
            int capH = Math.max(1, height);
            int dpi = ctx.getResources().getDisplayMetrics().densityDpi;

            try {
                if (activeProjection == null) {
                    Intent data = projectionData;
                    if (data == null) return "";
                    MediaProjectionManager mpm = (MediaProjectionManager) ctx.getSystemService(Context.MEDIA_PROJECTION_SERVICE);
                    if (mpm == null) return "";
                    activeThread = new HandlerThread("donzyx-mp-session");
                    activeThread.start();
                    activeHandler = new Handler(activeThread.getLooper());
                    activeProjection = mpm.getMediaProjection(projectionResultCode, data);
                    // Token is single-use on Android 14+; clear after creating the live projection
                    projectionData = null;
                    if (activeProjection == null) {
                        releaseProjectionSession();
                        return "";
                    }
                    // Mandatory on Android 14+ (targetSdk 34+) before createVirtualDisplay()
                    activeProjection.registerCallback(new MediaProjection.Callback() {
                        @Override
                        public void onStop() {
                            releaseProjectionSession();
                        }
                    }, activeHandler);
                }

                if (activeReader == null || activeVirtualDisplay == null || activeWidth != capW || activeHeight != capH) {
                    if (activeVirtualDisplay != null) {
                        try { activeVirtualDisplay.release(); } catch (Exception ignored) {}
                        activeVirtualDisplay = null;
                    }
                    if (activeReader != null) {
                        try { activeReader.close(); } catch (Exception ignored) {}
                        activeReader = null;
                    }
                    activeReader = ImageReader.newInstance(capW, capH, PixelFormat.RGBA_8888, 2);
                    activeVirtualDisplay = activeProjection.createVirtualDisplay(
                            "donzyx_ephemeral_cap",
                            capW, capH, dpi,
                            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                            activeReader.getSurface(), null, activeHandler
                    );
                    activeWidth = capW;
                    activeHeight = capH;
                }

                Image immediate = activeReader.acquireLatestImage();
                if (immediate != null) {
                    try {
                        return extractImageBase64(immediate, capW, capH);
                    } finally {
                        immediate.close();
                    }
                }

                CountDownLatch latch = new CountDownLatch(1);
                AtomicReference<String> encodedRef = new AtomicReference<>("");
                ImageReader readerRef = activeReader;
                readerRef.setOnImageAvailableListener(r -> {
                    if (latch.getCount() == 0) return;
                    Image img = null;
                    try {
                        img = readerRef.acquireLatestImage();
                        if (img == null) return;
                        encodedRef.set(extractImageBase64(img, capW, capH));
                        latch.countDown();
                    } catch (Throwable ignored) {
                    } finally {
                        if (img != null) img.close();
                    }
                }, activeHandler);
                latch.await(1200L, TimeUnit.MILLISECONDS);
                readerRef.setOnImageAvailableListener(null, null);
                return encodedRef.get();
            } catch (Throwable ignored) {
                releaseProjectionSession();
                return "";
            }
        }
    }

    private String extractImageBase64(Image img, int capW, int capH) {
        Image.Plane[] planes = img.getPlanes();
        ByteBuffer buf = planes[0].getBuffer();
        int pixelStride = planes[0].getPixelStride();
        int rowStride = planes[0].getRowStride();
        int rowPadding = rowStride - pixelStride * capW;
        Bitmap b = Bitmap.createBitmap(capW + Math.max(0, rowPadding / pixelStride), capH, Bitmap.Config.ARGB_8888);
        b.copyPixelsFromBuffer(buf);
        Bitmap cropped = Bitmap.createBitmap(b, 0, 0, capW, capH);
        if (cropped != b) b.recycle();
        return scaleCompressAndRecycle(cropped);
    }

    private String scaleCompressAndRecycle(Bitmap source) {
        Bitmap scaled = null;
        ByteArrayOutputStream jpegOut = new ByteArrayOutputStream();
        try {
            if (source.getHeight() > MAX_HEIGHT_PX) {
                float scale = (float) MAX_HEIGHT_PX / (float) source.getHeight();
                int newW = Math.max(1, Math.round(source.getWidth() * scale));
                scaled = Bitmap.createScaledBitmap(source, newW, MAX_HEIGHT_PX, true);
                if (scaled != source) source.recycle();
            } else {
                scaled = source;
            }
            scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, jpegOut);
            byte[] jpegBytes = jpegOut.toByteArray();
            String encoded = Base64.encodeToString(jpegBytes, Base64.NO_WRAP);
            Arrays.fill(jpegBytes, (byte) 0);
            return encoded;
        } finally {
            if (scaled != null && !scaled.isRecycled()) scaled.recycle();
            if (!source.isRecycled()) source.recycle();
            jpegOut.reset();
        }
    }

    private String encodeAndRecycle(byte[] rawPng) {
        Bitmap decoded = null;
        Bitmap scaled = null;
        ByteArrayOutputStream jpegOut = new ByteArrayOutputStream();
        try {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inPreferredConfig = Bitmap.Config.RGB_565;
            decoded = BitmapFactory.decodeByteArray(rawPng, 0, rawPng.length, opts);
            if (decoded == null) return "";

            if (decoded.getHeight() > MAX_HEIGHT_PX) {
                float scale = (float) MAX_HEIGHT_PX / (float) decoded.getHeight();
                int newW = Math.max(1, Math.round(decoded.getWidth() * scale));
                scaled = Bitmap.createScaledBitmap(decoded, newW, MAX_HEIGHT_PX, true);
                if (scaled != decoded) {
                    decoded.recycle();
                    decoded = null;
                }
            } else {
                scaled = decoded;
                decoded = null;
            }
            scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, jpegOut);
            byte[] jpegBytes = jpegOut.toByteArray();
            String encoded = Base64.encodeToString(jpegBytes, Base64.NO_WRAP);
            Arrays.fill(jpegBytes, (byte) 0);
            return encoded;
        } catch (Throwable ignored) {
            return "";
        } finally {
            if (decoded != null && !decoded.isRecycled()) decoded.recycle();
            if (scaled != null && !scaled.isRecycled()) scaled.recycle();
            jpegOut.reset();
        }
    }

    /**
     * Converts raw uiautomator XML output into a compact JSON array of visible interactive nodes.
     */
    public static String parseUiDumpXmlToJson(String xml) {
        if (xml == null || xml.trim().isEmpty()) return "[]";
        JSONArray arr = new JSONArray();
        Matcher nm = NODE_PATTERN.matcher(xml);
        while (nm.find() && arr.length() < 80) {
            String attrs = nm.group(1);
            String text = "";
            String desc = "";
            String resId = "";
            String boundsRaw = "";
            boolean clickable = false;

            Matcher am = ATTR_PATTERN.matcher(attrs);
            while (am.find()) {
                String k = am.group(1);
                String v = am.group(2);
                switch (k) {
                    case "text":
                        text = v;
                        break;
                    case "content-desc":
                        desc = v;
                        break;
                    case "resource-id":
                        resId = v;
                        break;
                    case "bounds":
                        boundsRaw = v;
                        break;
                    case "clickable":
                        clickable = "true".equalsIgnoreCase(v);
                        break;
                    default:
                        break;
                }
            }

            if (!clickable && text.isEmpty() && desc.isEmpty()) continue;
            Matcher bm = BOUNDS_PATTERN.matcher(boundsRaw);
            if (!bm.find()) continue;
            try {
                int l = Integer.parseInt(bm.group(1));
                int t = Integer.parseInt(bm.group(2));
                int r = Integer.parseInt(bm.group(3));
                int b = Integer.parseInt(bm.group(4));
                if (r <= l || b <= t) continue;
                JSONObject o = new JSONObject();
                if (!text.isEmpty()) o.put("t", text);
                if (!desc.isEmpty()) o.put("d", desc);
                if (!resId.isEmpty()) o.put("id", resId);
                o.put("c", clickable);
                o.put("b", new JSONArray().put(l).put(t).put(r).put(b));
                arr.put(o);
            } catch (Exception ignored) {
            }
        }
        return arr.toString();
    }
}
