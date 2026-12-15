package com.together.app.media;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.*;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.View;
import android.view.WindowManager;
import android.widget.*;
import androidx.core.content.FileProvider;
import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.together.app.R;
import java.io.File;
import java.io.IOException;

public final class CameraActivity extends Activity {
    private File capture;
    private boolean captured, handedOff;
    private static final String[] FILTERS = {"Original", "Warm", "Black and white"};

    public static ColorFilter filter(int index) {
        if (index == 0) return null;
        ColorMatrix matrix = new ColorMatrix();
        if (index == 1) matrix.setScale(1.08f, 1f, .85f, 1f);
        else matrix.setSaturation(0);
        return new ColorMatrixColorFilter(matrix);
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        File dir = new File(getCacheDir(), "camera");
        if (state != null && state.getString("file") != null) {
            capture = new File(dir, state.getString("file"));
            captured = state.getBoolean("captured");
            if (captured) preview();
            return;
        }
        try {
            if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException();
            File[] stale = dir.listFiles();
            if (stale != null) for (File file : stale)
                if (file.lastModified() < System.currentTimeMillis() - 86400000L) file.delete();
            capture = File.createTempFile("capture-", ".jpg", dir);
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".camera", capture);
            Intent camera = new Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, uri);
            camera.setClipData(ClipData.newRawUri("Photo", uri));
            camera.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            startActivityForResult(camera, 1);
        } catch (IOException | RuntimeException error) {
            Toast.makeText(this, "Camera unavailable. Choose a photo from your phone.", Toast.LENGTH_LONG).show();
            finish();
        }
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (capture != null) state.putString("file", capture.getName());
        state.putBoolean("captured", captured);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != 1) return;
        if (result != RESULT_OK || capture == null) { finish(); return; }
        if (capture.length() == 0) {
            // Some camera apps return the image instead of filling EXTRA_OUTPUT.
            try {
                Uri returned = data == null ? null : data.getData();
                if (returned != null && "content".equals(returned.getScheme())
                        && !(getPackageName() + ".camera").equals(returned.getAuthority())) {
                    MediaFiles.prepare(this, returned, capture, false);
                } else {
                    Bitmap thumbnail = data == null ? null : data.getParcelableExtra("data");
                    if (thumbnail == null) throw new IOException();
                    try (java.io.FileOutputStream out = new java.io.FileOutputStream(capture)) {
                        if (!thumbnail.compress(Bitmap.CompressFormat.JPEG, 95, out)) throw new IOException();
                    }
                }
            } catch (Exception error) {
                Toast.makeText(this, "Camera returned no usable photo. Try Attach → Photo.", Toast.LENGTH_LONG).show();
                finish();
                return;
            }
        }
        captured = true;
        preview();
    }

    private void preview() {
        setContentView(R.layout.camera_preview);
        ImageView image = findViewById(R.id.preview);
        Glide.with(this).load(capture).override(900, 900).fitCenter()
                .diskCacheStrategy(DiskCacheStrategy.NONE).skipMemoryCache(true).into(image);
        Spinner effects = findViewById(R.id.effect);
        effects.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, FILTERS));
        effects.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onNothingSelected(AdapterView<?> parent) { }
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                image.setColorFilter(filter(position));
            }
        });
        findViewById(R.id.share_photo).setOnClickListener(v -> {
            if (image.getDrawable() == null) {
                Toast.makeText(this, "Wait for the preview, or go back and retake the photo.", Toast.LENGTH_SHORT).show();
                return;
            }
            Intent result = new Intent().putExtra("file", capture.getName())
                    .putExtra("filter", effects.getSelectedItemPosition())
                    .putExtra("room", getIntent().getStringExtra("room"));
            handedOff = true;
            setResult(RESULT_OK, result);
            finish();
        });
    }

    @Override protected void onDestroy() {
        if (isFinishing() && !handedOff && capture != null) capture.delete();
        super.onDestroy();
    }
}
