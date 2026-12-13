
package com.lt.mediaplayer;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Build;
import android.Manifest;
import android.database.Cursor;
import android.provider.MediaStore;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebSettings;
import android.webkit.JavascriptInterface;
import android.view.WindowManager;
import android.content.ClipData;
import android.graphics.Bitmap;
import android.util.Size;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;

public class MainActivity extends Activity {

    private static final int FILE_CHOOSER_REQUEST = 4102;
    private static final int VIDEO_PERMISSION_REQUEST = 4103;

    private ValueCallback<Uri[]> filePathCallback;
    private WebView webView;
    private boolean isLandscape = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        getWindow().setStatusBarColor(android.graphics.Color.rgb(16, 21, 37));
        getWindow().setNavigationBarColor(android.graphics.Color.rgb(16, 21, 37));

        webView = new WebView(this);
        setContentView(webView);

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
            public boolean onShowFileChooser(
                    WebView view,
                    ValueCallback<Uri[]> callback,
                    FileChooserParams params) {

                if (filePathCallback != null) {
                    filePathCallback.onReceiveValue(null);
                }

                filePathCallback = callback;

                String mimeType = "*/*";
                String[] acceptTypes = params.getAcceptTypes();

                if (acceptTypes != null) {
                    for (String type : acceptTypes) {
                        if (type != null && type.contains("video")) {
                            mimeType = "video/*";
                            break;
                        } else if (type != null && type.contains("audio")) {
                            mimeType = "audio/*";
                        }
                    }
                }

                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType(mimeType);
                intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

                try {
                    startActivityForResult(intent, FILE_CHOOSER_REQUEST);
                } catch (Exception e) {
                    filePathCallback = null;
                    callback.onReceiveValue(null);
                    return false;
                }

                return true;
            }
        });

        webView.setBackgroundColor(android.graphics.Color.rgb(16, 21, 37));
        webView.loadUrl("file:///android_asset/index.html");

        requestVideoPermission();
    }

    private void requestVideoPermission() {
        if (Build.VERSION.SDK_INT >= 34) {
            if (checkSelfPermission(Manifest.permission.READ_MEDIA_VIDEO)
                    != PackageManager.PERMISSION_GRANTED
                    && checkSelfPermission(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                    != PackageManager.PERMISSION_GRANTED) {

                requestPermissions(new String[]{
                    Manifest.permission.READ_MEDIA_VIDEO,
                    Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
                }, VIDEO_PERMISSION_REQUEST);
            }
        } else if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission(Manifest.permission.READ_MEDIA_VIDEO)
                    != PackageManager.PERMISSION_GRANTED) {

                requestPermissions(new String[]{
                    Manifest.permission.READ_MEDIA_VIDEO
                }, VIDEO_PERMISSION_REQUEST);
            }
        } else if (Build.VERSION.SDK_INT >= 23) {
            if (checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE)
                    != PackageManager.PERMISSION_GRANTED) {

                requestPermissions(new String[]{
                    Manifest.permission.READ_EXTERNAL_STORAGE
                }, VIDEO_PERMISSION_REQUEST);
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

    private class AndroidBridge {

        @JavascriptInterface
        public String getVideosJson() {
            if (!hasVideoPermission()) {
                return "[]";
            }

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
                    projection,
                    null,
                    null,
                    MediaStore.Video.Media.DATE_ADDED + " DESC"
                );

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
                        long duration = cursor.getLong(durationColumn);

                        Uri videoUri = Uri.withAppendedPath(
                            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                            String.valueOf(id)
                        );

                        JSONObject item = new JSONObject();
                        item.put("name", name);
                        item.put("uri", videoUri.toString());
                        item.put("duration", duration);
                        item.put("thumbnail", getThumbnail(id, videoUri));

                        list.put(item);
                    }
                }

            } catch (Exception e) {
                e.printStackTrace();
            } finally {
                if (cursor != null) {
                    cursor.close();
                }
            }

            return list.toString();
        }

        private String getThumbnail(long id, Uri videoUri) {
            Bitmap bitmap = null;

            try {
                if (Build.VERSION.SDK_INT >= 29) {
                    bitmap = getContentResolver().loadThumbnail(
                        videoUri,
                        new Size(240, 135),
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

                if (bitmap == null) {
                    return "";
                }

                ByteArrayOutputStream output = new ByteArrayOutputStream();

                bitmap.compress(
                    Bitmap.CompressFormat.JPEG,
                    65,
                    output
                );

                return "data:image/jpeg;base64," +
                    android.util.Base64.encodeToString(
                        output.toByteArray(),
                        android.util.Base64.NO_WRAP
                    );

            } catch (Exception e) {
                return "";
            } finally {
                if (bitmap != null) {
                    bitmap.recycle();
                }
            }
        }

        @JavascriptInterface
        public void setLandscape(final boolean enabled) {
            runOnUiThread(() -> {
                isLandscape = enabled;

                setRequestedOrientation(
                    enabled
                        ? ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                        : ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                );

                if (enabled) {
                    getWindow().addFlags(
                        WindowManager.LayoutParams.FLAG_FULLSCREEN
                    );
                } else {
                    getWindow().clearFlags(
                        WindowManager.LayoutParams.FLAG_FULLSCREEN
                    );
                }
            });
        }
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode,
            String[] permissions,
            int[] grantResults) {

        super.onRequestPermissionsResult(
            requestCode,
            permissions,
            grantResults
        );

        if (requestCode == VIDEO_PERMISSION_REQUEST && webView != null) {
            webView.post(() -> webView.evaluateJavascript(
                "if(window.loadDeviceVideos){window.loadDeviceVideos();}",
                null
            ));
        }
    }

    @Override
    protected void onActivityResult(
            int requestCode,
            int resultCode,
            Intent data) {

        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == FILE_CHOOSER_REQUEST && filePathCallback != null) {
            Uri[] results = null;

            if (resultCode == RESULT_OK && data != null) {
                ClipData clipData = data.getClipData();

                if (clipData != null && clipData.getItemCount() > 0) {
                    results = new Uri[clipData.getItemCount()];

                    for (int i = 0; i < clipData.getItemCount(); i++) {
                        results[i] = clipData.getItemAt(i).getUri();
                    }

                } else if (data.getData() != null) {
                    results = new Uri[]{data.getData()};
                }
            }

            filePathCallback.onReceiveValue(results);
            filePathCallback = null;
        }
    }

    @Override
    public void onBackPressed() {
        if (isLandscape) {
            isLandscape = false;

            setRequestedOrientation(
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            );

            getWindow().clearFlags(
                WindowManager.LayoutParams.FLAG_FULLSCREEN
            );

            if (webView != null) {
                webView.evaluateJavascript(
                    "if(window.exitPlayerZoom){window.exitPlayerZoom();}",
                    null
                );
            }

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

        if (webView != null) {
            webView.destroy();
            webView = null;
        }

        super.onDestroy();
    }
}
