package in.drishtiflow.app;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.speech.tts.TextToSpeech;
import android.util.Base64;
import android.view.KeyEvent;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.webkit.WebViewAssetLoader;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class MainActivity extends AppCompatActivity {
    private static final int REQ_MEDIA_PERMISSIONS = 1001;
    private static final String APP_ORIGIN = "https://appassets.androidplatform.net";
    private static final String START_PAGE = APP_ORIGIN + "/assets/www/index.html";

    private WebView webView;
    private TextToSpeech tts;
    private boolean ttsReady = false;
    private PermissionRequest pendingPermissionRequest;
    private boolean recognizingSpeech;
    private final TextRecognizer latinReader = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
    private final TextRecognizer devanagariReader = TextRecognition.getClient(
            new DevanagariTextRecognizerOptions.Builder().build());
    private final ActivityResultLauncher<Intent> speechInput = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                recognizingSpeech = false;
                Intent data = result.getData();
                List<String> words = result.getResultCode() == RESULT_OK && data != null
                        ? data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS) : null;
                notifyWeb("onDrishtiSpeech", words == null || words.isEmpty() ? "" : words.get(0));
            });

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        tts = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true;
                tts.setLanguage(new Locale("en", "IN"));
            }
        });

        webView = new WebView(this);
        setContentView(webView);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setDatabaseEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);

        final WebViewAssetLoader assetLoader = new WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
                .build();

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return !START_PAGE.equals(request.getUrl().toString());
            }

            @Nullable
            @Override
            public WebResourceResponse shouldInterceptRequest(
                    WebView view, WebResourceRequest request) {
                return assetLoader.shouldInterceptRequest(request.getUrl());
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(final PermissionRequest request) {
                runOnUiThread(() -> handleWebPermissionRequest(request));
            }
        });

        webView.addJavascriptInterface(new NativeTtsBridge(), "AndroidTts");
        webView.addJavascriptInterface(new NativeInputBridge(), "AndroidInput");
        webView.loadUrl(START_PAGE);
    }

    private void notifyWeb(String callback, String value) {
        if (!isDestroyed() && webView != null) {
            webView.evaluateJavascript("window." + callback + "?.(" + JSONObject.quote(value) + ")", null);
        }
    }

    private class NativeInputBridge {
        @JavascriptInterface
        public void listen(String language) {
            runOnUiThread(() -> {
                if (isDestroyed() || recognizingSpeech) return;
                Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
                intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
                intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
                if (language != null && language.matches("(en|hi|mr|te|ta|gu)-IN")) {
                    intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, language);
                }
                try {
                    recognizingSpeech = true;
                    speechInput.launch(intent);
                } catch (ActivityNotFoundException exception) {
                    recognizingSpeech = false;
                    notifyWeb("onDrishtiSpeechUnavailable", "");
                }
            });
        }

        @JavascriptInterface
        public void readText(String image, String language, int requestId) {
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                Bitmap bitmap = null;
                try {
                    if (image != null && image.length() <= 512_000) {
                        byte[] bytes = Base64.decode(image, Base64.DEFAULT);
                        bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                    }
                } catch (IllegalArgumentException ignored) {
                    // Report unreadable input to the same callback used by OCR.
                }
                if (bitmap == null) {
                    notifyWeb("onDrishtiOcr", requestId + ":");
                    return;
                }
                TextRecognizer reader = "hi-IN".equals(language) || "mr-IN".equals(language)
                        ? devanagariReader : latinReader;
                reader.process(InputImage.fromBitmap(bitmap, 0))
                        .addOnSuccessListener(text -> notifyWeb("onDrishtiOcr", requestId + ":" + text.getText()))
                        .addOnFailureListener(error -> notifyWeb("onDrishtiOcr", requestId + ":"));
            });
        }
    }

    private void handleWebPermissionRequest(PermissionRequest request) {
        Uri origin = request.getOrigin();
        if (!APP_ORIGIN.equals(origin.getScheme() + "://" + origin.getEncodedAuthority())) {
            request.deny();
            return;
        }
        List<String> needed = new ArrayList<>();
        for (String res : request.getResources()) {
            if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(res)) {
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                        != PackageManager.PERMISSION_GRANTED) {
                    needed.add(Manifest.permission.CAMERA);
                }
            } else if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(res)) {
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                        != PackageManager.PERMISSION_GRANTED) {
                    needed.add(Manifest.permission.RECORD_AUDIO);
                }
            } else {
                request.deny();
                return;
            }
        }

        if (needed.isEmpty()) {
            request.grant(request.getResources());
        } else {
            pendingPermissionRequest = request;
            ActivityCompat.requestPermissions(
                    this,
                    needed.toArray(new String[0]),
                    REQ_MEDIA_PERMISSIONS
            );
        }
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode,
            @NonNull String[] permissions,
            @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_MEDIA_PERMISSIONS && pendingPermissionRequest != null) {
            PermissionRequest req = pendingPermissionRequest;
            pendingPermissionRequest = null;

            boolean allGranted = grantResults.length > 0;
            for (int result : grantResults) {
                if (result != PackageManager.PERMISSION_GRANTED) {
                    allGranted = false;
                    break;
                }
            }
            if (allGranted) {
                req.grant(req.getResources());
            } else {
                req.deny();
            }
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            int code = event.getKeyCode();
            if (code == KeyEvent.KEYCODE_VOLUME_UP
                    || code == KeyEvent.KEYCODE_VOLUME_DOWN
                    || code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) {
                webView.evaluateJavascript(
                        "window.__drishtiHardwareTrigger && window.__drishtiHardwareTrigger();",
                        null
                );
                return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    protected void onDestroy() {
        latinReader.close();
        devanagariReader.close();
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
        if (webView != null) {
            webView.destroy();
        }
        super.onDestroy();
    }

    private class NativeTtsBridge {
        @JavascriptInterface
        public void speak(String text, String localeTag, float rate) {
            if (!ttsReady || tts == null || text == null || text.trim().isEmpty()) return;
            runOnUiThread(() -> {
                Locale locale = Locale.forLanguageTag(
                        (localeTag == null || localeTag.isEmpty() || "auto".equals(localeTag))
                                ? "en-IN"
                                : localeTag
                );
                tts.setLanguage(locale);
                tts.setSpeechRate(Math.max(0.5f, Math.min(1.5f, rate)));
                tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "drishti_utt");
            });
        }

        @JavascriptInterface
        public void stop() {
            if (tts != null) {
                runOnUiThread(() -> tts.stop());
            }
        }
    }
}
