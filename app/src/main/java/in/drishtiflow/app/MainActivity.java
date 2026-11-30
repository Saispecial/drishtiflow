package in.drishtiflow.app;

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.app.job.JobScheduler;
import android.content.ContentUris;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.location.Location;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.CalendarContract;
import android.provider.Settings;
import android.speech.RecognizerIntent;
import android.speech.tts.TextToSpeech;
import android.text.method.ScrollingMovementMethod;
import android.util.Size;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageCapture;
import androidx.camera.core.ImageCaptureException;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.Preview;
import androidx.camera.core.resolutionselector.ResolutionSelector;
import androidx.camera.core.resolutionselector.ResolutionStrategy;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.Lifecycle;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {
    private static final String[] LANGUAGE_NAMES = {
            "Device language", "English (India)", "हिन्दी", "తెలుగు", "தமிழ்", "ગુજરાતી", "मराठी", "മലയാളം", "ਪੰਜਾਬੀ"
    };
    private static final String[] LANGUAGE_TAGS = {
            "auto", "en-IN", "hi-IN", "te-IN", "ta-IN", "gu-IN", "mr-IN", "ml-IN", "pa-IN"
    };
    private static final long CONTEXT_TIMEOUT_MS = 60_000;
    private static final String[] THEMES = {"Green", "Yellow", "Red", "Cyan"};
    private static final int[] ACCENTS = {0xFFB9F4D3, 0xFFFFDC76, 0xFFFFA5A5, 0xFFA1EDFF};
    private static final String[] GENDERS = {"Not specified", "Woman", "Man", "Non-binary", "Prefer not to say"};

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ArrayDeque<JSONObject> history = new ArrayDeque<>();
    private final VisionClient vision = new VisionClient();
    private final ActivityResultLauncher<String> locationPermission = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), allowed -> continueWeather(allowed));
    private final ActivityResultLauncher<String> cameraPermission = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), allowed -> {
                if (allowed) startCamera();
                else showHomeMessage("Allow camera access to use the camera.");
            });
    private final ActivityResultLauncher<Intent> speechInput = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                listening = false;
                updateControls();
                Intent data = result.getData();
                List<String> words = result.getResultCode() == RESULT_OK && data != null
                        ? data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS) : null;
                if (words == null || words.isEmpty() || words.get(0).trim().isEmpty()) {
                    announce("No question was heard. Tap Speak to try again.");
                    return;
                }
                acceptQuestion(words.get(0), this.speechLanguage);
            });

    private PreviewView preview;
    private TextView status;
    private TextView answer;
    private Spinner language;
    private Button speakButton;
    private Button describeButton;
    private Button readButton;
    private Button typeButton;
    private Button repeatButton;
    private Button cameraButton;
    private Button closeCameraButton;
    private View home;
    private View cameraScreen;
    private TextView homeMessage;
    private TextView welcomeTitle;
    private View nameSetup;
    private EditText nameInput;
    private View settingsScreen;
    private EditText settingsName;
    private EditText settingsAge;
    private Spinner settingsGender;
    private Spinner settingsTheme;
    private Button weatherButton;
    private Button peopleButton;
    private String weatherQuestion;
    private String weatherLanguage;
    private WeatherLocation locationLookup;
    private String userName = "";
    private ProcessCameraProvider cameraProvider;
    private Preview cameraPreview;
    private ImageCapture capture;
    private TextRecognizer latinReader;
    private TextRecognizer devanagariReader;
    private TextToSpeech tts;
    private boolean ttsReady;
    private boolean startingCamera;
    private boolean listening;
    private boolean busy;
    private Runnable waitingForPreview;
    private String speechLanguage = "auto";
    private String lastAnswer = "";
    private String lastAnswerLanguage = "auto";
    private String retryQuestion;
    private String retryLanguage;
    private long lastTurnAt;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_main);
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main_screen), (view, insets) -> {
            androidx.core.graphics.Insets bars = insets.getInsets(
                    androidx.core.view.WindowInsetsCompat.Type.systemBars());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        preview = findViewById(R.id.camera_preview);
        preview.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);
        status = findViewById(R.id.status);
        answer = findViewById(R.id.answer);
        answer.setMovementMethod(new ScrollingMovementMethod());
        language = findViewById(R.id.language);
        speakButton = findViewById(R.id.speak);
        describeButton = findViewById(R.id.describe);
        readButton = findViewById(R.id.read);
        typeButton = findViewById(R.id.type);
        repeatButton = findViewById(R.id.repeat);
        cameraButton = findViewById(R.id.enable_camera);
        closeCameraButton = findViewById(R.id.close_camera);
        home = findViewById(R.id.welcome_screen);
        cameraScreen = findViewById(R.id.camera_screen);
        homeMessage = findViewById(R.id.welcome_message);
        welcomeTitle = findViewById(R.id.welcome_title);
        nameSetup = findViewById(R.id.name_setup);
        nameInput = findViewById(R.id.user_name);
        settingsScreen = findViewById(R.id.settings_screen);
        settingsName = findViewById(R.id.settings_name);
        settingsAge = findViewById(R.id.settings_age);
        settingsGender = findViewById(R.id.settings_gender);
        settingsTheme = findViewById(R.id.settings_theme);
        weatherButton = findViewById(R.id.local_weather);
        peopleButton = findViewById(R.id.who_is_there);
        setupProfile();
        JobScheduler scheduler = getSystemService(JobScheduler.class);
        if (scheduler != null) scheduler.cancel(1040);
        worker.execute(() -> deleteDatabase("question_history.db"));

        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, LANGUAGE_NAMES);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        language.setAdapter(adapter);
        language.setSelection(getPreferences(MODE_PRIVATE).getInt("language", 0));
        latinReader = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        devanagariReader = TextRecognition.getClient(new DevanagariTextRecognizerOptions.Builder().build());
        tts = new TextToSpeech(this, result -> ttsReady = result == TextToSpeech.SUCCESS);

        speakButton.setOnClickListener(view -> listen());
        describeButton.setOnClickListener(view -> acceptQuestion(
                retryQuestion == null ? "Describe what is visible in front of the camera." : retryQuestion,
                retryQuestion == null ? selectedLanguage() : retryLanguage));
        readButton.setOnClickListener(view -> analyze("", selectedLanguage(), true, null));
        weatherButton.setOnClickListener(view -> requestWeather("What is the local weather today? Tell me what you can see in the sky.", selectedLanguage()));
        peopleButton.setOnClickListener(view -> acceptQuestion(getString(R.string.people_question), selectedLanguage()));
        typeButton.setOnClickListener(view -> openQuestionInput());
        repeatButton.setOnClickListener(view -> speak(lastAnswer, lastAnswerLanguage));
        cameraButton.setOnClickListener(view -> enableCamera());
        closeCameraButton.setOnClickListener(view -> closeCamera());
        getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (settingsScreen.getVisibility() == View.VISIBLE) {
                    closeSettings();
                    return;
                }
                if (capture != null) {
                    if (!busy && !listening) closeCamera();
                    return;
                }
                finish();
            }
        });
        preview.getPreviewStreamState().observe(this, stateValue -> startWaitingCapture());

        updateControls();
    }

    private void enableCamera() {
        if (userName.isEmpty()) return;
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera();
        } else {
            cameraPermission.launch(Manifest.permission.CAMERA);
        }
    }

    private void startCamera() {
        if (startingCamera || capture != null) return;
        startingCamera = true;
        showHomeMessage("Starting camera…");
        updateControls();
        var providerFuture = ProcessCameraProvider.getInstance(this);
        providerFuture.addListener(() -> {
            if (isDestroyed()) return;
            try {
                ProcessCameraProvider provider = providerFuture.get();
                CameraSelector selector = provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)
                        ? CameraSelector.DEFAULT_BACK_CAMERA : CameraSelector.DEFAULT_FRONT_CAMERA;
                Preview cameraPreview = new Preview.Builder().build();
                cameraPreview.setSurfaceProvider(preview.getSurfaceProvider());
                ImageCapture imageCapture = new ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                        .setResolutionSelector(new ResolutionSelector.Builder()
                                .setResolutionStrategy(new ResolutionStrategy(new Size(1600, 1200),
                                        ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
                                .build())
                        .build();
                provider.bindToLifecycle(this, selector, cameraPreview, imageCapture);
                cameraProvider = provider;
                this.cameraPreview = cameraPreview;
                capture = imageCapture;
                home.setVisibility(View.GONE);
                cameraScreen.setVisibility(View.VISIBLE);
                status.setText("Camera on. Point at something and tap Speak.");
            } catch (Exception error) {
                showHomeMessage("The camera could not start. Check camera access and try again.");
            } finally {
                startingCamera = false;
                updateControls();
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private void closeCamera() {
        if (cameraProvider == null || busy || listening) return;
        cameraProvider.unbind(cameraPreview, capture);
        cameraPreview = null;
        capture = null;
        history.clear();
        retryQuestion = null;
        lastAnswer = "";
        if (ttsReady) tts.stop();
        answer.setText("");
        cameraScreen.setVisibility(View.GONE);
        home.setVisibility(View.VISIBLE);
        showHomeMessage(getString(R.string.camera_off));
        updateControls();
        cameraButton.requestFocus();
    }

    private void showHomeMessage(String message) {
        homeMessage.setText(message);
    }

    private void setupProfile() {
        userName = getPreferences(MODE_PRIVATE).getString("user_name", "");
        updateProfile();
        findViewById(R.id.save_name).setOnClickListener(view -> saveName());
        nameInput.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_DONE) return false;
            saveName();
            return true;
        });
        setOptions(settingsGender, GENDERS);
        setOptions(settingsTheme, THEMES);
        findViewById(R.id.open_settings).setOnClickListener(view -> openSettings());
        findViewById(R.id.save_settings).setOnClickListener(view -> saveSettings());
        findViewById(R.id.discard_settings).setOnClickListener(view -> closeSettings());
        findViewById(R.id.open_date_settings).setOnClickListener(view ->
                openSystemScreen(new Intent(Settings.ACTION_DATE_SETTINGS)));
        findViewById(R.id.open_calendar).setOnClickListener(view ->
                openSystemScreen(new Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(
                        CalendarContract.CONTENT_URI.buildUpon().appendPath("time").build(), System.currentTimeMillis()))));
        applyTheme();
    }

    private void saveName() {
        String name = nameInput.getText().toString().trim();
        if (name.isEmpty()) {
            nameInput.setError(getString(R.string.name_required));
            return;
        }
        userName = name;
        getPreferences(MODE_PRIVATE).edit().putString("user_name", userName).apply();
        InputMethodManager keyboard = getSystemService(InputMethodManager.class);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(nameInput.getWindowToken(), 0);
        updateProfile();
        updateControls();
        cameraButton.requestFocus();
    }

    private void updateProfile() {
        boolean hasName = !userName.isEmpty();
        nameSetup.setVisibility(hasName ? View.GONE : View.VISIBLE);
        welcomeTitle.setText(hasName ? getString(R.string.welcome_named, userName) : getString(R.string.welcome_title));
    }

    private void acceptQuestion(String question, String tag) {
        String text = question.trim();
        if (text.isEmpty()) return;
        if (WeatherLocation.isWeatherQuestion(text)) {
            requestWeather(text, tag);
        } else {
            analyze(text, tag, false, null);
        }
    }

    private void setOptions(Spinner spinner, String[] options) {
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, options);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
    }

    private void openSettings() {
        var preferences = getPreferences(MODE_PRIVATE);
        settingsName.setText(userName);
        settingsAge.setText(preferences.getString("profile_age", ""));
        settingsGender.setSelection(preferences.getInt("profile_gender", 0));
        settingsTheme.setSelection(preferences.getInt("theme", 0));
        home.setVisibility(View.GONE);
        settingsScreen.setVisibility(View.VISIBLE);
    }

    private void saveSettings() {
        String name = settingsName.getText().toString().trim();
        String age = settingsAge.getText().toString().trim();
        if (name.isEmpty()) {
            settingsName.setError(getString(R.string.name_required));
            return;
        }
        if (!age.isEmpty() && (!age.matches("[0-9]{1,3}") || Integer.parseInt(age) > 130)) {
            settingsAge.setError("Enter an age from 0 to 130, or leave it blank.");
            return;
        }
        userName = name;
        getPreferences(MODE_PRIVATE).edit().putString("user_name", userName)
                .putString("profile_age", age)
                .putInt("profile_gender", settingsGender.getSelectedItemPosition())
                .putInt("theme", settingsTheme.getSelectedItemPosition()).apply();
        updateProfile();
        applyTheme();
        closeSettings();
    }

    private void applyTheme() {
        int accent = ACCENTS[getPreferences(MODE_PRIVATE).getInt("theme", 0)];
        ColorStateList colors = new ColorStateList(new int[][] {{-android.R.attr.state_enabled}, {}},
                new int[] {ContextCompat.getColor(this, R.color.button_disabled), accent});
        for (int id : new int[] {R.id.enable_camera, R.id.speak, R.id.save_settings}) {
            findViewById(id).setBackgroundTintList(colors);
        }
        status.setTextColor(accent);
        ((TextView) findViewById(R.id.home_wordmark)).setTextColor(accent);
    }

    private void closeSettings() {
        InputMethodManager keyboard = getSystemService(InputMethodManager.class);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(settingsName.getWindowToken(), 0);
        settingsScreen.setVisibility(View.GONE);
        home.setVisibility(View.VISIBLE);
        updateControls();
    }

    private void openSystemScreen(Intent intent) {
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException error) {
            new AlertDialog.Builder(this).setMessage("No app is available to open this screen.")
                    .setPositiveButton(android.R.string.ok, null).show();
        }
    }

    private void requestWeather(String question, String tag) {
        if (capture == null || busy || listening) return;
        busy = true;
        weatherQuestion = question;
        weatherLanguage = tag;
        updateControls();
        status.setText("Getting approximate location for the local forecast…");
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED) {
            continueWeather(true);
        } else {
            locationPermission.launch(Manifest.permission.ACCESS_COARSE_LOCATION);
        }
    }

    private void continueWeather(boolean allowed) {
        String question = weatherQuestion;
        String tag = weatherLanguage;
        weatherQuestion = null;
        if (question == null || isDestroyed()) return;
        if (!allowed) {
            finish("Location permission needed", "Allow approximate location to get your local forecast.", tag);
            return;
        }
        locationLookup = new WeatherLocation(this);
        locationLookup.find(location -> {
            if (isDestroyed()) return;
            locationLookup = null;
            busy = false;
            if (location == null) {
                finish("Location unavailable", "Turn on location services and try Local weather again.", tag);
            } else {
                analyze(question, tag, false, location);
            }
        });
    }

    private void listen() {
        if (capture == null || listening || busy) return;
        if (ttsReady) tts.stop();
        speechLanguage = selectedLanguage();
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
        if (!"auto".equals(speechLanguage)) intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, speechLanguage);
        try {
            listening = true;
            status.setText("Listening…");
            updateControls();
            speechInput.launch(intent);
        } catch (ActivityNotFoundException error) {
            listening = false;
            updateControls();
            announce("Speech recognition is unavailable. Use Type a question or Describe.");
        }
    }

    private void openQuestionInput() {
        EditText input = new EditText(this);
        input.setSingleLine();
        input.setHint("What do you want to know?");
        new AlertDialog.Builder(this)
                .setTitle("Type a question")
                .setView(input)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Ask", (dialog, button) -> {
                    acceptQuestion(input.getText().toString(), selectedLanguage());
                })
                .show();
    }

    private void analyze(String question, String tag, boolean offline, Location location) {
        if (capture == null || busy || listening) return;
        if (ttsReady) tts.stop();
        busy = true;
        updateControls();
        status.setText("Waiting for the camera…");
        String prompt = question.length() > 500 ? question.substring(0, 500) : question;
        Runnable request = () -> captureFrame(prompt, tag, offline, location);
        waitingForPreview = request;
        preview.postDelayed(() -> {
            if (waitingForPreview != request || isDestroyed()) return;
            waitingForPreview = null;
            finish("Camera unavailable", "The camera isn't ready. Hold the phone steady and try again.", tag);
        }, 4500);
        startWaitingCapture();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (preview != null) preview.post(this::startWaitingCapture);
    }

    private void startWaitingCapture() {
        if (waitingForPreview == null || isDestroyed()
                || !getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.RESUMED)
                || preview.getPreviewStreamState().getValue() != PreviewView.StreamState.STREAMING) return;
        Runnable pending = waitingForPreview;
        waitingForPreview = null;
        pending.run();
    }

    private void captureFrame(String question, String tag, boolean offline, Location location) {
        status.setText(offline ? "Capturing text to read on this phone…" : "Capturing a camera frame…");
        if (preview.getDisplay() != null) capture.setTargetRotation(preview.getDisplay().getRotation());
        if (SystemClock.elapsedRealtime() - lastTurnAt > CONTEXT_TIMEOUT_MS) history.clear();
        JSONArray context = new JSONArray(history);
        capture.takePicture(worker, new ImageCapture.OnImageCapturedCallback() {
            @Override
            public void onCaptureSuccess(@NonNull ImageProxy image) {
                Bitmap frame;
                try (ImageProxy captured = image) {
                    frame = captured.toBitmap();
                    int rotation = captured.getImageInfo().getRotationDegrees();
                    if (rotation != 0) {
                        Matrix transform = new Matrix();
                        transform.postRotate(rotation);
                        frame = Bitmap.createBitmap(frame, 0, 0, frame.getWidth(), frame.getHeight(), transform, true);
                    }
                } catch (RuntimeException error) {
                    finishOnUi("Camera capture failed", "I couldn't read the camera frame. Try again.", tag);
                    return;
                }
                if (offline) {
                    Bitmap capturedFrame = frame;
                    runOnUiThread(() -> readOffline(capturedFrame, tag));
                } else {
                    runOnUiThread(() -> {
                        if (!isDestroyed()) status.setText("Analyzing with Gemini…");
                    });
                    answerOnline(frame, question, tag, context, location);
                }
            }

            @Override
            public void onError(@NonNull ImageCaptureException error) {
                finishOnUi("Camera capture failed", "I couldn't capture a frame. Point the camera and try again.", tag);
            }
        });
    }

    private void answerOnline(Bitmap frame, String question, String tag, JSONArray context, Location location) {
        try {
            JSONObject result = vision.analyze(frame, question, tag, context, location);
            String spoken = result.getString("spoken_response");
            boolean reAim = "re_aim_needed".equals(result.getString("status"));
            JSONObject turn = new JSONObject().put("q", question).put("a", spoken);
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                if (history.size() == 4) history.removeFirst();
                history.addLast(turn);
                lastTurnAt = SystemClock.elapsedRealtime();
                retryQuestion = reAim ? question : null;
                retryLanguage = tag;
                finish(reAim ? "Reposition the camera" :
                        result.has("weather_source") ? getString(R.string.weather_source) : "Gemini answer", spoken, tag);
            });
        } catch (VisionClient.ServiceException error) {
            finishOnUi("Online analysis unavailable", error.getMessage(), tag);
        } catch (IOException error) {
            finishOnUi("Connection problem", "I couldn't reach online analysis. Try again or tap Read Text Offline.", tag);
        } catch (Exception error) {
            finishOnUi("Online analysis unavailable", "I couldn't read the online answer. Try again.", tag);
        }
    }

    private void readOffline(Bitmap frame, String tag) {
        if (isDestroyed()) return;
        TextRecognizer reader = "hi-IN".equals(tag) || "mr-IN".equals(tag) ? devanagariReader : latinReader;
        reader.process(InputImage.fromBitmap(frame, 0))
                .addOnSuccessListener(recognized -> {
                    String words = recognized.getText().trim();
                    finish("Offline text", words.isEmpty() ? "No readable text. Move closer and hold the camera steady." : words, tag);
                })
                .addOnFailureListener(error -> finish("Offline reading failed", "I couldn't read this frame. Try again.", tag));
    }

    private void finishOnUi(String label, String message, String tag) {
        runOnUiThread(() -> finish(label, message, tag));
    }

    private void finish(String label, String message, String tag) {
        if (isDestroyed()) return;
        busy = false;
        status.setText(label);
        answer.setText(personalize(message));
        answer.scrollTo(0, 0);
        lastAnswer = message;
        lastAnswerLanguage = tag;
        updateControls();
        speak(message, tag);
    }

    private void announce(String message) {
        status.setText(personalize(message));
        speak(message, "en-IN");
    }

    private String selectedLanguage() {
        return LANGUAGE_TAGS[language.getSelectedItemPosition()];
    }

    private void speak(String text, String tag) {
        if (!ttsReady || text.isEmpty()) return;
        String spoken = personalize(text);
        Locale locale = "auto".equals(tag) ? Locale.getDefault() : Locale.forLanguageTag(tag);
        if (tts.setLanguage(locale) < TextToSpeech.LANG_AVAILABLE) tts.setLanguage(Locale.forLanguageTag("en-IN"));
        tts.speak(spoken.substring(0, Math.min(spoken.length(), TextToSpeech.getMaxSpeechInputLength())),
                TextToSpeech.QUEUE_FLUSH, null, "drishtiflow-answer");
    }

    private String personalize(String text) {
        return userName.isEmpty() ? text : getString(R.string.personalized_answer, userName, text);
    }

    private void updateControls() {
        boolean ready = capture != null && !busy && !listening;
        speakButton.setEnabled(ready);
        describeButton.setEnabled(ready);
        describeButton.setText(retryQuestion == null ? R.string.describe : R.string.try_again);
        readButton.setEnabled(ready);
        typeButton.setEnabled(ready);
        weatherButton.setEnabled(ready);
        peopleButton.setEnabled(ready);
        language.setEnabled(!busy && !listening);
        repeatButton.setEnabled(!busy && !listening && !lastAnswer.isEmpty());
        cameraButton.setEnabled(!startingCamera && !userName.isEmpty());
        findViewById(R.id.open_settings).setEnabled(!startingCamera);
        closeCameraButton.setEnabled(ready);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (capture != null && event.getRepeatCount() == 0
                && (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)) {
            listen();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    protected void onPause() {
        if (language != null && language.getSelectedItemPosition() >= 0) {
            getPreferences(MODE_PRIVATE).edit().putInt("language", language.getSelectedItemPosition()).apply();
        }
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (locationLookup != null) locationLookup.cancel();
        waitingForPreview = null;
        worker.shutdown();
        latinReader.close();
        devanagariReader.close();
        if (tts != null) tts.shutdown();
        super.onDestroy();
    }
}
