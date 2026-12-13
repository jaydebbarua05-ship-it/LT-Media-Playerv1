package com.lt.mediaplayer;

import android.Manifest;
import android.app.Activity;
import android.content.ContentUris;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.media3.common.MediaItem;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;

public class MainActivity extends Activity {

    private static final int REQUEST_MEDIA_PERMISSION = 201;

    private WebView webView;
    private FrameLayout rootLayout;
    private FrameLayout playerLayout;
    private PlayerView playerView;
    private ExoPlayer exoPlayer;
    private Button zoomButton;

    private boolean playerOpen = false;
    private boolean landscape = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        rootLayout = new FrameLayout(this);
        setContentView(rootLayout);

        setupWebView();

        if (hasVideoPermission()) {
            loadDeviceVideosIfNeeded();
        } else {
            requestVideoPermission();
        }

        handleIncomingVideo(getIntent());
    }

    private void setupWebView() {
        webView = new WebView(this);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setMediaPlaybackRequiresUserGesture(false);

        webView.setWebViewClient(new WebViewClient());
        webView.setWebChromeClient(new WebChromeClient());
        webView.addJavascriptInterface(new AndroidBridge(), "AndroidBridge");

        rootLayout.addView(webView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
        ));

        webView.loadUrl("file:///android_asset/index.html");
    }

    private boolean hasVideoPermission() {
        if (Build.VERSION.SDK_INT >= 33) {
            return ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VIDEO)
                    == PackageManager.PERMISSION_GRANTED;
        } else {
            return ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE)
                    == PackageManager.PERMISSION_GRANTED;
        }
    }

    private void requestVideoPermission() {
        String permission = Build.VERSION.SDK_INT >= 33
                ? Manifest.permission.READ_MEDIA_VIDEO
                : Manifest.permission.READ_EXTERNAL_STORAGE;

        ActivityCompat.requestPermissions(this,
                new String[]{permission}, REQUEST_MEDIA_PERMISSION);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);

        if (requestCode == REQUEST_MEDIA_PERMISSION) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                loadDeviceVideosIfNeeded();
            } else {
                Toast.makeText(this, "वीडियो दिखाने के लिए अनुमति दें।", Toast.LENGTH_LONG).show();
            }
        }
    }

    private void loadDeviceVideosIfNeeded() {
        if (webView != null) {
            webView.postDelayed(() -> {
                if (webView != null) {
                    webView.evaluateJavascript("if(window.loadDeviceVideos){loadDeviceVideos();}", null);
                }
            }, 350);
        }
    }

    private JSONArray getVideos() {
        JSONArray result = new JSONArray();

        if (!hasVideoPermission()) return result;

        Uri collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
        String[] projection = {
                MediaStore.Video.Media._ID,
                MediaStore.Video.Media.DISPLAY_NAME,
                MediaStore.Video.Media.DURATION
        };
        String sortOrder = MediaStore.Video.Media.DATE_ADDED + " DESC";

        try (Cursor cursor = getContentResolver().query(
                collection, projection, null, null, sortOrder)) {

            if (cursor != null) {
                int idColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID);
                int nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME);
                int durationColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION);

                while (cursor.moveToNext()) {
                    long id = cursor.getLong(idColumn);
                    String name = cursor.getString(nameColumn);
                    long durationMs = cursor.getLong(durationColumn);
                    Uri videoUri = ContentUris.withAppendedId(collection, id);

                    JSONObject item = new JSONObject();
                    item.put("uri", videoUri.toString());
                    item.put("name", name == null ? "Video" : name);
                    item.put("duration", durationMs / 1000L);
                    item.put("thumbnail", getThumbnailBase64(videoUri, id));
                    result.put(item);
                }
            }
        } catch (Exception e) {
            android.util.Log.e("LTMediaPlayer", "Video query failed", e);
        }

        return result;
    }

    private String getThumbnailBase64(Uri videoUri, long id) {
        Bitmap bitmap = null;
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                bitmap = getContentResolver().loadThumbnail(
                        videoUri, new android.util.Size(320, 200), null);
            } else {
                bitmap = MediaStore.Video.Thumbnails.getThumbnail(
                        getContentResolver(), id,
                        MediaStore.Video.Thumbnails.MINI_KIND, null);
            }

            if (bitmap == null) return "";

            ByteArrayOutputStream output = new ByteArrayOutputStream();
            bitmap.compress(Bitmap.CompressFormat.JPEG, 68, output);
            return Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP);
        } catch (Exception e) {
            return "";
        } finally {
            if (bitmap != null && !bitmap.isRecycled()) bitmap.recycle();
        }
    }

    private void playNativeVideo(String uriString, String title) {
        if (uriString == null || uriString.trim().isEmpty()) {
            Toast.makeText(this, "वीडियो का पता नहीं मिला।", Toast.LENGTH_SHORT).show();
            return;
        }

        try {
            openNativePlayer(Uri.parse(uriString));
        } catch (Exception e) {
            Toast.makeText(this, "वीडियो नहीं खुल पाया।", Toast.LENGTH_LONG).show();
        }
    }

    private void openNativePlayer(Uri uri) {
        if (uri == null) return;

        releasePlayer();
        landscape = false;
        playerOpen = true;

        // हर वीडियो पहले Portrait में खुलेगा।
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        showSystemBars();

        playerLayout = new FrameLayout(this);
        playerLayout.setBackgroundColor(android.graphics.Color.BLACK);

        playerView = new PlayerView(this);
        playerView.setUseController(true);
        playerView.setControllerAutoShow(true);
        playerView.setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING);

        playerLayout.addView(playerView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
        ));

        // यही एक Zoom बटन Portrait/Landscape दोनों के लिए toggle होगा।
        zoomButton = new Button(this);
        zoomButton.setText("⛶ Zoom");
        zoomButton.setTextColor(android.graphics.Color.WHITE);
        zoomButton.setTextSize(13);
        zoomButton.setAllCaps(false);
        zoomButton.setBackgroundTintList(
                android.content.res.ColorStateList.valueOf(0xDD263653));
        zoomButton.setOnClickListener(v -> toggleZoom());

        FrameLayout.LayoutParams zoomParams = new FrameLayout.LayoutParams(
                dp(104), dp(48), Gravity.BOTTOM | Gravity.END);
        zoomParams.setMargins(0, 0, dp(16), dp(76));
        playerLayout.addView(zoomButton, zoomParams);

        rootLayout.removeAllViews();
        rootLayout.addView(playerLayout, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
        ));

        exoPlayer = new ExoPlayer.Builder(this).build();
        playerView.setPlayer(exoPlayer);
        exoPlayer.setMediaItem(MediaItem.fromUri(uri));
        exoPlayer.prepare();
        exoPlayer.play();
    }

    private void toggleZoom() {
        if (!playerOpen) return;

        landscape = !landscape;

        if (landscape) {
            // Landscape + पूरी स्क्रीन: Status bar और Navigation bar छिपेंगी।
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
            hideSystemBars();
            if (zoomButton != null) zoomButton.setText("⛶ Portrait");
        } else {
            // उसी बटन से वापस Portrait और सामान्य system bars।
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
            showSystemBars();
            if (zoomButton != null) zoomButton.setText("⛶ Zoom");
        }

        if (playerLayout != null) {
            playerLayout.requestLayout();
            playerLayout.post(this::applyCurrentScreenMode);
        }
    }

    private void applyCurrentScreenMode() {
        if (!playerOpen) return;
        if (landscape) hideSystemBars();
        else showSystemBars();
    }

    private void hideSystemBars() {
        final View decor = getWindow().getDecorView();
        int flags = View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;

        decor.setSystemUiVisibility(flags);
        decor.post(() -> decor.setSystemUiVisibility(flags));
    }

    private void showSystemBars() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        applyCurrentScreenMode();
        if (playerLayout != null) playerLayout.requestLayout();
    }

    private void closeNativePlayer() {
        if (!playerOpen) return;

        releasePlayer();
        playerOpen = false;
        landscape = false;

        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        showSystemBars();

        rootLayout.removeAllViews();
        rootLayout.addView(webView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
        ));

        loadDeviceVideosIfNeeded();
    }

    private void releasePlayer() {
        if (playerView != null) {
            playerView.setPlayer(null);
            playerView = null;
        }
        if (exoPlayer != null) {
            exoPlayer.release();
            exoPlayer = null;
        }
        zoomButton = null;
        playerLayout = null;
    }

    private void handleIncomingVideo(Intent intent) {
        if (intent == null) return;

        if (Intent.ACTION_VIEW.equals(intent.getAction()) && intent.getData() != null) {
            Uri uri = intent.getData();
            try {
                getContentResolver().takePersistableUriPermission(
                        uri, intent.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION
                                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION));
            } catch (Exception ignored) {
                // Temporary read permission may still be valid for this launch.
            }
            openNativePlayer(uri);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIncomingVideo(intent);
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private class AndroidBridge {
        @JavascriptInterface
        public String getVideosJson() {
            return getVideos().toString();
        }

        @JavascriptInterface
        public void playNativeVideo(String uri, String title) {
            runOnUiThread(() -> MainActivity.this.playNativeVideo(uri, title));
        }
    }

    @Override
    public void onBackPressed() {
        if (playerOpen) {
            closeNativePlayer();
            return;
        }

        if (webView != null && webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onDestroy() {
        releasePlayer();
        if (webView != null) {
            webView.destroy();
            webView = null;
        }
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        super.onDestroy();
    }
}
