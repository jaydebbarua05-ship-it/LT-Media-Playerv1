
package com.lt.mediaplayer;

import android.app.Activity;
import android.content.Intent;
import android.content.ClipData;
import android.content.pm.ActivityInfo;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.media3.common.MediaItem;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;

import java.util.ArrayList;

public class MainActivity extends Activity {

    private static final int FILE_CHOOSER_REQUEST = 4101;

    private FrameLayout rootLayout;
    private WebView webView;
    private FrameLayout nativePlayerLayout;
    private PlayerView nativePlayerView;
    private ExoPlayer exoPlayer;
    private Button nativeZoomButton;

    private ValueCallback<Uri[]> filePathCallback;

    private boolean nativePlayerOpen = false;
    private boolean landscape = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        getWindow().addFlags(
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        );

        setRequestedOrientation(
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        );

        rootLayout = new FrameLayout(this);
        setContentView(rootLayout);

        setupWebView();
        handleIncomingMedia(getIntent());
    }

    private void setupWebView() {

        webView = new WebView(this);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(true);
        settings.setMediaPlaybackRequiresUserGesture(false);

        webView.setWebViewClient(new WebViewClient());

        webView.setWebChromeClient(new WebChromeClient() {

            @Override
            public boolean onShowFileChooser(
                WebView view,
                ValueCallback<Uri[]> callback,
                FileChooserParams params
            ) {

                if (filePathCallback != null) {
                    filePathCallback.onReceiveValue(null);
                }

                filePathCallback = callback;

                try {
                    Intent picker = new Intent(
                        Intent.ACTION_OPEN_DOCUMENT
                    );

                    picker.addCategory(
                        Intent.CATEGORY_OPENABLE
                    );

                    picker.setType("*/*");

                    String[] accepted = params.getAcceptTypes();

                    if (accepted != null && accepted.length > 0) {
                        ArrayList<String> types = new ArrayList<>();

                        for (String type : accepted) {
                            if (type != null && !type.trim().isEmpty()
                                && !type.startsWith(".")) {
                                types.add(type);
                            }
                        }

                        if (types.size() == 1) {
                            picker.setType(types.get(0));
                        } else if (!types.isEmpty()) {
                            picker.putExtra(
                                Intent.EXTRA_MIME_TYPES,
                                types.toArray(new String[0])
                            );
                        }
                    }

                    picker.putExtra(
                        Intent.EXTRA_ALLOW_MULTIPLE,
                        params.getMode() ==
                            FileChooserParams.MODE_OPEN_MULTIPLE
                    );

                    startActivityForResult(
                        picker,
                        FILE_CHOOSER_REQUEST
                    );

                    return true;

                } catch (Exception e) {

                    filePathCallback = null;

                    Toast.makeText(
                        MainActivity.this,
                        "फाइल चुनने में समस्या हुई।",
                        Toast.LENGTH_LONG
                    ).show();

                    return false;
                }
            }
        });

        webView.addJavascriptInterface(
            new AndroidBridge(),
            "AndroidBridge"
        );

        rootLayout.addView(
            webView,
            new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        );

        webView.loadUrl(
            "file:///android_asset/index.html"
        );
    }

    @Override
    protected void onActivityResult(
        int requestCode,
        int resultCode,
        @Nullable Intent data
    ) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == FILE_CHOOSER_REQUEST) {

            if (filePathCallback == null) return;

            Uri[] results = null;

            if (resultCode == RESULT_OK && data != null) {

                ClipData clipData = data.getClipData();

                if (clipData != null) {

                    int count = clipData.getItemCount();
                    results = new Uri[count];

                    for (int i = 0; i < count; i++) {
                        results[i] = clipData.getItemAt(i).getUri();
                    }

                } else if (data.getData() != null) {

                    results = new Uri[] {
                        data.getData()
                    };

                } else {

                    results = WebChromeClient.FileChooserParams
                        .parseResult(resultCode, data);
                }
            }

            filePathCallback.onReceiveValue(results);
            filePathCallback = null;
        }
    }

    private Uri getIncomingMediaUri(Intent intent) {

        if (intent == null) return null;

        String action = intent.getAction();

        if (Intent.ACTION_VIEW.equals(action)) {
            return intent.getData();
        }

        if (Intent.ACTION_SEND.equals(action)) {

            if (android.os.Build.VERSION.SDK_INT >= 33) {
                return intent.getParcelableExtra(
                    Intent.EXTRA_STREAM,
                    Uri.class
                );
            }

            Object stream = intent.getParcelableExtra(
                Intent.EXTRA_STREAM
            );

            if (stream instanceof Uri) {
                return (Uri) stream;
            }

            if (intent.getClipData() != null
                && intent.getClipData().getItemCount() > 0) {

                return intent.getClipData()
                    .getItemAt(0)
                    .getUri();
            }
        }

        return null;
    }

    private void handleIncomingMedia(Intent intent) {
        Uri uri = getIncomingMediaUri(intent);

        if (uri != null) {
            openNativePlayer(uri);
        }
    }

    private void openNativePlayer(Uri uri) {

        if (uri == null) return;

        releaseNativePlayer();

        nativePlayerOpen = true;
        landscape = false;

        setRequestedOrientation(
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        );

        showSystemBars();

        nativePlayerLayout = new FrameLayout(this);
        nativePlayerLayout.setBackgroundColor(
            android.graphics.Color.BLACK
        );

        nativePlayerView = new PlayerView(this);
        nativePlayerView.setUseController(true);
        nativePlayerView.setControllerAutoShow(true);
        nativePlayerView.setShowBuffering(
            PlayerView.SHOW_BUFFERING_WHEN_PLAYING
        );

        nativePlayerLayout.addView(
            nativePlayerView,
            new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        );

        nativeZoomButton = new Button(this);
        nativeZoomButton.setText("⛶ Zoom");
        nativeZoomButton.setAllCaps(false);
        nativeZoomButton.setTextColor(
            android.graphics.Color.WHITE
        );

        nativeZoomButton.setBackgroundTintList(
            android.content.res.ColorStateList.valueOf(
                0xDD263653
            )
        );

        nativeZoomButton.setOnClickListener(
            v -> toggleNativeZoom()
        );

        FrameLayout.LayoutParams buttonParams =
            new FrameLayout.LayoutParams(
                dp(104),
                dp(48),
                Gravity.BOTTOM | Gravity.END
            );

        buttonParams.setMargins(
            0, 0, dp(16), dp(76)
        );

        nativePlayerLayout.addView(
            nativeZoomButton,
            buttonParams
        );

        rootLayout.removeAllViews();

        rootLayout.addView(
            nativePlayerLayout,
            new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        );

        try {

            exoPlayer = new ExoPlayer.Builder(this).build();

            nativePlayerView.setPlayer(exoPlayer);

            exoPlayer.setMediaItem(
                MediaItem.fromUri(uri)
            );

            exoPlayer.prepare();
            exoPlayer.play();

        } catch (Exception e) {

            Toast.makeText(
                this,
                "यह मीडिया फ़ाइल नहीं चल पाई।",
                Toast.LENGTH_LONG
            ).show();

            closeNativePlayer();
        }
    }

    private void toggleNativeZoom() {

        setLandscapeMode(!landscape);

        if (nativeZoomButton != null) {
            nativeZoomButton.setText(
                landscape ? "⛶ Portrait" : "⛶ Zoom"
            );
        }
    }

    private void setLandscapeMode(boolean enabled) {

        landscape = enabled;

        setRequestedOrientation(
            enabled
                ? ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                : ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        );

        if (enabled) {
            hideSystemBars();
        } else {
            showSystemBars();
        }

        if (nativePlayerLayout != null) {
            nativePlayerLayout.requestLayout();
        }
    }

    private void hideSystemBars() {

        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_FULLSCREEN
            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        );
    }

    private void showSystemBars() {
        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_VISIBLE
        );
    }

    private void closeNativePlayer() {

        if (!nativePlayerOpen) return;

        releaseNativePlayer();

        nativePlayerOpen = false;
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
    }

    private void releaseNativePlayer() {

        if (nativePlayerView != null) {
            nativePlayerView.setPlayer(null);
            nativePlayerView = null;
        }

        if (exoPlayer != null) {
            exoPlayer.release();
            exoPlayer = null;
        }

        nativePlayerLayout = null;
        nativeZoomButton = null;
    }

    private int dp(int value) {
        return (int) (
            value * getResources()
                .getDisplayMetrics().density + 0.5f
        );
    }

    private class AndroidBridge {

        @JavascriptInterface
        public void setLandscape(boolean enabled) {

            runOnUiThread(() -> {

                if (!nativePlayerOpen) {
                    setLandscapeMode(enabled);
                }
            });
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIncomingMedia(intent);
    }

    @Override
    public void onBackPressed() {

        if (nativePlayerOpen) {
            closeNativePlayer();
            return;
        }

        if (landscape) {

            setLandscapeMode(false);

            if (webView != null) {
                webView.evaluateJavascript(
                    "if(window.exitZoomFromAndroid){window.exitZoomFromAndroid();}",
                    null
                );
            }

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

        if (filePathCallback != null) {
            filePathCallback.onReceiveValue(null);
            filePathCallback = null;
        }

        releaseNativePlayer();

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
