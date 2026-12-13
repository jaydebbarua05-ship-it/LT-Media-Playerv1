package com.lt.mediaplayer;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.View;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.util.Size;

import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;

public class MainActivity extends Activity {

    private static final int FILE_CHOOSER_REQUEST = 4102;
    private static final int VIDEO_PERMISSION_REQUEST = 4103;
    private static final int NATIVE_VIDEO_PICKER_REQUEST = 4104;

    private FrameLayout rootLayout;
    private WebView webView;
    private PlayerView playerView;
    private ExoPlayer exoPlayer;
    private ValueCallback<Uri[]> filePathCallback;

    private boolean nativePlayerOpen = false;
    private int previousOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED;
    private int previousSystemUiVisibility = 0;
    private int previousWindowFlags = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        rootLayout = new FrameLayout(this);
        rootLayout.setBackgroundColor(android.graphics.Color.BLACK);
        setContentView(rootLayout);

        webView = new WebView(this);
        rootLayout.addView(webView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);

        webView.addJavascriptInterface(new AndroidBridge(), "AndroidBridge");
        webView.setWebViewClient(new WebViewClient());
        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view,
                    ValueCallback<Uri[]> callback,
                    FileChooserParams params) {
                if (filePathCallback != null) filePathCallback.onReceiveValue(null);
                filePathCallback = callback;

                String mimeType = "*/*";
                String[] types = params.getAcceptTypes();
                if (types != null) {
                    for (String type : types) {
                        if (type != null && type.startsWith("audio/")) {
                            mimeType = "audio/*";
                            break;
                        }
                    }
                }

                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType(mimeType);
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                try {
                    startActivityForResult(intent, FILE_CHOOSER_REQUEST);
                    return true;
                } catch (Exception e) {
                    filePathCallback = null;
                    callback.onReceiveValue(null);
                    return false;
                }
            }
        });

        webView.setBackgroundColor(android.graphics.Color.rgb(16, 21, 37));
        webView.loadUrl("file:///android_asset/index.html");

        requestVideoPermission();

        if (hasVideoPermission()) {
            webView.postDelayed(() -> loadDeviceVideosInWebView(), 350);
        }
    }

    private void loadDeviceVideosInWebView() {
        if (webView != null) {
            webView.evaluateJavascript(
                    "if(window.loadDeviceVideos){window.loadDeviceVideos();}", null);
        }
    }

    private void requestVideoPermission() {
        if (Build.VERSION.SDK_INT >= 34) {
            boolean full = checkSelfPermission(Manifest.permission.READ_MEDIA_VIDEO)
                    == PackageManager.PERMISSION_GRANTED;
            boolean selected = checkSelfPermission(
                    Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                    == PackageManager.PERMISSION_GRANTED;
            if (!full && !selected) {
                requestPermissions(new String[]{
                        Manifest.permission.READ_MEDIA_VIDEO,
                        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
                }, VIDEO_PERMISSION_REQUEST);
            }
        } else if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission(Manifest.permission.READ_MEDIA_VIDEO)
                    != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.READ_MEDIA_VIDEO},
                        VIDEO_PERMISSION_REQUEST);
            }
        } else if (Build.VERSION.SDK_INT >= 23) {
            if (checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE)
                    != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE},
                        VIDEO_PERMISSION_REQUEST);
            }
        }
    }

    private boolean hasVideoPermission() {
        if (Build.VERSION.SDK_INT >= 34) {
            return checkSelfPermission(Manifest.permission.READ_MEDIA_VIDEO)
                    == PackageManager.PERMISSION_GRANTED
                    || checkSelfPermission(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                    == PackageManager.PERMISSION_GRANTED;
        } else if (Build.VERSION.SDK_INT >= 33) {
            return checkSelfPermission(Manifest.permission.READ_MEDIA_VIDEO)
                    == PackageManager.PERMISSION_GRANTED;
        } else if (Build.VERSION.SDK_INT >= 23) {
            return checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE)
                    == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    // Open Android's document picker; the selected URI is played by Media3, not WebView.
    private void openNativeVideoPicker() {
        runOnUiThread(() -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("video/*");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            try {
                startActivityForResult(intent, NATIVE_VIDEO_PICKER_REQUEST);
            } catch (Exception e) {
                e.printStackTrace();
            }
        });
    }

    private void playNativeVideo(String uriString, String title) {
        runOnUiThread(() -> {
            Uri uri;
            try {
                uri = Uri.parse(uriString);
                if (uri == null) return;

                // Save the current window/orientation state only when entering the player.
                if (!nativePlayerOpen) {
                    previousOrientation = getRequestedOrientation();
                    previousSystemUiVisibility =
                            getWindow().getDecorView().getSystemUiVisibility();
                    previousWindowFlags = getWindow().getAttributes().flags;
                }

                releasePlayerOnly();

                webView.setVisibility(View.GONE);
                exoPlayer = new ExoPlayer.Builder(this).build();
                playerView = new PlayerView(this);
                playerView.setPlayer(exoPlayer);
                playerView.setUseController(true);
                playerView.setControllerAutoShow(true);
                playerView.setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING);
                playerView.setKeepContentOnPlayerReset(true);
                playerView.setBackgroundColor(android.graphics.Color.BLACK);
                playerView.setResizeMode(
                        androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT);

                rootLayout.addView(playerView, new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT));

                nativePlayerOpen = true;
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
                getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
                getWindow().getDecorView().setSystemUiVisibility(
                        View.SYSTEM_UI_FLAG_FULLSCREEN
                                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);

                exoPlayer.setMediaItem(MediaItem.fromUri(uri));
                exoPlayer.prepare();
                exoPlayer.play();
                playerView.setContentDescription(title == null ? "Video Player" : title);

            } catch (Exception e) {
                e.printStackTrace();
                closeNativePlayer();
            }
        });
    }

    private void releasePlayerOnly() {
        if (playerView != null) {
            playerView.setPlayer(null);
            rootLayout.removeView(playerView);
            playerView = null;
        }
        if (exoPlayer != null) {
            exoPlayer.release();
            exoPlayer = null;
        }
    }

    private void closeNativePlayer() {
        if (!nativePlayerOpen) return;

        releasePlayerOnly();
        nativePlayerOpen = false;

        getWindow().getDecorView().setSystemUiVisibility(previousSystemUiVisibility);
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.flags = (lp.flags & ~WindowManager.LayoutParams.FLAG_FULLSCREEN)
                | (previousWindowFlags & WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().setAttributes(lp);

        setRequestedOrientation(previousOrientation);

        if (webView != null) {
            webView.setVisibility(View.VISIBLE);
            webView.post(() -> loadDeviceVideosInWebView());
        }
    }

    private class AndroidBridge {
        @JavascriptInterface
        public void playNativeVideo(String uri, String title) {
            if (uri != null && !uri.trim().isEmpty()) {
                MainActivity.this.playNativeVideo(uri, title);
            }
        }

        @JavascriptInterface
        public void openNativeVideoPicker() {
            MainActivity.this.openNativeVideoPicker();
        }

        @JavascriptInterface
        public String getVideosJson() {
            if (!hasVideoPermission()) return "[]";

            JSONArray list = new JSONArray();
            Cursor cursor = null;
            try {
                String[] projection = {
                        MediaStore.Video.Media._ID,
                        MediaStore.Video.Media.DISPLAY_NAME,
                        MediaStore.Video.Media.DURATION
                };
                cursor = getContentResolver().query(
                        MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                        projection, null, null,
                        MediaStore.Video.Media.DATE_ADDED + " DESC");

                if (cursor != null) {
                    int idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID);
                    int nameCol = cursor.getColumnIndexOrThrow(
                            MediaStore.Video.Media.DISPLAY_NAME);
                    int durationCol = cursor.getColumnIndexOrThrow(
                            MediaStore.Video.Media.DURATION);

                    while (cursor.moveToNext()) {
                        long id = cursor.getLong(idCol);
                        String name = cursor.getString(nameCol);
                        long duration = cursor.getLong(durationCol);
                        Uri videoUri = Uri.withAppendedPath(
                                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                                String.valueOf(id));

                        JSONObject item = new JSONObject();
                        item.put("name", name == null ? "Video" : name);
                        item.put("uri", videoUri.toString());
                        item.put("duration", duration);
                        item.put("thumbnail", getThumbnail(id, videoUri));
                        list.put(item);
                    }
                }
            } catch (Exception e) {
                e.printStackTrace();
            } finally {
                if (cursor != null) cursor.close();
            }
            return list.toString();
        }

        private String getThumbnail(long id, Uri videoUri) {
            Bitmap bitmap = null;
            try {
                if (Build.VERSION.SDK_INT >= 29) {
                    bitmap = getContentResolver().loadThumbnail(
                            videoUri, new Size(240, 135), null);
                } else {
                    bitmap = MediaStore.Video.Thumbnails.getThumbnail(
                            getContentResolver(), id,
                            MediaStore.Video.Thumbnails.MINI_KIND, null);
                }
                if (bitmap == null) return "";

                ByteArrayOutputStream output = new ByteArrayOutputStream();
                bitmap.compress(Bitmap.CompressFormat.JPEG, 65, output);
                return "data:image/jpeg;base64," + android.util.Base64.encodeToString(
                        output.toByteArray(), android.util.Base64.NO_WRAP);
            } catch (Exception e) {
                return "";
            } finally {
                if (bitmap != null) bitmap.recycle();
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode,
            String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == VIDEO_PERMISSION_REQUEST) {
            loadDeviceVideosInWebView();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == NATIVE_VIDEO_PICKER_REQUEST) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                Uri uri = data.getData();
                try {
                    getContentResolver().takePersistableUriPermission(
                            uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                } catch (Exception ignored) {
                    // Some document providers do not offer persistable grants.
                }
                playNativeVideo(uri.toString(), "Video");
            }
            return;
        }

        if (requestCode == FILE_CHOOSER_REQUEST && filePathCallback != null) {
            Uri[] results = null;
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                results = new Uri[]{data.getData()};
            }
            filePathCallback.onReceiveValue(results);
            filePathCallback = null;
        }
    }

    @Override
    public void onBackPressed() {
        if (nativePlayerOpen) {
            closeNativePlayer();
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        if (filePathCallback != null) {
            filePathCallback.onReceiveValue(null);
            filePathCallback = null;
        }
        releasePlayerOnly();
        if (webView != null) {
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }
}
