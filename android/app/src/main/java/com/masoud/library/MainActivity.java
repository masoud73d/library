
package com.masoud.library;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Environment;
import android.os.StatFs;
import org.json.JSONObject;
import org.json.JSONArray;
import java.lang.reflect.Method;
import java.net.HttpURLConnection;
import java.net.URL;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.InputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileInputStream;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import androidx.core.content.FileProvider;
import android.os.Bundle;
import android.os.Build;
import android.os.Message;
import android.view.Window;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.CookieManager;
import android.webkit.WebResourceRequest;
import android.webkit.ValueCallback;
import android.webkit.JavascriptInterface;
import android.content.Intent;
import android.content.ActivityNotFoundException;
import android.net.Uri;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.webkit.GeolocationPermissions;
import android.webkit.PermissionRequest;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import java.util.Locale;
import androidx.webkit.WebViewAssetLoader;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;
import androidx.webkit.WebSettingsCompat;

public class MainActivity extends Activity {
    // Version-aware update banner release. Camera permission is bridged to Android runtime consent.

    private WebView webView;
    private WebView popupWebView;
    private TextToSpeech textToSpeech;
    private volatile boolean textToSpeechReady = false;
    private boolean nativeSpeechPaused = false;
    private String nativeSpeechText = "";
    private String nativeSpeechLanguage = "en";
    private volatile int nativeSpeechCharIndex = 0;
    private boolean offlineFallbackLoaded = false;
    private volatile boolean trustedLocalPageLoaded = false;
    private WebViewAssetLoader assetLoader;
    private ValueCallback<Uri[]> filePathCallback;
    private GeolocationPermissions.Callback pendingGeoCallback;
    private String pendingGeoOrigin;
    private PermissionRequest pendingCameraPermissionRequest;
    private PermissionRequest pendingMicrophonePermissionRequest;
    private static final int CAMERA_PERMISSION_REQUEST_CODE = 1003;
    private static final int MICROPHONE_PERMISSION_REQUEST_CODE = 1006;
    private static final int LOCATION_PERMISSION_REQUEST_CODE = 1002;
    private static final int CALENDAR_NOTIFICATION_PERMISSION_REQUEST_CODE = 1005;
    private boolean pendingCalendarNotificationEnable = false;
    private boolean pendingOpenWeatherFromWidget = false;
    private final ExecutorService updateDownloadExecutor = Executors.newSingleThreadExecutor();
    private volatile boolean updateDownloadCancelled = false;
    private volatile String updateDownloadStatus = "idle";
    private volatile String updateDownloadMessage = "";
    private volatile int updateDownloadProgress = 0;
    private volatile File downloadedUpdateFile = null;

    private static final int FILE_CHOOSER_REQUEST_CODE = 1001;
    private static final int KASBYAR_BACKUP_REQUEST_CODE = 1007;
    private byte[] pendingKasbyarBackupBytes;
    private String pendingKasbyarBackupName = "kasb-yar-backup.json";

    private static final String WEBSITE_URL =
            "https://masoud73d.github.io/library/";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Rebuild the persistent calendar notification using the current system appearance.
        LibraryCalendarNotification.refresh(this);
        Intent launchIntent = getIntent();
        pendingOpenWeatherFromWidget = launchIntent != null
                && "com.masoud.library.action.OPEN_WEATHER_FROM_WIDGET".equals(launchIntent.getAction());

        Window window = getWindow();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(true);
        }

        window.setStatusBarColor(0xFF160A06);
        window.setNavigationBarColor(0xFF160A06);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.setStatusBarContrastEnforced(false);
            window.setNavigationBarContrastEnforced(false);
        }

        webView = new WebView(this);
        webView.setBackgroundColor(0xFF160A06);
        setContentView(webView);
        // Keep the WebView hidden until the first-page cleanup is installed, preventing
        // the inherited night-mode control from flashing during initial rendering.
        webView.setVisibility(android.view.View.INVISIBLE);

        textToSpeech = new TextToSpeech(this, result -> {
            if (result == TextToSpeech.SUCCESS) {
                textToSpeechReady = true;
                textToSpeech.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String utteranceId) {
                        notifySpeechStatus("در حال خواندن متن با موتور گفتار اندروید…");
                    }
                    @Override public void onDone(String utteranceId) {
                        nativeSpeechPaused = false;
                        nativeSpeechCharIndex = 0;
                        nativeSpeechText = "";
                        notifySpeechStatus("خواندن متن تمام شد.");
                    }
                    @Override public void onRangeStart(String utteranceId, int start, int end, int frame) {
                        nativeSpeechCharIndex = Math.max(nativeSpeechCharIndex, end);
                    }
                    @Override public void onError(String utteranceId) {
                        notifySpeechStatus("موتور گفتار اندروید نتوانست متن را بخواند.");
                    }
                    @Override public void onError(String utteranceId, int errorCode) {
                        notifySpeechStatus("خواندن متن انجام نشد؛ موتور گفتار یا صدای زبان را بررسی کنید.");
                    }
                });
            } else {
                textToSpeechReady = false;
                notifySpeechStatus("موتور گفتار اندروید راه‌اندازی نشد. تنظیمات تبدیل نوشتار به گفتار گوشی را بررسی کنید.");
            }
        });

        assetLoader = new WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
                .build();

        WebSettings settings = webView.getSettings();

        // Preserve the carefully authored dark/light colors in bundled tools.
        // Android's automatic WebView darkening can invert native form controls
        // (especially select/dropdown text) and make them unreadable in phone dark mode.
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(settings, false);
        } else if (WebViewFeature.isFeatureSupported(WebViewFeature.FORCE_DARK)) {
            WebSettingsCompat.setForceDark(settings, WebSettingsCompat.FORCE_DARK_OFF);
        }

        settings.setJavaScriptEnabled(true);
        settings.setGeolocationEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);

        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(false);
        settings.setTextZoom(100);

        settings.setSupportZoom(false);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);

        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(true);

        settings.setJavaScriptCanOpenWindowsAutomatically(true);
        settings.setSupportMultipleWindows(true);

        // Keep WebView's cache for normal launches, but invalidate stale website
        // pages and assets once after each app update so published content appears.
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);
        invalidateWebViewCacheAfterAppUpdate();

        CookieManager cookieManager = CookieManager.getInstance();
        cookieManager.setAcceptCookie(true);
        cookieManager.setAcceptThirdPartyCookies(webView, false);

        webView.addJavascriptInterface(new AndroidBridge(), "AndroidApp");

        // Native speech uses an origin-scoped message bridge instead of JavaScriptInterface.
        // This lets us verify the sender origin and retain the official hosted/offline dictionary.
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            WebViewCompat.addWebMessageListener(
                    webView,
                    "LibrarySpeech",
                    new java.util.HashSet<>(java.util.Arrays.asList(
                            "https://masoud73d.github.io",
                            "https://appassets.androidplatform.net"
                    )),
                    (view, message, sourceOrigin, isMainFrame, replyProxy) -> {
                        if (!isTrustedSpeechMessageSource(view, sourceOrigin)) return;
                        try {
                            JSONObject request = new JSONObject(message.getData());
                            String action = request.optString("action", "");
                            AndroidBridge speechBridge = new AndroidBridge();
                            if ("speak".equals(action)) {
                                speechBridge.speakText(
                                        request.optString("text", ""),
                                        request.optString("language", "en")
                                );
                            } else if ("toggle".equals(action)) {
                                speechBridge.toggleSpeechPause();
                            } else if ("stop".equals(action)) {
                                speechBridge.stopSpeech();
                            }
                        } catch (Exception ignored) {
                            // Ignore malformed messages; never expose a native error to page content.
                        }
                    }
            );
        }

        webView.setWebViewClient(new WebViewClient() {

            @Override
            public android.webkit.WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                android.webkit.WebResourceResponse animalAsset = interceptPersistentAnimalAsset(request);
                if (animalAsset != null) return animalAsset;
                android.webkit.WebResourceResponse cachedImage = interceptPersistentImage(request);
                if (cachedImage != null) return cachedImage;
                return assetLoader.shouldInterceptRequest(request.getUrl());
            }

            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                if (view == webView) trustedLocalPageLoaded = isTrustedLocalOrigin(url);
                super.onPageStarted(view, url, favicon);
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request,
                    android.webkit.WebResourceError error) {
                if (request.isForMainFrame()
                        && request.getUrl() != null
                        && (request.getUrl().getScheme().equals("http")
                            || request.getUrl().getScheme().equals("https"))
                        && !offlineFallbackLoaded) {
                    offlineFallbackLoaded = true;
                    view.loadUrl("https://appassets.androidplatform.net/assets/offline/index.html");
                }
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                if (isLibraryWebsiteUrl(url)) offlineFallbackLoaded = false;
                if (view == webView) trustedLocalPageLoaded = isTrustedLocalOrigin(url);
                // The page's inline startup check can run before WebView calls onPageFinished,
                // when the native bridge intentionally rejects requests from an unverified page.
                // Re-run the updater only after the trusted origin has been recorded.
                if (view == webView && isTrustedLocalOrigin(url)) {
                    view.postDelayed(() -> {
                        if (view == webView && isTrustedLibraryPageLoaded()) {
                            view.evaluateJavascript(
                                    "(function(){if(typeof checkUpdateBanner==='function'){checkUpdateBanner();}})();",
                                    null);
                        }
                    }, 700);
                }
                if (view == webView && pendingOpenWeatherFromWidget && isTrustedLocalOrigin(url)) {
                    pendingOpenWeatherFromWidget = false;
                    view.evaluateJavascript("if(typeof openBook==='function'){openBook(15);}", null);
                }
                if (view == webView && isTrustedLocalOrigin(url)) {
                    view.evaluateJavascript("(function(){\nif(window.__libraryToolAboutFilterInstalled)return;\nwindow.__libraryToolAboutFilterInstalled=true;\nfunction hideLibraryNightOverlay(doc){\n if(!doc||!doc.documentElement)return;\n try{\n  doc.querySelectorAll('button,a,[role=button],input[type=button],input[type=submit]').forEach(function(el){\n   var label=String([el.innerText,el.textContent,el.getAttribute('aria-label'),el.getAttribute('title'),el.value].filter(Boolean).join(' ')).replace(/[\\s‌]+/g,'').toLowerCase();\n   if(label.indexOf('حالتشب')<0)return;\n   var node=el,overlay=null;\n   for(var depth=0;node&&depth<5;depth++,node=node.parentElement){\n    if(doc.defaultView.getComputedStyle(node).position==='fixed'){overlay=node;break;}\n   }\n   if(!overlay)return;\n   var bg=doc.defaultView.getComputedStyle(overlay).backgroundColor||'';\n   var rgb=bg.match(/rgba?\\((\\d+)[, ]+([\\d.]+)[, ]+([\\d.]+)/i);\n   var whiteSurface=!!rgb&&Number(rgb[1])>=215&&Number(rgb[2])>=215&&Number(rgb[3])>=215;\n   if(!whiteSurface)return;\n   overlay.dataset.libraryNightOverlayHidden='1';\n   overlay.style.setProperty('display','none','important');\n   overlay.setAttribute('aria-hidden','true');\n  });\n }catch(e){}\n}\nvar about=/دربارهمن|aboutme|aboutthedeveloper|aboutdeveloper/i;\nfunction normalizeAboutText(value){return String(value||'').replace(/[\\s‌]+/g,'').toLowerCase();}\nfunction hideMatches(doc){\n if(!doc||!doc.documentElement)return;\n hideLibraryNightOverlay(doc);\n try{\n  doc.querySelectorAll('button,a,[role=\"button\"],input[type=\"button\"],input[type=\"submit\"],[onclick]').forEach(function(el){\n   if(el.dataset.libraryAboutHidden)return;\n   var label=normalizeAboutText([el.innerText,el.textContent,el.getAttribute('aria-label'),el.getAttribute('title'),el.value].filter(Boolean).join(' '));\n   if(about.test(label)){\n    el.dataset.libraryAboutHidden='1';\n    el.style.setProperty('display','none','important');\n    el.setAttribute('aria-hidden','true');\n   }\n  });\n  doc.querySelectorAll('dialog,[role=\"dialog\"],[aria-modal=\"true\"],.modal,.modal-overlay').forEach(function(el){\n   if(el.dataset.libraryAboutHidden)return;\n   var label=normalizeAboutText((el.innerText||el.textContent||'').slice(0,1200));\n   if(about.test(label)){\n    el.dataset.libraryAboutHidden='1';\n    el.style.setProperty('display','none','important');\n    el.setAttribute('aria-hidden','true');\n   }\n  });\n  doc.querySelectorAll('iframe').forEach(function(frame){\n   if(frame.dataset.libraryAboutFilterBound)return;\n   frame.dataset.libraryAboutFilterBound='1';\n   frame.addEventListener('load',function(){try{hideMatches(frame.contentDocument);}catch(e){}});\n   try{if(frame.contentDocument)hideMatches(frame.contentDocument);}catch(e){}\n  });\n  if(!doc.documentElement.dataset.libraryAboutObserver){\n   doc.documentElement.dataset.libraryAboutObserver='1';\n   var aboutScanQueued=false;new MutationObserver(function(){if(aboutScanQueued)return;aboutScanQueued=true;setTimeout(function(){aboutScanQueued=false;hideMatches(doc);},300);}).observe(doc.documentElement,{childList:true,subtree:true});\n  }\n }catch(e){}\n}\nfunction scanFrames(){\n document.querySelectorAll('iframe').forEach(function(frame){\n  if(!frame.dataset.libraryAboutFilterBound){\n   frame.dataset.libraryAboutFilterBound='1';\n   frame.addEventListener('load',function(){try{if(frame.contentDocument)hideMatches(frame.contentDocument);}catch(e){}});\n  }\n  try{if(frame.contentDocument)hideMatches(frame.contentDocument);}catch(e){}\n });\n}\nscanFrames();\nvar frameScanQueued=false;new MutationObserver(function(){if(frameScanQueued)return;frameScanQueued=true;setTimeout(function(){frameScanQueued=false;scanFrames();},300);}).observe(document.documentElement,{childList:true,subtree:true});\n})();", value -> {
                    if (view == webView && view.getVisibility() != android.view.View.VISIBLE) {
                        view.setVisibility(android.view.View.VISIBLE);
                    }
                });
                }
            }

            @Override
            public boolean shouldOverrideUrlLoading(
                    WebView view,
                    WebResourceRequest request) {
                return handleUrl(request.getUrl());
            }

            @Override
            public boolean shouldOverrideUrlLoading(
                    WebView view,
                    String url) {
                return handleUrl(Uri.parse(url));
            }

            private boolean handleUrl(Uri uri) {
                if (uri == null) return true;
                if (isTrustedLocalOrigin(uri.toString()) || isLibraryWebsiteUrl(uri.toString())) return false;
                openExternalUrl(uri);
                return true;
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {

            // Bridge WebView camera permission requests to Android's runtime permission dialog.
            @Override
            public void onPermissionRequest(PermissionRequest request) {
                runOnUiThread(() -> {
                    Uri origin = request.getOrigin();
                    boolean trustedOrigin = isTrustedLocalPermissionOrigin(origin == null ? null : origin.toString());
                    boolean asksForCamera = false;
                    boolean asksForMicrophone = false;
                    String[] requestedResources = request.getResources();
                    for (String resource : requestedResources) {
                        if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(resource)) asksForCamera = true;
                        if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(resource)) asksForMicrophone = true;
                    }
                    boolean androidMicGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.M
                            || checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                            == android.content.pm.PackageManager.PERMISSION_GRANTED;
                    android.util.Log.i("LibraryMic", "onPermissionRequest origin="
                            + (origin == null ? "null" : origin.toString())
                            + " resources=" + java.util.Arrays.toString(requestedResources)
                            + " trusted=" + trustedOrigin
                            + " androidMicGranted=" + androidMicGranted
                            + " topUrl=" + (webView == null ? "null" : webView.getUrl()));

                    if (!trustedOrigin || (!asksForCamera && !asksForMicrophone)) {
                        android.util.Log.e("LibraryMic", "DENY: untrusted origin or unsupported resource");
                        request.deny();
                        return;
                    }

                    // Microphone access is granted only to trusted Library pages/assets
                    // and only after Android's explicit RECORD_AUDIO runtime consent.
                    if (asksForMicrophone) {
                        // The tuner requests audio capture only. Do not reject it merely
                        // because WebView reports an additional resource in the same request.
                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M
                                || checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                                == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                            android.util.Log.i("LibraryMic", "GRANT audio capture immediately");
                            request.grant(new String[]{PermissionRequest.RESOURCE_AUDIO_CAPTURE});
                        } else {
                            android.util.Log.i("LibraryMic", "REQUEST Android RECORD_AUDIO runtime permission");
                            if (pendingMicrophonePermissionRequest != null) {
                                pendingMicrophonePermissionRequest.deny();
                            }
                            pendingMicrophonePermissionRequest = request;
                            requestPermissions(
                                    new String[]{android.Manifest.permission.RECORD_AUDIO},
                                    MICROPHONE_PERMISSION_REQUEST_CODE
                            );
                        }
                        return;
                    }

                    if (asksForCamera && !asksForMicrophone) {
                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M
                                || checkSelfPermission(android.Manifest.permission.CAMERA)
                                == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                            request.grant(new String[]{PermissionRequest.RESOURCE_VIDEO_CAPTURE});
                        } else {
                            if (pendingCameraPermissionRequest != null) {
                                pendingCameraPermissionRequest.deny();
                            }
                            pendingCameraPermissionRequest = request;
                            requestPermissions(
                                    new String[]{android.Manifest.permission.CAMERA},
                                    CAMERA_PERMISSION_REQUEST_CODE
                            );
                        }
                        return;
                    }

                    request.deny();
                });
            }

            @Override
            public void onPermissionRequestCanceled(PermissionRequest request) {
                android.util.Log.w("LibraryMic", "WebView permission request canceled origin="
                        + (request.getOrigin() == null ? "null" : request.getOrigin().toString()));
                if (pendingCameraPermissionRequest == request) pendingCameraPermissionRequest = null;
                if (pendingMicrophonePermissionRequest == request) pendingMicrophonePermissionRequest = null;
            }

            // Allow the weather page to request Android location permission through WebView.
            @Override
            public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback callback) {
                if (!isTrustedLocalPermissionOrigin(origin)) {
                    callback.invoke(origin, false, false);
                    return;
                }
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M
                        || (checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
                        || checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED)) {
                    callback.invoke(origin, true, false);
                } else {
                    pendingGeoOrigin = origin;
                    pendingGeoCallback = callback;
                    requestPermissions(new String[]{android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION}, LOCATION_PERMISSION_REQUEST_CODE);
                }
            }

            @Override
            public boolean onCreateWindow(
                    WebView view,
                    boolean isDialog,
                    boolean isUserGesture,
                    Message resultMsg) {

                WebView popup = new WebView(MainActivity.this);
                popupWebView = popup;

                WebSettings popupSettings = popup.getSettings();
                popupSettings.setJavaScriptEnabled(true);
                popupSettings.setDomStorageEnabled(true);

                popup.setWebViewClient(new WebViewClient() {

                    @Override
                    public boolean shouldOverrideUrlLoading(
                            WebView view,
                            WebResourceRequest request) {

                        openExternalUrl(request.getUrl());
                        closePopup(view);
                        return true;
                    }

                    @Override
                    public boolean shouldOverrideUrlLoading(
                            WebView view,
                            String url) {

                        openExternalUrl(Uri.parse(url));
                        closePopup(view);
                        return true;
                    }
                });

                WebView.WebViewTransport transport =
                        (WebView.WebViewTransport) resultMsg.obj;

                transport.setWebView(popup);
                resultMsg.sendToTarget();

                return true;
            }

            @Override
            public void onCloseWindow(WebView window) {
                closePopup(window);
            }

            @Override
            public boolean onShowFileChooser(
                    WebView view,
                    ValueCallback<Uri[]> callback,
                    FileChooserParams params) {

                if (filePathCallback != null) {
                    filePathCallback.onReceiveValue(null);
                }

                filePathCallback = callback;

                try {
                    Intent intent = params.createIntent();

                    startActivityForResult(
                            intent,
                            FILE_CHOOSER_REQUEST_CODE
                    );

                    return true;

                } catch (ActivityNotFoundException e) {
                    filePathCallback.onReceiveValue(null);
                    filePathCallback = null;
                    return false;
                }
            }
        });

        offlineFallbackLoaded = true;
        webView.loadUrl("https://appassets.androidplatform.net/assets/offline/index.html");
    }

    // Persist image resources in app-private storage so photos remain available
    // across app launches and are not lost when WebView's own HTTP cache is cleared.
    private android.webkit.WebResourceResponse interceptPersistentImage(WebResourceRequest request) {
        if (request == null || !"GET".equalsIgnoreCase(request.getMethod())) return null;
        Uri uri = request.getUrl();
        if (uri == null || !"https".equalsIgnoreCase(uri.getScheme())) return null;

        String url = uri.toString();
        String accept = "";
        String fetchDestination = "";
        try {
            Map<String, String> requestHeaders = request.getRequestHeaders();
            if (requestHeaders != null) {
                for (Map.Entry<String, String> header : requestHeaders.entrySet()) {
                    if ("accept".equalsIgnoreCase(header.getKey())) {
                        accept = header.getValue() == null ? "" : header.getValue().toLowerCase(Locale.ROOT);
                    } else if ("sec-fetch-dest".equalsIgnoreCase(header.getKey())) {
                        fetchDestination = header.getValue() == null ? "" : header.getValue().toLowerCase(Locale.ROOT);
                    }
                }
            }
        } catch (Exception ignored) { }
        String path = uri.getPath() == null ? "" : uri.getPath().toLowerCase(Locale.ROOT);
        // WebView versions differ in which request headers they expose. Recognize
        // image requests through all three signals so extensionless image URLs
        // are persisted too, instead of being fetched again on every page render.
        boolean imageRequest = "image".equals(fetchDestination)
                || accept.contains("image/")
                || path.matches(".*\\.(png|jpe?g|webp|gif|avif|svg|bmp|ico)$");
        if (!imageRequest) return null;

        File cacheDir = new File(getFilesDir(), "persistent-image-cache");
        if (!cacheDir.exists() && !cacheDir.mkdirs()) return null;

        HttpURLConnection connection = null;
        File imageFile = null;
        File mimeFile = null;
        File tempFile = null;
        try {
            String key = sha256(url);
            imageFile = new File(cacheDir, key + ".img");
            mimeFile = new File(cacheDir, key + ".mime");

            if (imageFile.isFile() && imageFile.length() > 0 && mimeFile.isFile()) {
                String mime = readSmallTextFile(mimeFile);
                if (mime != null && mime.toLowerCase(Locale.ROOT).startsWith("image/")) {
                    imageFile.setLastModified(System.currentTimeMillis());
                    return persistentImageResponse(imageFile, mime);
                }
            }

            tempFile = new File(cacheDir, key + ".part");
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(18000);
            connection.setReadTimeout(60000);
            connection.setInstanceFollowRedirects(true);
            connection.setRequestProperty("Accept-Encoding", "identity");
            connection.setRequestProperty("Accept", "image/avif,image/webp,image/apng,image/svg+xml,image/*,*/*;q=0.8");
            connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36");

            int status = connection.getResponseCode();
            if (status < 200 || status >= 300) return null;
            String contentType = connection.getContentType();
            String mime = contentType == null ? "" : contentType.split(";")[0].trim().toLowerCase(Locale.ROOT);
            if (!mime.startsWith("image/")) return null;

            try (InputStream input = connection.getInputStream();
                 FileOutputStream output = new FileOutputStream(tempFile)) {
                byte[] buffer = new byte[16384];
                int count;
                while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
                output.getFD().sync();
            }
            if (!tempFile.isFile() || tempFile.length() == 0) return null;

            if (!tempFile.renameTo(imageFile)) {
                if (imageFile.exists()) imageFile.delete();
                if (!tempFile.renameTo(imageFile)) return null;
            }
            try (FileOutputStream output = new FileOutputStream(mimeFile)) {
                output.write(mime.getBytes(StandardCharsets.UTF_8));
                output.getFD().sync();
            }
            return persistentImageResponse(imageFile, mime);
        } catch (Exception ignored) {
            // Let WebView perform its regular request if a resource cannot be cached.
            return null;
        } finally {
            if (tempFile != null && tempFile.exists()) tempFile.delete();
            if (connection != null) connection.disconnect();
        }
    }

    private String readSmallTextFile(File file) {
        try (InputStream input = new FileInputStream(file);
             java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream()) {
            byte[] buffer = new byte[256];
            int count;
            while ((count = input.read(buffer)) != -1 && output.size() < 1024) output.write(buffer, 0, count);
            return new String(output.toByteArray(), StandardCharsets.UTF_8).trim();
        } catch (Exception ignored) {
            return null;
        }
    }

    private android.webkit.WebResourceResponse persistentImageResponse(File file, String mime) {
        try {
            Map<String, String> headers = new HashMap<>();
            headers.put("Access-Control-Allow-Origin", "*");
            headers.put("Access-Control-Allow-Methods", "GET, HEAD, OPTIONS");
            headers.put("Cache-Control", "public, max-age=31536000, immutable");
            headers.put("Content-Length", String.valueOf(file.length()));
            return new android.webkit.WebResourceResponse(
                    mime, null, 200, "OK", headers, new FileInputStream(file));
        } catch (Exception ignored) {
            return null;
        }
    }

    // Persist the animal 3D runtime and GLB files independently of WebView's
    // evictable HTTP cache. The first successful download needs connectivity;
    // later launches can serve the exact same assets without VPN or internet.
    private android.webkit.WebResourceResponse interceptPersistentAnimalAsset(WebResourceRequest request) {
        if (request == null || !"GET".equalsIgnoreCase(request.getMethod())) return null;
        Uri uri = request.getUrl();
        if (uri == null) return null;

        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        String path = uri.getPath() == null ? "" : uri.getPath();
        String sourceUrl = null;
        boolean modelRuntime = false;

        // Animal Encyclopedia is bundled with the offline library shell. Its
        // large GLB files and viewer runtime are fetched from GitHub Pages once,
        // then kept in app-private storage (not WebView's evictable HTTP cache).
        String offlineAnimalPrefix = "/assets/offline/tools/janevar-shenasi/";
        if ("https".equals(scheme)
                && "appassets.androidplatform.net".equals(host)
                && path.startsWith(offlineAnimalPrefix)) {
            String relative = path.substring(offlineAnimalPrefix.length());
            boolean localRuntime = "vendor/model-viewer.min.js".equals(relative);
            boolean localModel = relative.matches("models/[a-fA-F0-9]{64}\\.glb");
            if (localRuntime || localModel) {
                sourceUrl = "https://masoud73d.github.io/janevar-shenasi/" + relative;
                modelRuntime = localRuntime;
            }
        }

        // Backward compatibility for previously published animal pages that
        // still reference the original CDN URLs.
        if (sourceUrl == null && "https".equals(scheme)) {
            if ("cdn.jsdelivr.net".equals(host)
                    && "/npm/@google/model-viewer@4.4.0/dist/model-viewer.min.js".equals(path)) {
                sourceUrl = uri.toString();
                modelRuntime = true;
            } else if ("cdn.mint.gg".equals(host)
                    && path.matches("/owned-artifacts/[a-fA-F0-9]{62,64}")) {
                sourceUrl = uri.toString();
            }
        }
        if (sourceUrl == null) return null;

        File cacheDir = new File(getFilesDir(), "animal-model-cache");
        if (!cacheDir.exists() && !cacheDir.mkdirs()) return null;
        HttpURLConnection connection = null;
        File cachedFile = null;
        File tempFile = null;
        try {
            cachedFile = new File(cacheDir, sha256(sourceUrl));
            if (cachedFile.isFile() && cachedFile.length() > 0) {
                return animalAssetResponse(cachedFile, modelRuntime);
            }
            tempFile = new File(cacheDir, cachedFile.getName() + ".part");
            connection = (HttpURLConnection) new URL(sourceUrl).openConnection();
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(18000);
            connection.setReadTimeout(120000);
            connection.setInstanceFollowRedirects(true);
            connection.setRequestProperty("Accept-Encoding", "identity");
            connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36");
            int status = connection.getResponseCode();
            if (status < 200 || status >= 300) return null;

            try (InputStream input = connection.getInputStream();
                 FileOutputStream output = new FileOutputStream(tempFile)) {
                byte[] buffer = new byte[32768];
                int count;
                while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
                output.getFD().sync();
            }
            if (!tempFile.isFile() || tempFile.length() == 0) return null;
            if (!tempFile.renameTo(cachedFile)) {
                if (cachedFile.exists()) cachedFile.delete();
                if (!tempFile.renameTo(cachedFile)) return null;
            }
            return animalAssetResponse(cachedFile, modelRuntime);
        } catch (Exception ignored) {
            // If not cached yet and the network fetch fails, WebView may retry.
            return null;
        } finally {
            if (tempFile != null && tempFile.exists()) tempFile.delete();
            if (connection != null) connection.disconnect();
        }
    }

    private android.webkit.WebResourceResponse animalAssetResponse(File file, boolean modelRuntime) {
        try {
            Map<String, String> headers = new HashMap<>();
            headers.put("Access-Control-Allow-Origin", "*");
            headers.put("Access-Control-Allow-Methods", "GET, HEAD, OPTIONS");
            headers.put("Cache-Control", "public, max-age=31536000, immutable");
            headers.put("Content-Length", String.valueOf(file.length()));
            String mime = modelRuntime ? "application/javascript" : "model/gltf-binary";
            String encoding = modelRuntime ? "UTF-8" : null;
            return new android.webkit.WebResourceResponse(
                    mime, encoding, 200, "OK", headers, new FileInputStream(file));
        } catch (Exception ignored) {
            return null;
        }
    }

    private String sha256(String value) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(StandardCharsets.UTF_8));
        StringBuilder result = new StringBuilder(digest.length * 2);
        for (byte item : digest) result.append(String.format(Locale.ROOT, "%02x", item & 0xff));
        return result.toString();
    }

    private void invalidateWebViewCacheAfterAppUpdate() {
        try {
            String currentVersion = getPackageManager()
                    .getPackageInfo(getPackageName(), 0).versionName;
            android.content.SharedPreferences prefs = getSharedPreferences(
                    "library_webview_cache", MODE_PRIVATE);
            String previousVersion = prefs.getString("last_app_version", "");
            if (!currentVersion.equals(previousVersion)) {
                webView.clearCache(true);
                prefs.edit().putString("last_app_version", currentVersion).apply();
            }
        } catch (Exception ignored) {
            // A cache invalidation failure must never prevent the app from opening.
        }
    }

    private boolean isTrustedLocalOrigin(String rawUrl) {
        if (rawUrl == null) return false;
        try {
            Uri uri = Uri.parse(rawUrl);
            String path = uri.getPath();
            return "https".equalsIgnoreCase(uri.getScheme())
                    && "appassets.androidplatform.net".equalsIgnoreCase(uri.getHost())
                    && path != null && path.startsWith("/assets/offline/");
        } catch (Exception ignored) { return false; }
    }

    // Accept speech messages only from the official library host or packaged offline assets,
    // while the top-level WebView itself is on a trusted library page.
    private boolean isTrustedSpeechMessageSource(WebView view, Uri sourceOrigin) {
        if (view != webView || sourceOrigin == null) return false;
        if (!"https".equalsIgnoreCase(sourceOrigin.getScheme())) return false;
        String host = sourceOrigin.getHost();
        boolean trustedOrigin =
                "masoud73d.github.io".equalsIgnoreCase(host)
                || "appassets.androidplatform.net".equalsIgnoreCase(host);
        if (!trustedOrigin) return false;
        String topLevelUrl = view.getUrl();
        return isLibraryWebsiteUrl(topLevelUrl) || isTrustedLocalOrigin(topLevelUrl);
    }

    private boolean isTrustedLocalPermissionOrigin(String rawOrigin) {
        if (rawOrigin == null) return false;
        try {
            Uri uri = Uri.parse(rawOrigin);
            String path = uri.getPath();
            boolean https = "https".equalsIgnoreCase(uri.getScheme());

            // Hosted Library books (including /flashlight-dic/) share the
            // masoud73d.github.io origin. Grant camera access only while the
            // top-level WebView is the Library site itself.
            String topLevelUrl = webView == null ? null : webView.getUrl();
            boolean trustedHostedLibrary =
                    https
                    && "masoud73d.github.io".equalsIgnoreCase(uri.getHost())
                    && isLibraryWebsiteUrl(topLevelUrl);

            // The music academy runs as a same-WebView iframe inside the Library app.
            // Trust its microphone origin only while the top-level page is the Library.
            boolean trustedMusicAcademy =
                    https
                    && "masoud73d.github.io".equalsIgnoreCase(uri.getHost())
                    && "/music-academy-/".equals(path)
                    && isLibraryWebsiteUrl(topLevelUrl);

            // Packaged offline pages are also allowed, but only inside the
            // appassets offline directory.
            boolean trustedAssetHost = https
                    && "appassets.androidplatform.net".equalsIgnoreCase(uri.getHost());
            boolean trustedAssetPath = path == null || path.isEmpty() || "/".equals(path)
                    || path.startsWith("/assets/offline/");
            return trustedHostedLibrary || trustedMusicAcademy || (trustedAssetHost && trustedAssetPath);
        } catch (Exception ignored) { return false; }
    }

    private boolean isLibraryWebsiteUrl(String rawUrl) {
        if (rawUrl == null) return false;
        try {
            Uri uri = Uri.parse(rawUrl);
            String path = uri.getPath();
            return "https".equalsIgnoreCase(uri.getScheme())
                    && "masoud73d.github.io".equalsIgnoreCase(uri.getHost())
                    && path != null && (path.equals("/library") || path.startsWith("/library/"));
        } catch (Exception ignored) { return false; }
    }

    private void notifyKasbyarBackupResult(boolean success, String message) {
        runOnUiThread(() -> {
            if (webView == null) return;
            String safe = JSONObject.quote(message == null ? "" : message);
            String script = "(function(){var m=" + safe + ";try{"
                    + "var f=document.getElementById('appFrame');"
                    + "if(f&&f.contentWindow&&typeof f.contentWindow.toast==='function')f.contentWindow.toast(m);"
                    + "else if(typeof window.toast==='function')window.toast(m);"
                    + "}catch(e){}})();";
            webView.evaluateJavascript(script, null);
        });
    }

    private boolean isTrustedLibraryPageLoaded() {
        if (trustedLocalPageLoaded) return true;
        WebView current = webView;
        return current != null && isLibraryWebsiteUrl(current.getUrl());
    }

    private boolean isNetworkAvailable() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            Network active = cm.getActiveNetwork();
            if (active == null) return false;
            NetworkCapabilities caps = cm.getNetworkCapabilities(active);
            return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
        } catch (Exception e) {
            return false;
        }
    }

    private void openExternalUrl(Uri uri) {
        if (uri == null) {
            return;
        }

        String scheme = uri.getScheme();

        if (scheme == null) return;

        try {
            if ("mailto".equalsIgnoreCase(scheme)) {
                // Open the user's installed email app directly in compose mode.
                Intent emailIntent = new Intent(Intent.ACTION_SENDTO, uri);
                startActivity(emailIntent);
                return;
            }

            if ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme)) {
                Intent intent = new Intent(Intent.ACTION_VIEW, uri);
                startActivity(intent);
            }
        } catch (android.content.ActivityNotFoundException e) {
            // No email/browser handler is installed; keep the app stable.
            e.printStackTrace();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void closePopup(WebView popup) {
        if (popup != null) {
            popup.stopLoading();
            popup.setWebViewClient(null);
            popup.destroy();
        }

        if (popupWebView == popup) {
            popupWebView = null;
        }
    }

    // Read-only Android device information bridge for the system information tool.
    private String readSystemProperty(String key) {
        try {
            Class<?> systemProperties = Class.forName("android.os.SystemProperties");
            Method get = systemProperties.getMethod("get", String.class);
            Object value = get.invoke(null, key);
            return value == null ? "" : String.valueOf(value);
        } catch (Exception ignored) {
            return "";
        }
    }

    private void startNativeSpeechFromOffset() {
        if (textToSpeech == null || !textToSpeechReady || nativeSpeechText == null) return;
        int offset = Math.min(nativeSpeechCharIndex, nativeSpeechText.length());
        String remaining = nativeSpeechText.substring(offset);
        if (remaining.trim().isEmpty()) {
            nativeSpeechPaused = false;
            notifySpeechStatus("خواندن متن تمام شد.");
            return;
        }
        int result = textToSpeech.speak(remaining, TextToSpeech.QUEUE_FLUSH, null,
                "library-speech-" + System.currentTimeMillis());
        if (result == TextToSpeech.ERROR) notifySpeechStatus("موتور گفتار نتوانست پخش را شروع کند.");
    }

    private void notifySpeechStatus(String message) {
        runOnUiThread(() -> {
            if (webView != null) {
                String safe = JSONObject.quote(message == null ? "" : message);
                String script = "(function(){var m=" + safe
                        + ";if(window.LibrarySpeechStatus)window.LibrarySpeechStatus(m);"
                        + "document.querySelectorAll('iframe').forEach(function(frame){"
                        + "try{if(frame.contentWindow&&frame.contentWindow.LibrarySpeechStatus)"
                        + "frame.contentWindow.LibrarySpeechStatus(m);}catch(e){}});})();";
                webView.evaluateJavascript(script, null);
            }
        });
    }

    private class AndroidBridge {

        @JavascriptInterface
        public void saveKasbyarBackup(String base64, String filename) {
            if (!isTrustedLibraryPageLoaded() || base64 == null || base64.length() > 28_000_000) {
                notifyKasbyarBackupResult(false, "درخواست ذخیره فایل معتبر نیست.");
                return;
            }
            runOnUiThread(() -> {
                try {
                    byte[] bytes = android.util.Base64.decode(base64, android.util.Base64.DEFAULT);
                    if (bytes.length == 0 || bytes.length > 20 * 1024 * 1024) {
                        notifyKasbyarBackupResult(false, "حجم فایل پشتیبان نامعتبر است.");
                        return;
                    }
                    pendingKasbyarBackupBytes = bytes;
                    String safeName = (filename == null ? "kasb-yar-backup.json" : filename)
                            .replaceAll("[^A-Za-z0-9._-]", "_");
                    if (!safeName.toLowerCase(Locale.ROOT).endsWith(".json")) safeName += ".json";
                    pendingKasbyarBackupName = safeName;
                    Intent create = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    create.addCategory(Intent.CATEGORY_OPENABLE);
                    create.setType("application/json");
                    create.putExtra(Intent.EXTRA_TITLE, pendingKasbyarBackupName);
                    startActivityForResult(create, KASBYAR_BACKUP_REQUEST_CODE);
                } catch (Exception error) {
                    pendingKasbyarBackupBytes = null;
                    notifyKasbyarBackupResult(false, "باز کردن محل ذخیره فایل ممکن نشد.");
                }
            });
        }

        public void speakText(String text, String languageTag) {
            if (text == null || text.trim().isEmpty()) {
                notifySpeechStatus("متنی برای خواندن وجود ندارد.");
                return;
            }
            runOnUiThread(() -> {
                if (textToSpeech == null || !textToSpeechReady) {
                    notifySpeechStatus("موتور گفتار اندروید هنوز آماده نیست؛ چند لحظه دیگر دوباره امتحان کنید.");
                    return;
                }
                try {
                    String tag = (languageTag == null || languageTag.trim().isEmpty()) ? "en" : languageTag.trim();
                    if ("zh".equalsIgnoreCase(tag)) tag = "zh-CN";
                    Locale requestedLocale = Locale.forLanguageTag(tag);
                    // Set the requested language first; never keep the previous language active.
                    int languageResult = textToSpeech.setLanguage(requestedLocale);
                    if (languageResult == TextToSpeech.LANG_MISSING_DATA
                            || languageResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                        notifySpeechStatus("صدای این زبان روی گوشی در دسترس نیست. بسته گفتاری همین زبان را در تنظیمات اندروید نصب کنید.");
                        return;
                    }
                    Voice selectedVoice = null;
                    boolean selectedOnlineVoice = false;
                    java.util.Set<Voice> voices = textToSpeech.getVoices();
                    if (voices != null) {
                        for (Voice voice : voices) {
                            if (voice == null || voice.getLocale() == null
                                    || !voice.getLocale().getLanguage().equalsIgnoreCase(requestedLocale.getLanguage())) continue;
                            if (!voice.isNetworkConnectionRequired()) {
                                selectedVoice = voice;
                                break;
                            }
                            if (selectedVoice == null) {
                                selectedVoice = voice;
                                selectedOnlineVoice = true;
                            }
                        }
                    }
                    if (selectedVoice != null) {
                        if (selectedOnlineVoice && !MainActivity.this.isNetworkAvailable()) {
                            notifySpeechStatus("صدای آفلاین این زبان پیدا نشد و برای صدای آنلاین باید اینترنت وصل باشد.");
                            return;
                        }
                        int voiceResult = textToSpeech.setVoice(selectedVoice);
                        if (voiceResult == TextToSpeech.ERROR) {
                            notifySpeechStatus("صدای انتخاب‌شده برای این زبان قابل استفاده نیست؛ بسته گفتاری زبان را بررسی کنید.");
                            return;
                        }
                    }
                    nativeSpeechPaused = false;
                    nativeSpeechText = text;
                    nativeSpeechLanguage = tag;
                    nativeSpeechCharIndex = 0;
                    int result = textToSpeech.speak(nativeSpeechText, TextToSpeech.QUEUE_FLUSH, null,
                            "library-speech-" + System.currentTimeMillis());
                    if (result == TextToSpeech.ERROR) {
                        notifySpeechStatus("موتور گفتار نتوانست پخش را شروع کند.");
                    } else if (selectedVoice != null) {
                        notifySpeechStatus(selectedOnlineVoice
                                ? "در حال استفاده از صدای آنلاین اندروید…"
                                : "در حال استفاده از صدای آفلاین اندروید…");
                    } else {
                        notifySpeechStatus("در حال خواندن متن با صدای انتخاب‌شده اندروید…");
                    }
                } catch (Exception error) {
                    notifySpeechStatus("خطا در راه‌اندازی خواندن متن: " + error.getClass().getSimpleName());
                }
            });
        }

        public void toggleSpeechPause() {
            runOnUiThread(() -> {
                if (textToSpeech == null || !textToSpeechReady) return;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    if (nativeSpeechPaused) {
                        nativeSpeechPaused = false;
                        startNativeSpeechFromOffset();
                        notifySpeechStatus("خواندن متن ادامه پیدا کرد.");
                    } else if (textToSpeech.isSpeaking()) {
                        textToSpeech.stop();
                        nativeSpeechPaused = true;
                        notifySpeechStatus("خواندن متن موقتاً مکث شد.");
                    } else {
                        notifySpeechStatus("در حال حاضر متنی برای مکث وجود ندارد.");
                    }
                } else {
                    notifySpeechStatus("مکث در این نسخه اندروید پشتیبانی نمی‌شود؛ می‌توانید خواندن را متوقف کنید.");
                }
            });
        }

        public void stopSpeech() {
            runOnUiThread(() -> {
                if (textToSpeech != null && textToSpeechReady) textToSpeech.stop();
                nativeSpeechPaused = false;
                nativeSpeechText = "";
                nativeSpeechCharIndex = 0;
                notifySpeechStatus("خواندن متن متوقف شد.");
            });
        }

        @JavascriptInterface
        public boolean scheduleLibraryAlarm(String alarmId, long triggerAtMillis, String label) {
            if (!isTrustedLibraryPageLoaded()) return false;
            if (alarmId == null || alarmId.trim().isEmpty()) return false;
            LibraryAlarmScheduler.schedule(MainActivity.this, alarmId.trim(), triggerAtMillis, label);
            return triggerAtMillis > System.currentTimeMillis();
        }

        @JavascriptInterface
        public void cancelLibraryAlarm(String alarmId) {
            if (!isTrustedLibraryPageLoaded()) return;
            LibraryAlarmScheduler.cancel(MainActivity.this, alarmId);
        }

        @JavascriptInterface
        public boolean isCalendarDateNotificationEnabled() {
            if (!isTrustedLibraryPageLoaded()) return false;
            return LibraryCalendarNotification.isEnabled(MainActivity.this);
        }

        @JavascriptInterface
        public boolean setCalendarDateNotificationEnabled(boolean enabled) {
            if (!isTrustedLibraryPageLoaded()) return false;
            if (!enabled) {
                pendingCalendarNotificationEnable = false;
                LibraryCalendarNotification.disable(MainActivity.this);
                return true;
            }
            if (Build.VERSION.SDK_INT >= 33
                    && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                pendingCalendarNotificationEnable = true;
                runOnUiThread(() -> requestPermissions(
                        new String[]{android.Manifest.permission.POST_NOTIFICATIONS},
                        CALENDAR_NOTIFICATION_PERMISSION_REQUEST_CODE));
                return false;
            }
            LibraryCalendarNotification.enable(MainActivity.this);
            return true;
        }


        @JavascriptInterface
        public void setWidgetWeatherSnapshot(String city, String temperature, String condition,
                String icon, String minMax, String humidity, String rain, String wind) {
            if (!isTrustedLibraryPageLoaded()) return;
            try {
                android.content.SharedPreferences prefs = getSharedPreferences("library_widget_weather", MODE_PRIVATE);
                prefs.edit()
                    .putString("city", safeWidgetText(city, 48))
                    .putString("temperature", safeWidgetText(temperature, 12))
                    .putString("condition", safeWidgetText(condition, 36))
                    .putString("icon", safeWidgetText(icon, 8))
                    .putString("minmax", safeWidgetText(minMax, 36))
                    .putString("humidity", safeWidgetText(humidity, 12))
                    .putString("rain", safeWidgetText(rain, 12))
                    .putString("wind", safeWidgetText(wind, 18))
                    .putLong("updated", System.currentTimeMillis())
                    .apply();
                runOnUiThread(() -> LibraryCalendarWidgetProvider.updateAll(MainActivity.this));
            } catch (Exception ignored) { }
        }

        private String safeWidgetText(String value, int maxLength) {
            if (value == null) return "";
            String clean = value.replaceAll("[\\r\\n\\t]", " ").trim();
            return clean.length() > maxLength ? clean.substring(0, maxLength) : clean;
        }

        @JavascriptInterface
        public String getBackgroundCapabilities() {
            if (!isTrustedLibraryPageLoaded()) return "{}";
            try {
                JSONObject result = new JSONObject();
                android.app.AlarmManager manager = (android.app.AlarmManager) getSystemService(ALARM_SERVICE);
                boolean exactAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S
                        || (manager != null && manager.canScheduleExactAlarms());
                boolean notificationsAllowed = Build.VERSION.SDK_INT < 33
                        || checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                        == android.content.pm.PackageManager.PERMISSION_GRANTED;
                result.put("nativeBackground", true);
                result.put("exactAlarmsAllowed", exactAllowed);
                result.put("notificationsAllowed", notificationsAllowed);
                result.put("calendarWidgetAvailable", true);
                return result.toString();
            } catch (Exception ignored) {
                return "{}";
            }
        }

        @JavascriptInterface
        public void openBackgroundPermissionSettings() {
            if (!isTrustedLibraryPageLoaded()) return;
            runOnUiThread(() -> {
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        android.app.AlarmManager manager =
                                (android.app.AlarmManager) getSystemService(ALARM_SERVICE);
                        if (manager != null && !manager.canScheduleExactAlarms()) {
                            Intent intent = new Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                    Uri.parse("package:" + getPackageName()));
                            startActivity(intent);
                            return;
                        }
                    }
                    if (Build.VERSION.SDK_INT >= 33
                            && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                            != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                        requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 1004);
                        return;
                    }
                    startActivity(new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, getPackageName()));
                } catch (Exception ignored) {
                    try {
                        startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:" + getPackageName())));
                    } catch (Exception ignoredAgain) { }
                }
            });
        }

        @JavascriptInterface
        public String saveBase64File(String base64, String fileName, String mimeType) {
            if (!trustedLocalPageLoaded) return "ERROR:UNTRUSTED";
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return "ERROR:UNSUPPORTED";
            try {
                if (base64 == null || base64.length() > 40_000_000) return "ERROR:INVALID_DATA";
                byte[] bytes = android.util.Base64.decode(base64, android.util.Base64.DEFAULT);
                String safeName = (fileName == null ? "Library-file" : fileName)
                        .replaceAll("[^A-Za-z0-9._-]", "_");
                if (safeName.isEmpty()) safeName = "Library-file";
                android.content.ContentValues values = new android.content.ContentValues();
                values.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, safeName);
                values.put(android.provider.MediaStore.MediaColumns.MIME_TYPE,
                        mimeType == null ? "application/octet-stream" : mimeType);
                values.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH,
                        android.os.Environment.DIRECTORY_DOWNLOADS + "/Library");
                values.put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1);
                android.net.Uri uri = getContentResolver().insert(
                        android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                if (uri == null) return "ERROR:CREATE";
                try (java.io.OutputStream output = getContentResolver().openOutputStream(uri)) {
                    if (output == null) throw new java.io.IOException("Cannot open output");
                    output.write(bytes);
                    output.flush();
                }
                android.content.ContentValues done = new android.content.ContentValues();
                done.put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0);
                getContentResolver().update(uri, done, null, null);
                return "OK";
            } catch (Exception error) {
                return "ERROR:" + error.getClass().getSimpleName();
            }
        }

        @JavascriptInterface
        public String getNativeDeviceInfo() {
            if (!trustedLocalPageLoaded) return "{}";
            try {
                JSONObject info = new JSONObject();

                info.put("nativeSource", "Android");

                // Enumerate actual hardware sensors through Android's SensorManager.
                JSONArray sensorArray = new JSONArray();
                android.hardware.SensorManager sensorManager =
                        (android.hardware.SensorManager) getSystemService(SENSOR_SERVICE);
                android.hardware.Sensor lightSensor = null;
                android.hardware.Sensor proximitySensor = null;
                if (sensorManager != null) {
                    // Use Android's canonical sensor constants and query default sensors
                    // separately so OEM-specific implementations are not missed by UI mapping.
                    lightSensor = sensorManager.getDefaultSensor(android.hardware.Sensor.TYPE_LIGHT);
                    proximitySensor = sensorManager.getDefaultSensor(android.hardware.Sensor.TYPE_PROXIMITY);
                    for (android.hardware.Sensor sensor :
                            sensorManager.getSensorList(android.hardware.Sensor.TYPE_ALL)) {
                        JSONObject sensorInfo = new JSONObject();
                        sensorInfo.put("type", sensor.getType());
                        sensorInfo.put("name", sensor.getName());
                        sensorInfo.put("vendor", sensor.getVendor());
                        sensorInfo.put("version", sensor.getVersion());
                        sensorInfo.put("maxRange", sensor.getMaximumRange());
                        sensorInfo.put("resolution", sensor.getResolution());
                        sensorInfo.put("power", sensor.getPower());
                        sensorInfo.put("wakeUp", sensor.isWakeUpSensor());
                        sensorInfo.put("reportingMode", sensor.getReportingMode());
                        sensorArray.put(sensorInfo);
                    }
                }
                info.put("sensors", sensorArray);
                info.put("hasLightSensor", lightSensor != null);
                info.put("lightSensorName", lightSensor == null ? "" : lightSensor.getName());
                info.put("hasProximitySensor", proximitySensor != null);
                info.put("proximitySensorName", proximitySensor == null ? "" : proximitySensor.getName());
                info.put("manufacturer", Build.MANUFACTURER);
                info.put("brand", Build.BRAND);
                info.put("model", Build.MODEL);
                info.put("device", Build.DEVICE);
                info.put("product", Build.PRODUCT);
                info.put("hardware", Build.HARDWARE);
                // Android 12+ exposes the SoC model directly on supported devices.
                // Keep vendor properties as fallbacks for OEMs that leave SOC_MODEL empty.
                String socModel = "";
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    socModel = Build.SOC_MODEL;
                }
                info.put("socModel", firstNonEmpty(
                        socModel,
                        readSystemProperty("ro.soc.model"),
                        readSystemProperty("ro.vendor.soc.model"),
                        readSystemProperty("ro.hardware.chipname"),
                        readSystemProperty("ro.mediatek.platform")
                ));
                info.put("boardPlatform", firstNonEmpty(
                        readSystemProperty("ro.board.platform"),
                        readSystemProperty("ro.boot.hardware")
                ));
                info.put("display", Build.DISPLAY);
                info.put("buildNumber", Build.VERSION.INCREMENTAL);
                info.put("androidVersion", Build.VERSION.RELEASE);
                info.put("apiLevel", Build.VERSION.SDK_INT);
                info.put("securityPatch", Build.VERSION.SECURITY_PATCH);
                info.put("romVersion", firstNonEmpty(
                        readSystemProperty("ro.mi.os.version.name"),
                        readSystemProperty("ro.miui.ui.version.name")
                ));
                info.put("supportedAbis", android.text.TextUtils.join(", ", Build.SUPPORTED_ABIS));
                info.put("cpuCores", Runtime.getRuntime().availableProcessors());

                ActivityManager activityManager =
                        (ActivityManager) getSystemService(ACTIVITY_SERVICE);
                ActivityManager.MemoryInfo memoryInfo = new ActivityManager.MemoryInfo();
                if (activityManager != null) {
                    activityManager.getMemoryInfo(memoryInfo);
                    info.put("totalRamBytes", memoryInfo.totalMem);
                    info.put("availableRamBytes", memoryInfo.availMem);
                }

                StatFs storage = new StatFs(Environment.getDataDirectory().getAbsolutePath());
                info.put("totalStorageBytes", storage.getTotalBytes());
                info.put("availableStorageBytes", storage.getAvailableBytes());

                Intent batteryIntent = registerReceiver(
                        null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED)
                );
                if (batteryIntent != null) {
                    int level = batteryIntent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                    int scale = batteryIntent.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
                    int status = batteryIntent.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                    int plugged = batteryIntent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);

                    int percent = (level >= 0 && scale > 0)
                            ? Math.round(level * 100f / scale) : -1;

                    String batteryStatus = "unknown";
                    if (status == BatteryManager.BATTERY_STATUS_CHARGING) batteryStatus = "charging";
                    else if (status == BatteryManager.BATTERY_STATUS_FULL) batteryStatus = "full";
                    else if (status == BatteryManager.BATTERY_STATUS_DISCHARGING) batteryStatus = "discharging";
                    else if (status == BatteryManager.BATTERY_STATUS_NOT_CHARGING) batteryStatus = "not_charging";

                    String pluggedType = "none";
                    if (plugged == BatteryManager.BATTERY_PLUGGED_AC) pluggedType = "ac";
                    else if (plugged == BatteryManager.BATTERY_PLUGGED_USB) pluggedType = "usb";
                    else if (plugged == BatteryManager.BATTERY_PLUGGED_WIRELESS) pluggedType = "wireless";

                    info.put("batteryPercent", percent);
                    info.put("batteryStatus", batteryStatus);
                    info.put("batteryPlugged", pluggedType);
                    info.put("batteryTemperatureC",
                            batteryIntent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) / 10.0);
                    info.put("batteryVoltageMv",
                            batteryIntent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1));
                    info.put("batteryTechnology",
                            batteryIntent.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY));
                }

                BatteryManager batteryManager =
                        (BatteryManager) getSystemService(BATTERY_SERVICE);
                if (batteryManager != null) {
                    int chargeCounter = batteryManager.getIntProperty(
                            BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER
                    );
                    info.put("batteryChargeCounterUah",
                            chargeCounter == Integer.MIN_VALUE ? -1 : chargeCounter);
                }
                // Read the design capacity exposed by common Android power-supply driver paths.
                // Many manufacturers restrict these sysfs values; -1 means unavailable.
                info.put("batteryCapacityMah", readBatteryDesignCapacityMah());

                return info.toString();
            } catch (Exception e) {
                return "{}";
            }
        }

        private int readBatteryDesignCapacityMah() {
            // First ask Android's framework power profile for manufacturer-provided design capacity.
            // design capacity. This can work on devices that restrict direct sysfs access.
            try {
                Class<?> profileClass = Class.forName("com.android.internal.os.PowerProfile");
                java.lang.reflect.Constructor<?> constructor =
                        profileClass.getConstructor(android.content.Context.class);
                Object profile = constructor.newInstance(MainActivity.this);
                Method getCapacity = profileClass.getMethod("getBatteryCapacity");
                Object rawCapacity = getCapacity.invoke(profile);
                if (rawCapacity instanceof Number) {
                    double value = ((Number) rawCapacity).doubleValue();
                    if (value >= 500 && value <= 30000) return (int) Math.round(value);
                }
            } catch (Exception ignored) { }

            String[] chargePaths = {
                    "/sys/class/power_supply/battery/charge_full_design",
                    "/sys/class/power_supply/Battery/charge_full_design",
                    "/sys/class/power_supply/bms/charge_full_design"
            };
            for (String path : chargePaths) {
                try (java.io.BufferedReader reader =
                             new java.io.BufferedReader(new java.io.FileReader(path))) {
                    String raw = reader.readLine();
                    if (raw == null) continue;
                    long value = Long.parseLong(raw.trim());
                    long mah = value > 100000 ? Math.round(value / 1000.0) : value;
                    if (mah >= 500 && mah <= 30000) return (int) mah;
                } catch (Exception ignored) { }
            }

            // Some kernels expose design energy (uWh) rather than charge (uAh).
            // Convert using the design voltage (uV); never substitute current
            // full-charge capacity because it is not the battery's design rating.
            String[] energyPaths = {
                    "/sys/class/power_supply/battery/energy_full_design",
                    "/sys/class/power_supply/Battery/energy_full_design",
                    "/sys/class/power_supply/bms/energy_full_design"
            };
            String[] voltagePaths = {
                    "/sys/class/power_supply/battery/voltage_max_design",
                    "/sys/class/power_supply/Battery/voltage_max_design",
                    "/sys/class/power_supply/bms/voltage_max_design"
            };
            for (String energyPath : energyPaths) {
                try {
                    long energyUwh;
                    try (java.io.BufferedReader reader =
                                 new java.io.BufferedReader(new java.io.FileReader(energyPath))) {
                        String raw = reader.readLine();
                        if (raw == null) continue;
                        energyUwh = Long.parseLong(raw.trim());
                    }
                    for (String voltagePath : voltagePaths) {
                        try (java.io.BufferedReader reader =
                                     new java.io.BufferedReader(new java.io.FileReader(voltagePath))) {
                            String raw = reader.readLine();
                            if (raw == null) continue;
                            double voltageV = Long.parseLong(raw.trim()) / 1000000.0;
                            if (voltageV < 2.0 || voltageV > 6.0) continue;
                            long mah = Math.round((energyUwh / 1000.0) / voltageV);
                            if (mah >= 500 && mah <= 30000) return (int) mah;
                        }
                    }
                } catch (Exception ignored) { }
            }
            return -1;
        }

        private String firstNonEmpty(String... values) {
            if (values != null) {
                for (String value : values) {
                    if (value != null && !value.trim().isEmpty()) return value.trim();
                }
            }
            return "";
        }

        // Fetch DuckDuckGo's HTML search results natively; WebView fetch is blocked by CORS.
        @JavascriptInterface
        public String searchDuckDuckGoHtml(String query) {
            if (!isTrustedLibraryPageLoaded()) return "";
            String cleanQuery = query == null ? "" : query.trim();
            if (cleanQuery.isEmpty() || cleanQuery.length() > 180) return "";
            String[] hosts = new String[] {
                    "https://www.bing.com/search?q=",
                    "https://www.google.com/search?q=",
                    "https://html.duckduckgo.com/html/?q=",
                    "https://lite.duckduckgo.com/lite/?q="
            };
            for (String endpoint : hosts) {
                HttpURLConnection connection = null;
                try {
                    String encoded = java.net.URLEncoder.encode(cleanQuery, "UTF-8");
                    connection = (HttpURLConnection) new URL(endpoint + encoded).openConnection();
                    connection.setRequestMethod("GET");
                    connection.setInstanceFollowRedirects(true);
                    connection.setConnectTimeout(7000);
                    connection.setReadTimeout(9000);
                    connection.setUseCaches(false);
                    connection.setRequestProperty("User-Agent",
                            "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36");
                    connection.setRequestProperty("Accept", "text/html,application/xhtml+xml");
                    connection.setRequestProperty("Accept-Language", "fa-IR,fa;q=0.9,en-US;q=0.8,en;q=0.7");
                    int status = connection.getResponseCode();
                    if (status != HttpURLConnection.HTTP_OK) continue;
                    StringBuilder body = new StringBuilder();
                    try (BufferedReader reader = new BufferedReader(
                            new InputStreamReader(connection.getInputStream(), StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = reader.readLine()) != null && body.length() < 1_500_000) {
                            body.append(line).append('\n');
                        }
                    }
                    String html = body.toString();
                    // Accept known result containers from Bing, Google and DuckDuckGo.
                    if (html.contains("result__a") || html.contains("result-link")
                            || html.contains("b_algo") || html.contains("MjjYud")
                            || html.contains("VwiC3b")) return html;
                } catch (Exception ignored) {
                    // Try DuckDuckGo's lightweight HTML endpoint next.
                } finally {
                    if (connection != null) connection.disconnect();
                }
            }
            return "";
        }

        @JavascriptInterface
        public boolean isNetworkAvailable() {
            return isTrustedLibraryPageLoaded() && MainActivity.this.isNetworkAvailable();
        }

        // Native updater bridge reads the live release metadata without WebView CORS.
        private boolean isNewerReleaseVersion(String candidate, String current) {
            try {
                String[] a = candidate.split("\\.");
                String[] b = current.split("\\.");
                int count = Math.max(a.length, b.length);
                for (int i = 0; i < count; i++) {
                    int av = i < a.length ? Integer.parseInt(a[i]) : 0;
                    int bv = i < b.length ? Integer.parseInt(b[i]) : 0;
                    if (av > bv) return true;
                    if (av < bv) return false;
                }
            } catch (Exception ignored) { }
            return false;
        }

        @JavascriptInterface
        public String getLatestUpdateInfo() {
            if (!isTrustedLibraryPageLoaded()) return "";
            String stamp = String.valueOf(System.currentTimeMillis());
            String[] sources = new String[] {
                    "https://raw.githubusercontent.com/masoud73d/library/main/update.json?nocache=" + stamp,
                    "https://cdn.jsdelivr.net/gh/masoud73d/library@main/update.json?nocache=" + stamp,
                    "https://masoud73d.github.io/library/update.json?nocache=" + stamp
            };
            JSONObject best = null;
            for (String source : sources) {
                HttpURLConnection connection = null;
                try {
                    connection = (HttpURLConnection) new URL(source).openConnection();
                    connection.setRequestMethod("GET");
                    connection.setConnectTimeout(6000);
                    connection.setReadTimeout(6000);
                    connection.setUseCaches(false);
                    connection.setRequestProperty("Cache-Control", "no-cache, no-store");
                    connection.setRequestProperty("Pragma", "no-cache");
                    connection.setRequestProperty("User-Agent", "Library-Android-Updater");
                    if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) continue;
                    StringBuilder body = new StringBuilder();
                    try (BufferedReader reader = new BufferedReader(
                            new InputStreamReader(connection.getInputStream(), java.nio.charset.StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = reader.readLine()) != null) body.append(line);
                    }
                    JSONObject info = new JSONObject(body.toString());
                    String version = info.optString("version", "");
                    if (!info.optBoolean("published", false)
                            || !version.matches("[0-9]+(\\.[0-9]+)*")
                            || !info.optString("downloadUrl", "").startsWith("https://")) continue;
                    if (best == null || isNewerReleaseVersion(version, best.optString("version", ""))) {
                        best = info;
                    }
                } catch (Exception ignored) {
                    // Try the next independent metadata host.
                } finally {
                    if (connection != null) connection.disconnect();
                }
            }
            return best == null ? "" : best.toString();
        }

        @JavascriptInterface
        public boolean startUpdateDownload(String downloadUrl, String version) {
            if (!isTrustedLibraryPageLoaded()) return false;
            if (downloadUrl == null || !downloadUrl.startsWith(
                    "https://github.com/masoud73d/library/releases/download/")
                    || version == null || !version.matches("[0-9]+(\\.[0-9]+)*")) return false;
            synchronized (MainActivity.this) {
                if ("downloading".equals(updateDownloadStatus)) return true;
                updateDownloadCancelled = false;
                updateDownloadProgress = 0;
                updateDownloadStatus = "downloading";
                updateDownloadMessage = "در حال اتصال به سرور دانلود…";
                downloadedUpdateFile = null;
            }
            updateDownloadExecutor.execute(() -> {
                HttpURLConnection connection = null;
                File outputFile = null;
                try {
                    File directory = new File(getFilesDir(), "updates");
                    if (!directory.exists() && !directory.mkdirs()) {
                        throw new java.io.IOException("Cannot create update directory");
                    }
                    outputFile = new File(directory, "library-" + version + ".apk.part");
                    connection = (HttpURLConnection) new URL(downloadUrl).openConnection();
                    connection.setInstanceFollowRedirects(true);
                    connection.setConnectTimeout(15000);
                    connection.setReadTimeout(30000);
                    connection.setUseCaches(false);
                    connection.setRequestProperty("User-Agent", "Library-Android-Updater");
                    connection.setRequestProperty("Accept", "application/vnd.android.package-archive");
                    int response = connection.getResponseCode();
                    if (response != HttpURLConnection.HTTP_OK) {
                        throw new java.io.IOException("Download HTTP " + response);
                    }
                    long total = connection.getContentLengthLong();
                    long received = 0;
                    byte[] buffer = new byte[64 * 1024];
                    try (InputStream input = connection.getInputStream();
                         FileOutputStream output = new FileOutputStream(outputFile)) {
                        int count;
                        while ((count = input.read(buffer)) != -1) {
                            if (updateDownloadCancelled) throw new InterruptedException("cancelled");
                            output.write(buffer, 0, count);
                            received += count;
                            updateDownloadProgress = total > 0
                                    ? (int) Math.min(99, (received * 100L) / total) : 0;
                            updateDownloadMessage = total > 0
                                    ? "در حال دریافت فایل به‌روزرسانی…"
                                    : "در حال دریافت فایل به‌روزرسانی…";
                        }
                        output.flush();
                    }
                    if (updateDownloadCancelled) throw new InterruptedException("cancelled");
                    if (outputFile.length() < 100_000) {
                        throw new java.io.IOException("Downloaded APK is too small");
                    }
                    File finalFile = new File(directory, "library-" + version + ".apk");
                    if (finalFile.exists() && !finalFile.delete()) {
                        throw new java.io.IOException("Cannot replace old APK");
                    }
                    if (!outputFile.renameTo(finalFile)) {
                        throw new java.io.IOException("Cannot finalize APK");
                    }
                    downloadedUpdateFile = finalFile;
                    updateDownloadProgress = 100;
                    updateDownloadStatus = "ready";
                    updateDownloadMessage = "دانلود کامل شد؛ برای نصب روی دکمه نصب بزن.";
                } catch (InterruptedException cancelled) {
                    if (outputFile != null && outputFile.exists()) outputFile.delete();
                    updateDownloadStatus = "cancelled";
                    updateDownloadProgress = 0;
                    updateDownloadMessage = "دانلود لغو شد.";
                } catch (Exception error) {
                    if (outputFile != null && outputFile.exists()) outputFile.delete();
                    updateDownloadStatus = "error";
                    updateDownloadMessage = "دانلود انجام نشد؛ اتصال اینترنت را بررسی و دوباره تلاش کن.";
                } finally {
                    if (connection != null) connection.disconnect();
                }
            });
            return true;
        }

        @JavascriptInterface
        public String getUpdateDownloadStatus() {
            if (!isTrustedLibraryPageLoaded()) return "{}";
            try {
                JSONObject status = new JSONObject();
                status.put("status", updateDownloadStatus);
                status.put("progress", updateDownloadProgress);
                status.put("message", updateDownloadMessage);
                status.put("ready", downloadedUpdateFile != null && downloadedUpdateFile.isFile());
                return status.toString();
            } catch (Exception ignored) {
                return "{}";
            }
        }

        @JavascriptInterface
        public void cancelUpdateDownload() {
            if (!isTrustedLibraryPageLoaded()) return;
            updateDownloadCancelled = true;
            if ("ready".equals(updateDownloadStatus) && downloadedUpdateFile != null) {
                try { downloadedUpdateFile.delete(); } catch (Exception ignored) { }
                downloadedUpdateFile = null;
                updateDownloadStatus = "cancelled";
                updateDownloadProgress = 0;
                updateDownloadMessage = "فرایند به‌روزرسانی لغو شد.";
            }
        }

        @JavascriptInterface
        public String installDownloadedUpdate() {
            if (!isTrustedLibraryPageLoaded()) return "ERROR";
            File apk = downloadedUpdateFile;
            if (apk == null || !apk.isFile() || apk.length() < 100_000) return "ERROR";
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                        && !getPackageManager().canRequestPackageInstalls()) {
                    Intent settings = new Intent(
                            android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:" + getPackageName()));
                    settings.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(settings);
                    return "PERMISSION";
                }
                Uri apkUri = FileProvider.getUriForFile(
                        MainActivity.this, getPackageName() + ".fileprovider", apk);
                Intent install = new Intent(Intent.ACTION_VIEW);
                install.setDataAndType(apkUri, "application/vnd.android.package-archive");
                install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(install);
                return "OK";
            } catch (Exception error) {
                return "ERROR";
            }
        }

        @JavascriptInterface
        public String getAppVersion() {
            if (!isTrustedLibraryPageLoaded()) return "";
            try {
                android.content.pm.PackageInfo packageInfo =
                        getPackageManager().getPackageInfo(getPackageName(), 0);
                return packageInfo.versionName != null ? packageInfo.versionName : "1.0.0";
            } catch (Exception e) {
                return "1.0.0";
            }
        }

        @JavascriptInterface
        public void exitApp() {
            if (trustedLocalPageLoaded) runOnUiThread(() -> finish());
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == CALENDAR_NOTIFICATION_PERMISSION_REQUEST_CODE) {
            boolean granted = grantResults.length > 0
                    && grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED;
            if (pendingCalendarNotificationEnable && granted) LibraryCalendarNotification.enable(MainActivity.this);
            pendingCalendarNotificationEnable = false;
            if (webView != null) webView.post(() -> webView.evaluateJavascript(
                    "(function(){try{if(window.refreshCalendarNotificationToggle)window.refreshCalendarNotificationToggle();"
                    + "var frame=document.getElementById('appFrame');"
                    + "if(frame&&frame.contentWindow&&frame.contentWindow.refreshCalendarNotificationToggle)"
                    + "frame.contentWindow.refreshCalendarNotificationToggle();}catch(e){}})();", null));
            return;
        }
        if (requestCode == MICROPHONE_PERMISSION_REQUEST_CODE) {
            PermissionRequest microphoneRequest = pendingMicrophonePermissionRequest;
            pendingMicrophonePermissionRequest = null;
            boolean granted = grantResults.length > 0
                    && grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED;
            android.util.Log.i("LibraryMic", "Android RECORD_AUDIO result granted=" + granted
                    + " grantResults=" + java.util.Arrays.toString(grantResults)
                    + " pendingWebViewRequest=" + (microphoneRequest != null));
            if (microphoneRequest != null) {
                if (granted) {
                    android.util.Log.i("LibraryMic", "GRANT pending WebView audio capture");
                    microphoneRequest.grant(new String[]{PermissionRequest.RESOURCE_AUDIO_CAPTURE});
                } else {
                    android.util.Log.e("LibraryMic", "DENY pending WebView audio capture: Android permission denied");
                    microphoneRequest.deny();
                }
            }
            return;
        }
        if (requestCode == CAMERA_PERMISSION_REQUEST_CODE) {
            PermissionRequest cameraRequest = pendingCameraPermissionRequest;
            pendingCameraPermissionRequest = null;
            boolean granted = grantResults.length > 0
                    && grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED;
            if (cameraRequest != null) {
                if (granted) {
                    cameraRequest.grant(new String[]{PermissionRequest.RESOURCE_VIDEO_CAPTURE});
                } else {
                    cameraRequest.deny();
                }
            }
            return;
        }

        if (requestCode == LOCATION_PERMISSION_REQUEST_CODE && pendingGeoCallback != null) {
            boolean granted = false;
            for (int result : grantResults) {
                if (result == android.content.pm.PackageManager.PERMISSION_GRANTED) { granted = true; break; }
            }
            pendingGeoCallback.invoke(pendingGeoOrigin, granted, false);
            pendingGeoCallback = null;
            pendingGeoOrigin = null;
        }
    }

    @Override
    protected void onActivityResult(
            int requestCode,
            int resultCode,
            Intent data) {

        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == KASBYAR_BACKUP_REQUEST_CODE) {
            byte[] bytes = pendingKasbyarBackupBytes;
            pendingKasbyarBackupBytes = null;
            if (resultCode == RESULT_OK && data != null && data.getData() != null && bytes != null) {
                try (java.io.OutputStream output = getContentResolver().openOutputStream(data.getData(), "w")) {
                    if (output == null) throw new java.io.IOException("No output stream");
                    output.write(bytes);
                    output.flush();
                    notifyKasbyarBackupResult(true, "فایل پشتیبان با موفقیت ذخیره شد.");
                } catch (Exception error) {
                    notifyKasbyarBackupResult(false, "ذخیره فایل ناموفق بود؛ فضای دستگاه را بررسی کنید.");
                }
            } else {
                notifyKasbyarBackupResult(false, "ذخیره فایل پشتیبان لغو شد.");
            }
            return;
        }

        if (requestCode == FILE_CHOOSER_REQUEST_CODE
                && filePathCallback != null) {

            Uri[] results =
                    WebChromeClient.FileChooserParams.parseResult(
                            resultCode,
                            data
                    );

            filePathCallback.onReceiveValue(results);
            filePathCallback = null;
        }
    }

    @Override
    public void onBackPressed() {

        if (webView == null) {
            super.onBackPressed();
            return;
        }

        webView.evaluateJavascript(
            "(function() {" +
            "var app=document.getElementById('appOverlay');" +
            "var list=document.getElementById('listOverlay');" +
            "var about=document.getElementById('aboutOverlay');" +
            "if(app&&app.classList.contains('show')){" +
            "var frame=document.getElementById('appFrame');" +
            "try{" +
            "var child=frame&&frame.contentWindow;" +
            "if(child&&typeof child.__libraryHandleAndroidBack==='function'&&child.__libraryHandleAndroidBack()===true)return 'handled';" +
            // Herbal pages have no separate in-tool navigation stack: after closing a plant detail, Back returns to the library.
            "if(child&&/\\/attari\\//i.test(String(child.location&&child.location.pathname||''))){if(typeof closeApp==='function')closeApp();return 'handled';}" +
            "if(child&&Number(child.__libraryBackDepth||0)>0){" +
            "child.history.back();return 'handled';}" +
            "}catch(e){try{if(frame&&frame.contentWindow){frame.dataset.libraryBackPending=\"1\";frame.contentWindow.postMessage({type:\"LIBRARY_ANDROID_BACK\"},\"*\");window.setTimeout(function(){if(frame&&frame.dataset.libraryBackPending===\"1\"){frame.dataset.libraryBackPending=\"\";if(typeof closeApp===\"function\")closeApp();}},450);return \"handled\";}}catch(e2){}}" +
            "try{" +
            "var doc=frame&&frame.contentDocument;" +
            "if(doc){" +
            "var selectors='dialog[open],[role=dialog],[aria-modal=true],.modal,[id*=modal i]';" +
            "var nodes=doc.querySelectorAll(selectors);" +
            "for(var i=nodes.length-1;i>=0;i--){" +
            "var el=nodes[i],cs=child.getComputedStyle(el),rect=el.getBoundingClientRect();" +
            "if(cs.display==='none'||cs.visibility==='hidden'||Number(cs.opacity)===0||rect.width===0||rect.height===0)continue;" +
            "var btns=el.querySelectorAll('button,[role=button]');" +
            "for(var b=btns.length-1;b>=0;b--){" +
            "var btn=btns[b],label=((btn.innerText||'')+' '+(btn.getAttribute('aria-label')||'')+' '+(btn.title||'')).trim();" +
            "if(/^(×|✕|✖|x|close|بستن|انصراف|بازگشت)$/i.test(label)||/close|بستن/i.test(label)){btn.click();return 'handled';}" +
            "}" +
            "doc.dispatchEvent(new KeyboardEvent('keydown',{key:'Escape',keyCode:27,which:27,bubbles:true}));" +
            "child.dispatchEvent(new KeyboardEvent('keydown',{key:'Escape',keyCode:27,which:27,bubbles:true}));" +
            "return 'handled';" +
            "}" +
            "}" +
            "}catch(e){}" +
            "if(typeof closeApp==='function')closeApp();return 'handled';}" +
            "if(list&&list.classList.contains('show')){if(typeof hideList==='function')hideList();return 'handled';}" +
            "if(about&&about.classList.contains('show')){if(typeof hideAbout==='function')hideAbout();return 'handled';}" +
            "return 'none';})();",
            value -> {
                if (!"\"none\"".equals(value) && !"none".equals(value)) return;
                if (webView != null && webView.canGoBack()) webView.goBack();
                else finish();
            }
        );
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && "com.masoud.library.action.OPEN_WEATHER_FROM_WIDGET".equals(intent.getAction())) {
            pendingOpenWeatherFromWidget = true;
            if (webView != null && trustedLocalPageLoaded) {
                pendingOpenWeatherFromWidget = false;
                webView.evaluateJavascript("if(typeof openBook==='function'){openBook(15);}", null);
            }
        }
    }

    @Override
    protected void onDestroy() {

        if (filePathCallback != null) {
            filePathCallback.onReceiveValue(null);
            filePathCallback = null;
        }

        if (popupWebView != null) {
            popupWebView.stopLoading();
            popupWebView.destroy();
            popupWebView = null;
        }

        if (textToSpeech != null) {
            try { textToSpeech.stop(); textToSpeech.shutdown(); } catch (Exception ignored) { }
            textToSpeech = null;
            textToSpeechReady = false;
        }

        if (webView != null) {
            webView.stopLoading();
            webView.removeJavascriptInterface("AndroidApp");
            webView.removeAllViews();
            webView.destroy();
            webView = null;
        }

        super.onDestroy();
    }
}

// Publish the launch-time WebView visibility guard for the removed night-mode overlay [publish-apk].

// Publish the complete Kasb-Yar backup and storage repair [publish-apk].

// Publish the Kasb-Yar navigation, storage queue, restore rollback, and invoice synchronization repair [publish-apk].
