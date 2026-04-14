package com.greatbody.familyalbum;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ImageLoader {

    public interface Callback {
        void onLoaded(String url, Bitmap bitmap);

        void onError(String url, Exception exception);
    }

    private static final int CONNECT_TIMEOUT_MS = 10000;
    private static final int READ_TIMEOUT_MS = 15000;
    private static final int MAX_CACHE_SIZE_KB = 16 * 1024;

    private final LruCache<String, Bitmap> memoryCache;
    private final ExecutorService executorService;
    private final Handler mainHandler;
    private final File cacheDir;

    public ImageLoader(File cacheDir) {
        this.cacheDir = cacheDir;
        this.mainHandler = new Handler(Looper.getMainLooper());
        this.executorService = Executors.newSingleThreadExecutor();

        int maxMemoryKb = (int) (Runtime.getRuntime().maxMemory() / 1024L);
        int cacheSizeKb = Math.min(maxMemoryKb / 8, MAX_CACHE_SIZE_KB);
        this.memoryCache = new LruCache<String, Bitmap>(cacheSizeKb) {
            @Override
            protected int sizeOf(String key, Bitmap value) {
                return value.getByteCount() / 1024;
            }

            @Override
            protected void entryRemoved(boolean evicted, String key, Bitmap oldValue, Bitmap newValue) {
                if (evicted && oldValue != null && !oldValue.isRecycled()) {
                    oldValue.recycle();
                }
            }
        };
    }

    public void load(final String url, final int reqWidth, final int reqHeight, final Callback callback) {
        Bitmap cached = memoryCache.get(url);
        if (cached != null && !cached.isRecycled()) {
            callback.onLoaded(url, cached);
            return;
        }

        executorService.execute(new Runnable() {
            @Override
            public void run() {
                File tempFile = null;
                try {
                    tempFile = downloadToFile(url);
                    final Bitmap bitmap = decodeSampledBitmap(tempFile, reqWidth, reqHeight);
                    deleteSilently(tempFile);
                    if (bitmap == null) {
                        throw new IOException("Failed to decode bitmap for " + url);
                    }
                    memoryCache.put(url, bitmap);
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            callback.onLoaded(url, bitmap);
                        }
                    });
                } catch (final Exception exception) {
                    deleteSilently(tempFile);
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            callback.onError(url, exception);
                        }
                    });
                }
            }
        });
    }

    private File downloadToFile(String imageUrl) throws IOException {
        File tempFile = File.createTempFile("img_", ".tmp", cacheDir);
        HttpURLConnection connection = null;
        InputStream inputStream = null;
        FileOutputStream outputStream = null;
        try {
            URL url = new URL(imageUrl);
            connection = (HttpURLConnection) url.openConnection();
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setRequestMethod("GET");
            connection.setUseCaches(false);
            connection.setDoInput(true);

            int statusCode = connection.getResponseCode();
            if (statusCode < 200 || statusCode >= 300) {
                throw new IOException("HTTP " + statusCode + " for " + imageUrl);
            }

            inputStream = new BufferedInputStream(connection.getInputStream());
            outputStream = new FileOutputStream(tempFile);
            byte[] buffer = new byte[8192];
            int count;
            while ((count = inputStream.read(buffer)) != -1) {
                outputStream.write(buffer, 0, count);
            }
            outputStream.flush();
            return tempFile;
        } catch (IOException e) {
            deleteSilently(tempFile);
            throw e;
        } finally {
            if (outputStream != null) {
                try { outputStream.close(); } catch (IOException ignored) { }
            }
            if (inputStream != null) {
                try { inputStream.close(); } catch (IOException ignored) { }
            }
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private Bitmap decodeSampledBitmap(File file, int reqWidth, int reqHeight) {
        BitmapFactory.Options boundsOptions = new BitmapFactory.Options();
        boundsOptions.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getAbsolutePath(), boundsOptions);

        int sampleSize = calculateInSampleSize(boundsOptions, reqWidth, reqHeight);
        while (sampleSize <= 64) {
            try {
                BitmapFactory.Options decodeOptions = new BitmapFactory.Options();
                decodeOptions.inSampleSize = sampleSize;
                decodeOptions.inPreferredConfig = Bitmap.Config.RGB_565;
                return BitmapFactory.decodeFile(file.getAbsolutePath(), decodeOptions);
            } catch (OutOfMemoryError error) {
                sampleSize = sampleSize * 2;
            }
        }
        return null;
    }

    private int calculateInSampleSize(BitmapFactory.Options options, int reqWidth, int reqHeight) {
        int height = options.outHeight;
        int width = options.outWidth;
        int inSampleSize = 1;

        if (height > reqHeight || width > reqWidth) {
            while ((height / (inSampleSize * 2)) >= reqHeight || (width / (inSampleSize * 2)) >= reqWidth) {
                inSampleSize *= 2;
            }
        }
        return Math.max(1, inSampleSize);
    }

    private void deleteSilently(File file) {
        if (file != null && file.exists()) {
            file.delete();
        }
    }

    public void clear() {
        memoryCache.evictAll();
    }

    public void shutdown() {
        executorService.shutdownNow();
        clear();
    }
}
