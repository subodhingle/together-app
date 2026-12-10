package com.together.app.media;

import android.content.Context;
import android.graphics.*;
import android.media.MediaMetadataRetriever;
import android.media.MediaRecorder;
import android.net.Uri;
import android.provider.MediaStore;
import android.media.ThumbnailUtils;
import java.io.*;
import com.google.zxing.*;

public final class MediaFiles {
    private MediaFiles() { }

    public static void saveCapture(Context context, File source, File target, int effect) throws Exception {
        com.bumptech.glide.RequestManager loader = com.bumptech.glide.Glide.with(context.getApplicationContext());
        com.bumptech.glide.request.FutureTarget<Bitmap> request = loader.asBitmap().load(source)
                .disallowHardwareConfig().fitCenter().diskCacheStrategy(com.bumptech.glide.load.engine.DiskCacheStrategy.NONE)
                .skipMemoryCache(true).submit(1600, 1600);
        Bitmap filtered = null;
        try (OutputStream output = new FileOutputStream(target)) {
            Bitmap image = request.get();
            if (effect != 0) {
                filtered = Bitmap.createBitmap(image.getWidth(), image.getHeight(), Bitmap.Config.ARGB_8888);
                Paint paint = new Paint();
                paint.setColorFilter(CameraActivity.filter(effect));
                new Canvas(filtered).drawBitmap(image, null, new Rect(0, 0, image.getWidth(), image.getHeight()), paint);
                image = filtered;
            }
            if (!image.compress(Bitmap.CompressFormat.JPEG, 80, output)) throw new IOException("Cannot save photo");
        } catch (Exception error) {
            target.delete();
            throw error;
        } finally {
            if (filtered != null) filtered.recycle();
            loader.clear(request);
            source.delete();
        }
    }

    public static void prepare(Context context, Uri uri, File target, boolean video) throws Exception {
        try {
            if (video) {
                MediaMetadataRetriever metadata = new MediaMetadataRetriever();
                try {
                    metadata.setDataSource(context, uri);
                    int width = Integer.parseInt(metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
                    int height = Integer.parseInt(metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
                    long duration = Long.parseLong(metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
                    String mime = metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE);
                    if (duration > 60000 || Math.min(width, height) > 720 || Math.max(width, height) > 1280
                            || !"video/mp4".equals(mime)) {
                        throw new IOException("Choose an MP4 up to 720p and 60 seconds");
                    }
                } finally { metadata.release(); }
                try (InputStream input = context.getContentResolver().openInputStream(uri);
                     OutputStream output = new FileOutputStream(target)) {
                    byte[] buffer = new byte[16384];
                    int read;
                    int size = 0;
                    while ((read = input.read(buffer)) != -1) {
                        size += read;
                        if (size > 20000000) throw new IOException("Choose a video under 20 MB");
                        output.write(buffer, 0, read);
                    }
                }
            } else {
                Bitmap image = decode(context, uri, 1600);
                try (OutputStream output = new FileOutputStream(target)) {
                    if (!image.compress(Bitmap.CompressFormat.JPEG, 80, output)) throw new IOException("Image save failed");
                } finally { image.recycle(); }
            }
        } catch (Exception failure) {
            target.delete();
            throw failure;
        }
    }

    private static Bitmap decode(Context context, Uri uri, int limit) throws IOException {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        try (InputStream input = context.getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(input, null, options);
        }
        int edge = Math.max(options.outWidth, options.outHeight);
        if (edge <= 0) throw new IOException("Cannot read this image");
        options.inSampleSize = 1;
        while (edge / options.inSampleSize > limit * 2) options.inSampleSize *= 2;
        options.inJustDecodeBounds = false;
        Bitmap image;
        try (InputStream input = context.getContentResolver().openInputStream(uri)) {
            image = BitmapFactory.decodeStream(input, null, options);
        }
        if (image == null) throw new IOException("Cannot decode this image");
        int actual = Math.max(image.getWidth(), image.getHeight());
        if (actual <= limit) return image;
        Bitmap resized = Bitmap.createScaledBitmap(image, Math.max(1, image.getWidth() * limit / actual),
                Math.max(1, image.getHeight() * limit / actual), true);
        image.recycle();
        return resized;
    }

    public static Bitmap thumbnail(File video) {
        return ThumbnailUtils.createVideoThumbnail(video.getPath(), MediaStore.Video.Thumbnails.MICRO_KIND);
    }

    public static Bitmap qr(String code) throws WriterException {
        com.google.zxing.common.BitMatrix matrix = new MultiFormatWriter().encode(code, BarcodeFormat.QR_CODE, 240, 240);
        int[] pixels = new int[240 * 240];
        for (int y = 0; y < 240; y++) for (int x = 0; x < 240; x++)
            pixels[y * 240 + x] = matrix.get(x, y) ? Color.BLACK : Color.WHITE;
        return Bitmap.createBitmap(pixels, 240, 240, Bitmap.Config.ARGB_8888);
    }

    public static String scan(Context context, Uri uri) throws Exception {
        Bitmap image = decode(context, uri, 1000);
        try {
            int width = image.getWidth();
            int height = image.getHeight();
            int[] pixels = new int[width * height];
            image.getPixels(pixels, 0, width, 0, 0, width, height);
            RGBLuminanceSource source = new RGBLuminanceSource(width, height, pixels);
            return new MultiFormatReader().decode(new BinaryBitmap(new com.google.zxing.common.HybridBinarizer(source))).getText();
        } finally { image.recycle(); }
    }

    public static MediaRecorder recorder(File target, MediaRecorder.OnInfoListener listener) throws IOException {
        MediaRecorder recorder = new MediaRecorder();
        try {
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            recorder.setAudioChannels(1);
            recorder.setAudioSamplingRate(22050);
            recorder.setAudioEncodingBitRate(32000);
            recorder.setOutputFile(target.getAbsolutePath());
            recorder.setMaxDuration(120000);
            recorder.setOnInfoListener(listener);
            recorder.prepare();
            recorder.start();
            return recorder;
        } catch (RuntimeException | IOException failure) {
            recorder.release();
            target.delete();
            throw failure;
        }
    }
}
