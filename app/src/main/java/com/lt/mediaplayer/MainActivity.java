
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
import android.util.Log;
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
    private static final String TAG = "LTMediaPlayer";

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
        getWindow().addFlags(
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        );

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

        webView.addJavascriptInterface(
                new AndroidBridge(), "AndroidBridge"
        );

        rootLayout.addView(webView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
        ));

        webView.loadUrl("file:///android_asset/index.html");
    }

    private boolean hasVideoPermission() {
        String permission;

        if (Build.VERSION.SDK_INT >= 33) {
            permission = Manifest.permission.READ_MEDIA_VIDEO;
        } else {
            permission = Manifest.permission.READ_EXTERNAL_STORAGE;
        }

        return ContextCompat.checkSelfPermission(this, permission)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void requestVideoPermission() {
        String permission = Build.VERSION.SDK_INT >= 33
                ? Manifest.permission.READ_MEDIA_VIDEO
                : Manifest.permission.READ_EXTERNAL_STORAGE;

        ActivityCompat.requestPermissions(
                this,
                new String[]{permission},
                REQUEST_MEDIA_PERMISSION
        );
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode,
            @NonNull String[] permissions,
            @NonNull int[] grantResults
    ) {
        super.onRequestPermissionsResult(
                requestCode, permissions, grantResults
        );

        if (requestCode == REQUEST_MEDIA_PERMISSION) {
            if (grantResults.length > 0 &&
                    grantResults[0] == PackageManager.PERMISSION_GRANTED) {

                loadDeviceVideosIfNeeded();

            } else {
                Toast.makeText(
                        this,
                        "वीडियो दिखाने के लिए अनुमति दें।",
                        Toast.LENGTH_LONG
                ).show();
            }
        }
    }

    private void loadDeviceVideosIfNeeded() {
        if (webView != null && !playerOpen) {
            webView.postDelayed(() -> {
                if (webView != null && !playerOpen) {
                    webView.evaluateJavascript(
                            "if(window.loadDeviceVideos){loadDeviceVideos();}",
                            null
                    );
                }
            }, 350);
        }
    }

    private JSONArray getVideos() {
        JSONArray result = new JSONArray();

        if (!hasVideoPermission()) return result;

        Uri collection =
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI;

        String[] projection = {
                MediaStore.Video.Media._ID,
                MediaStore.Video.Media.DISPLAY_NAME,
                MediaStore.Video.Media.DURATION
        };

        String sortOrder =
                MediaStore.Video.Media.DATE_ADDED + " DESC";

        try (Cursor cursor = getContentResolver().query(
                collection, projection, null, null, sortOrder
        )) {

            if (cursor != null) {
                int idColumn = cursor.getColumnIndexOrThrow(
                        MediaStore.Video.Media._ID
                );

                int nameColumn = cursor.getColumnIndexOrThrow(
                        MediaStore.Video.Media.DISPLAY_NAME
                );

                int durationColumn = cursor.getColumnIndexOrThrow(
                        MediaStore.Video.Media.DURATION
                );

                while (cursor.moveToNext()) {
                    long id = cursor.getLong(idColumn);
                    String name = cursor.getString(nameColumn);
                    long durationMs = cursor.getLong(durationColumn);

                    Uri videoUri =
                            ContentUris.withAppendedId(collection, id);

                    JSONObject item = new JSONObject();

                    item.put("uri", videoUri.toString());
                    item.put(
                            "name",
                            name == null ? "Video" : name
                    );
                    item.put("duration", durationMs / 1000L);
                    item.put(
                            "thumbnail",
                            getThumbnailBase64(videoUri, id)
                    );

                    result.put(item);
                }
            }

        } catch (Exception e) {
            Log.e(TAG, "Video query failed", e);
        }

        return result;
    }

    private String getThumbnailBase64(Uri videoUri, long id) {
        Bitmap bitmap = null;

        try {
            if (Build.VERSION.SDK_INT >= 29) {
                bitmap = getContentResolver().loadThumbnail(
                        videoUri,
                        new android.util.Size(320, 200),
                        null
                );
            } else {
                bitmap = MediaStore.Video.Thumbnails.getThumbnail(
                        getContentResolver(),
                        id,
                        MediaStore.Video.Thumbnails.MINI_KIND,
                        null
                );
            }

            if (bitmap == null) return "";

            ByteArrayOutputStream output =
                    new ByteArrayOutputStream();

            bitmap.compress(
                    Bitmap.CompressFormat.JPEG,
                    68,
                    output
            );

            return Base64.encodeToString(
                    output.toByteArray(),
                    Base64.NO_WRAP
            );

        } catch (Exception e) {
            Log.e(TAG, "Thumbnail failed", e);
            return "";

        } finally {
            if (bitmap != null && !bitmap.isRecycled()) {
                bitmap.recycle();
            }
        }
    }

    // HTML से वीडियो चलाना
    private void playNativeVideo(String uriString, String title) {
        if (uriString == null || uriString.trim().isEmpty()) {
            Toast.makeText(
                    this,
                    "वीडियो का पता नहीं मिला।",
                    Toast.LENGTH_SHORT
            ).show();
            return;
        }

        try {
            openNativePlayer(Uri.parse(uriString));
        } catch (Exception e) {
            Log.e(TAG, "Video open failed", e);
            Toast.makeText(
                    this,
                    "वीडियो नहीं खुल पाया।",
                    Toast.LENGTH_LONG
            ).show();
        }
    }

    // Android Open With और Share से वीडियो URI प्राप्त करना
    private Uri getIncomingVideoUri(Intent intent) {
        if (intent == null) return null;

        String action = intent.getAction();

        if (Intent.ACTION_VIEW.equals(action)) {
            return intent.getData();
        }

        if (Intent.ACTION_SEND.equals(action)) {
            Uri uri = null;

            if (Build.VERSION.SDK_INT >= 33) {
                uri = intent.getParcelableExtra(
                        Intent.EXTRA_STREAM, Uri.class
                );
            } else {
                Object value = intent.getParcelableExtra(
                        Intent.EXTRA_STREAM
                );

                if (value instanceof Uri) {
                    uri = (Uri) value;
                }
            }

            if (uri == null && intent.getClipData() != null
                    && intent.getClipData().getItemCount() > 0) {
                uri = intent.getClipData().getItemAt(0).getUri();
            }

            return uri;
        }

        return null;
    }

    private void handleIncomingVideo(Intent intent) {
        Uri uri = getIncomingVideoUri(intent);

        if (uri != null) {
            openNativePlayer(uri);
        }
    }

    private void openNativePlayer(Uri uri) {
        if (uri == null) return;

        releasePlayer();

        playerOpen = true;
        landscape = false;

        setRequestedOrientation(
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        );

        showSystemBars();

        playerLayout = new FrameLayout(this);
        playerLayout.setBackgroundColor(
                android.graphics.Color.BLACK
        );

        playerView = new PlayerView(this);
        playerView.setUseController(true);
        playerView.setControllerAutoShow(true);
        playerView.setShowBuffering(
                PlayerView.SHOW_BUFFERING_WHEN_PLAYING
        );

        playerLayout.addView(
                playerView,
                new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                )
        );

        // एक ही Zoom / Portrait बटन
        zoomButton = new Button(this);
        zoomButton.setText("⛶ Zoom");
        zoomButton.setTextColor(
                android.graphics.Color.WHITE
        );
        zoomButton.setTextSize(13);
        zoomButton.setAllCaps(false);

        zoomButton.setBackgroundTintList(
                android.content.res.ColorStateList.valueOf(
                        0xDD263653
                )
        );

        zoomButton.setOnClickListener(v -> toggleZoom());

        FrameLayout.LayoutParams zoomParams =
                new FrameLayout.LayoutParams(
                        dp(104),
                        dp(48),
                        Gravity.BOTTOM | Gravity.END
                );

        zoomParams.setMargins(
                0, 0, dp(16), dp(76)
        );

        playerLayout.addView(zoomButton, zoomParams);

        rootLayout.removeAllViews();

        rootLayout.addView(
                playerLayout,
                new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                )
        );

        try {
            exoPlayer = new ExoPlayer.Builder(this).build();

            playerView.setPlayer(exoPlayer);

            exoPlayer.setMediaItem(
                    MediaItem.fromUri(uri)
            );

            exoPlayer.prepare();
            exoPlayer.play();

        } catch (Exception e) {
            Log.e(TAG, "ExoPlayer error", e);
            Toast.makeText(
                    this,
                    "इस वीडियो को चलाया नहीं जा सका।",
                    Toast.LENGTH_LONG
            ).show();

            closeNativePlayer();
        }
    }

    // Zoom दबाने पर Portrait / Landscape
    private void toggleZoom() {
        if (!playerOpen) return;

        landscape = !landscape;

        if (landscape) {
            setRequestedOrientation(
                    ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            );

            hideSystemBars();

            if (zoomButton != null) {
                zoomButton.setText("⛶ Portrait");
            }

        } else {
            setRequestedOrientation(
                    ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            );

            showSystemBars();

            if (zoomButton != null) {
                zoomButton.setText("⛶ Zoom");
            }
        }

        if (playerLayout != null) {
            playerLayout.requestLayout();
        }
    }

    private void hideSystemBars() {
        final View decor = getWindow().getDecorView();

        final int flags =
                View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;

        decor.setSystemUiVisibility(flags);
    }

    private void showSystemBars() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_VISIBLE
        );
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);

        if (playerOpen) {
            if (landscape) {
                hideSystemBars();
            } else {
                showSystemBars();
            }

            if (playerLayout != null) {
                playerLayout.requestLayout();
            }
        }
    }

    // Back दबाने पर वापस वीडियो लिस्ट
    private void closeNativePlayer() {
        if (!playerOpen) return;

        releasePlayer();

        playerOpen = false;
        landscape = false;

        setRequestedOrientation(
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        );

        showSystemBars();

        rootLayout.removeAllViews();

        if (webView != null) {
            rootLayout.addView(
                    webView,
                    new FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.MATCH_PARENT,
                            FrameLayout.LayoutParams.MATCH_PARENT
                    )
            );
        }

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

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIncomingVideo(intent);
    }

    private int dp(int value) {
        return (int) (
                value * getResources().getDisplayMetrics().density
                        + 0.5f
        );
    }

    private class AndroidBridge {

        @JavascriptInterface
        public String getVideosJson() {
            return getVideos().toString();
        }

        @JavascriptInterface
        public void playNativeVideo(String uri, String title) {
            runOnUiThread(() ->
                    MainActivity.this.playNativeVideo(uri, title)
            );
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

        getWindow().clearFlags(
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        );

        super.onDestroy();
    }
}
