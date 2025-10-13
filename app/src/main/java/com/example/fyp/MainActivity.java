package com.example.BP;
//porcupine ai acc:porcupine3053@gmail.com/ github: porcupine3053-jun/apikey:sRuYbmbPoyXLK10jDnAB+oAKDD8bQrn5nrKGbBAjRkBhJhYm5ZtmDQ==

// ===== ANDROID CORE =====
import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.ContentProviderOperation;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.media.AudioManager;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.ContactsContract;
import android.speech.RecognizerIntent;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.util.Log;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;
import android.media.ToneGenerator;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;

// ===== JAVA CORE =====
import java.io.BufferedReader;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.io.File;


// ===== JSON =====
import org.json.JSONObject;

// =====Picovoice=====
import ai.picovoice.porcupine.Porcupine;
import ai.picovoice.porcupine.PorcupineException;
import ai.picovoice.porcupine.PorcupineManager;
import ai.picovoice.porcupine.PorcupineManagerCallback;

public class MainActivity extends AppCompatActivity {

    // --- UI ---
    private TextView tvResult;
    private Button btnSpeak;

    // --- Core ---
    private TextToSpeech tts;
    private Vibrator vibrator;
    private ActivityResultLauncher<Intent> speechLauncher;

    // --- State ---
    private String currentAction = null; // "dial", "news", "settings", ...
    private int stepIndex = 0;
    private String tempNumber = null;

    // --- News ---
    private org.json.JSONArray newsArticles = null;
    private int newsIndex = 0;

    // --- Config ---
    private final float DEFAULT_SPEECH_RATE = 0.8f;
    private final String DEFAULT_WEATHER_CITY = "Kuala Lumpur";
    private final String OPENWEATHER_API_KEY = "f5634d868d81e4694de681e417dbbb16"; // <-- your latest key

    // --- pico ---
    private PorcupineManager porcupineManager;
    // --- vibrate ---
    private static final long[] VIBRATE_HOTWORD = {0, 100, 100};
    private static final long[] VIBRATE_NEWS = {0, 500};
    private static final long[] VIBRATE_BATTERY_WARNING = {0, 600, 200, 600};
    private static final long[] VIBRATE_WEATHER = {0, 100, 100, 100, 100, 100};
    private static final long[] VIBRATE_MENU = {0, 100, 50, 200};
    private static final long[] VIBRATE_ERROR = {0, 800};
    private static final long[] VIBRATE_VOLUME = {0, 200, 50, 200};
    private static final long[] VIBRATE_SPEECH = {0, 400};
    private static final long[] VIBRATE_NAME = {0, 100, 50, 300};
    private static final long[] VIBRATE_SUCCESS = {0, 50, 50, 50};

    //--- settings ---
    private String userName = "User"; //dafault name
    private float speechRate = 1.0f;
    private int volumeLevel = 7;

    // Battery warnings
    private boolean lowBaterryWarned = false;
    private boolean criticalBatteryWarned = false;

    // =========================================================
    // LIFECYCLE
    // =========================================================
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        registerReceiver(getBatteryReceiver, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        setContentView(R.layout.activity_main);
        loadPreferences();
        //--- pico ---
        if(ActivityCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED){
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.RECORD_AUDIO}, 1);
        }else{
            initPorcupine();
        }

        tvResult = findViewById(R.id.tvResult);
        btnSpeak = findViewById(R.id.btnSpeak);
        vibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE);

        // --- Speech recognizer ---
        speechLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                        ArrayList<String> matches = result.getData().getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
                        String userSpeech = matches.get(0).toLowerCase();
                        tvResult.setText(userSpeech);
                        processCommand(userSpeech);
                    }
                });

        // --- Initialize TTS ---
        tts = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) {
                Locale localeMY = new Locale("en", "MY");
                int result = tts.setLanguage(localeMY);
                if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                    Toast.makeText(MainActivity.this, "TTS language en-MY not supported, using default.", Toast.LENGTH_SHORT).show();
                    tts.setLanguage(Locale.getDefault());
                }
                tts.setSpeechRate(DEFAULT_SPEECH_RATE);

                setSpeechRate(speechRate);
                setVolume(volumeLevel);

                tts.setOnUtteranceProgressListener(new android.speech.tts.UtteranceProgressListener() {
                    @Override
                    public void onStart(String utteranceId) {
                    }

                    @Override
                    public void onDone(String utteranceId) {
                        runOnUiThread(() -> {
                            // start voice input after certain utterances so user can reply
                            if ("guide".equals(utteranceId) || "reset".equals(utteranceId)
                                    || "time_response".equals(utteranceId)
                                    || "date_response".equals(utteranceId)
                                    || "weather_response".equals(utteranceId)
                                    || "news_response".equals(utteranceId)
                                    || "dial_prompt".equals(utteranceId)) {
                                startVoiceInput();
                            } else if (currentAction != null) {
                                // If we're in a flow (like dial), start listening after the prompt finished
                                startVoiceInput();
                            }
                        });
                    }

                    @Override
                    public void onError(String utteranceId) {
                        vibratePattern(VIBRATE_ERROR);
                        speakText("error", "reset");
                    }
                });
                guideUserMenu();
            }
        });

        // --- Permissions ---
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.RECORD_AUDIO}, 1);
        }
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
            // request later when needed; we also pre-request here for convenience
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.CALL_PHONE}, 2);
        }

        btnSpeak.setOnClickListener(v -> startVoiceInput());
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 1 && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            initPorcupine();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        savePreferences();
        if (porcupineManager != null) {
            try {
                porcupineManager.stop();
            } catch (PorcupineException e) {
                Log.e("Porcupine","Stop failed:" + e.getMessage(),e);
            }
            porcupineManager.delete();
            porcupineManager = null;
        }
        try {
            unregisterReceiver(getBatteryReceiver);
        } catch (IllegalArgumentException e) {
            // ignore
        }
    }


    // =========================================================
    // UTILITIES
    // =========================================================

    //===== pico service =====
    private void stopPorcupine() throws PorcupineException {
        if (porcupineManager != null) {
            porcupineManager.stop();
        }
    }
    private void initPorcupine() {
        try {
            String keywordPath = getAssetFilePath(this, "hey-bp_en_android_v3_0_0.ppn");
            porcupineManager = new PorcupineManager.Builder()
                    .setAccessKey("sRuYbmbPoyXLK10jDnAB+oAKDD8bQrn5nrKGbBAjRkBhJhYm5ZtmDQ==")
                    .setKeywordPath(keywordPath)
                    .setSensitivity(0.7f)
                    .build(getApplicationContext(), keywordIndex -> runOnUiThread(() -> {
                        vibratePattern(VIBRATE_HOTWORD);
                        speakText("Yes, I'm listening.", "hotword");
                        startVoiceInput();
                    }));
            porcupineManager.start();
            Toast.makeText(this, "Porcupine started", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            e.printStackTrace();
            Toast.makeText(this, "Porcupine failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }
    public void onHotwordDetected() throws PorcupineException {
        vibratePattern(VIBRATE_HOTWORD);
        stopPorcupine();
        tts.speak("Yes, I'm listening", TextToSpeech.QUEUE_FLUSH, null, "LISTEN_READY");
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override
            public void onStart(String utteranceId) { }

            @Override
            public void onDone(String utteranceId) {
                if ("LISTEN_READY".equals(utteranceId)) {
                    runOnUiThread(() -> startVoiceInput());
                }
            }

            @Override
            public void onError(String utteranceId) { }
        });
    }

    private String getAssetFilePath(Context context, String assetName) throws IOException {
        File file = new File(context.getFilesDir(), assetName);
        if (file.exists()) {
            return file.getAbsolutePath();
        }

        try (InputStream is = context.getAssets().open(assetName);
             FileOutputStream fos = new FileOutputStream(file)) {
            byte[] buffer = new byte[4 * 1024];
            int length;
            while ((length = is.read(buffer)) != -1) {
                fos.write(buffer, 0, length);
            }
        }
        return file.getAbsolutePath();
    }

    private void readNextHeadline() {
        try {
            if (newsIndex >= 5) {
                speakText("I have told you the top 5 news headlines. Returning to menu.", "reset");
                resetCallFlow();
                return;
            }
            if (newsArticles != null && newsIndex < newsArticles.length()) {
                JSONObject article = newsArticles.getJSONObject(newsIndex);
                String headline = article.optString("title", "");
                String description = article.optString("description", "");

                String toSpeak = "Headline " + (newsIndex + 1) + ": " + headline;
                if (!description.isEmpty()) {
                    toSpeak += ". Summary: " + description;
                }
                toSpeak += ". Do you want to hear more?";

                speakText(toSpeak, "news_response");
                newsIndex++;
            } else {
                speakText("That's all the news for now. Returning to menu.", "reset");
                resetCallFlow();
            }
        } catch (Exception e) {
            speakText("Sorry, I had trouble reading the news. Returning to menu.", "reset");
            resetCallFlow();
        }
    }

    private String readStream(HttpURLConnection connection) throws Exception {
        BufferedReader reader = new BufferedReader(new InputStreamReader(connection.getInputStream()));
        StringBuilder result = new StringBuilder();
        String line;
        while ((line = reader.readLine()) != null) {
            result.append(line);
        }
        reader.close();
        return result.toString();
    }

    private void speakText(String text, String utteranceId) {
        Bundle params = new Bundle();
        params.putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, utteranceId);
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, params, utteranceId);
    }

    private void speakConfirm(String text) {
        tts.setSpeechRate(0.7f);
        speakText(text, "reset");
        tts.setSpeechRate(DEFAULT_SPEECH_RATE);
    }

    //===== VIBRATE FUNCTION =====
    private void vibratePattern(long[] pattern) {
        Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        if (v != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createWaveform(pattern, -1));
            } else {
                v.vibrate(pattern, -1);
            }
        }
    }

    private void resetCallFlow() {
        vibratePattern(VIBRATE_MENU);
        currentAction = null;
        stepIndex = 0;
        tempNumber = null;
        guideUserMenu();
    }

    // Number utilities
    private String cleanNumber(String input) {
        if (input == null) return "";
        // Remove all non-digit and non-plus characters
        String cleaned = input.replaceAll("[^0-9+]", "");
        // Convert +60 to local 0 prefix if present
        if (cleaned.startsWith("+60")) {
            cleaned = "0" + cleaned.substring(3);
        }
        // If it starts with "60" (no plus) convert as well
        if (cleaned.startsWith("60") && cleaned.length() > 2) {
            cleaned = "0" + cleaned.substring(2);
        }
        return cleaned;
    }

    private boolean isValidMalaysiaNumber(String number) {
        if (number == null) return false;
        // Accept numbers starting with 0 and having 10 or 11 digits (0XXXXXXXXX or 0XXXXXXXXXX)
        return number.matches("^0\\d{9,10}$");
    }

    // =========================================================
    // MENU & INPUT
    // =========================================================
    private void guideUserMenu() {
        speakText("Hello " + userName + ". How can I help you? "
                + "You can say: tell me the time, tell me the date, check the weather in a city, "
                + "dial, news, battery status, or settings.", "guide");
    }

    private void startVoiceInput() {
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-MY");
        speechLauncher.launch(intent);
    }

    // =========================================================
    // WEATHER & NEWS
    // =========================================================
    private void fetchWeather(String city) {
        vibratePattern(VIBRATE_WEATHER);
        if (city == null || city.trim().isEmpty()) {
            city = DEFAULT_WEATHER_CITY;
        }
        final String qCity = city.trim();

        ExecutorService executor = Executors.newSingleThreadExecutor();
        Handler handler = new Handler(Looper.getMainLooper());
        executor.execute(() -> {
            HttpURLConnection connection = null;
            try {
                String apiKey = OPENWEATHER_API_KEY;
                String apiUrl = "https://api.openweathermap.org/data/2.5/weather?q=" +
                        java.net.URLEncoder.encode(qCity, "UTF-8") +
                        "&appid=" + apiKey + "&units=metric";

                URL url = new URL(apiUrl);
                connection = (HttpURLConnection) url.openConnection();
                connection.setRequestMethod("GET");
                connection.setConnectTimeout(8000);
                connection.setReadTimeout(8000);

                int code = connection.getResponseCode();
                if (code != 200) {
                    final int responseCode = code;
                    handler.post(() -> speakText("Sorry, I couldn't retrieve weather. API returned " + responseCode, "weather_response"));
                    return;
                }

                String response = readStream(connection);

                handler.post(() -> {
                    try {
                        JSONObject json = new JSONObject(response);
                        JSONObject main = json.optJSONObject("main");
                        if (main == null) {
                            speakText("Sorry, I couldn't find temperature data for " + qCity, "weather_response");
                            return;
                        }
                        double temp = main.optDouble("temp", Double.NaN);
                        int humidity = main.optInt("humidity", -1);
                        String description = "";
                        if (json.has("weather") && json.getJSONArray("weather").length() > 0) {
                            description = json.getJSONArray("weather").getJSONObject(0).optString("description", "");
                        }

                        String speak = "In " + qCity + ", it is currently " + description + " with " + temp + " degrees Celsius";
                        if (humidity >= 0) speak += " and " + humidity + " percent humidity.";
                        else speak += ".";
                        speak += " Say start to return to menu.";
                        speakText(speak, "weather_response");
                    } catch (Exception e) {
                        speakText("Sorry, I couldn't parse the weather information.", "weather_response");
                    }
                });
            } catch (Exception e) {
                Log.e("MainActivity", "fetchWeather error", e);
                handler.post(() -> speakText("Sorry, I couldn't retrieve the weather.", "weather_response"));
            } finally {
                if (connection != null) connection.disconnect();
            }
        });
    }

    //=== BATTERY STATUS ===//
    private BroadcastReceiver getBatteryReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
            int status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1);

            if (level < 0 || scale <= 0) return;

            float batteryPct = (level / (float) scale) * 100;

            // Reset warning flags if battery is charging or above 30%
            if (status != BatteryManager.BATTERY_STATUS_CHARGING && batteryPct >= 30) {
                lowBaterryWarned = false;
                criticalBatteryWarned = false;
            }

            //Warn at 20 %
            if (batteryPct <= 20 && !lowBaterryWarned) {
                speakText("Warning. Battery is low. Only " + (int) batteryPct + " percent remaining.", "battery_warning");
                lowBaterryWarned = true;
                vibratePattern(VIBRATE_BATTERY_WARNING);
            }
            //Extra warning at 10%
            if (batteryPct <= 10 && !criticalBatteryWarned) {
                speakText("Warning. Battery is critically low. Only " + (int) batteryPct + " percent remaining.", "battery_warning");
                criticalBatteryWarned = true;
                vibratePattern(VIBRATE_BATTERY_WARNING);
            }
        }
    };

    private void getBatteryStatus() {
        IntentFilter ifilter = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        Intent batteryStatus = this.registerReceiver(null, ifilter);

        if (batteryStatus != null) {
            int level = batteryStatus.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = batteryStatus.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
            int status = batteryStatus.getIntExtra(BatteryManager.EXTRA_STATUS, -1);

            if (level < 0 || scale <= 0) {
                speakText("Sorry, I couldn't retrieve the battery status.", "battery_response");
                return;
            }

            float batteryPct = (level / (float) scale) * 100;

            String statusText;
            switch (status) {
                case BatteryManager.BATTERY_STATUS_CHARGING:
                    statusText = "charging";
                    break;
                case BatteryManager.BATTERY_STATUS_FULL:
                    statusText = "fully charged";
                    break;
                default:
                    statusText = "not charging";
                    break;
            }

            speakText("The battery is at " + (int) batteryPct + " percent and is currently " + statusText + ". Say start to return to menu.", "battery_response");
        } else {
            speakText("Sorry, I couldn't retrieve the battery status.", "battery_response");
        }
    }

    // === NEWS (using GNews API) ===
    private void fetchNews(String category) {
        vibratePattern(VIBRATE_NEWS);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Handler handler = new Handler(Looper.getMainLooper());
        executor.execute(() -> {
            try {
                String apiKey = "dc7742d40f80892f57e74d946a08dfc1"; // replace with your key if needed
                String apiUrl = "https://gnews.io/api/v4/top-headlines?token=" + apiKey + "&lang=en&country=my";

                if (category != null && !category.isEmpty()) {
                    apiUrl += "&topic=" + category; // GNews uses "topic" instead of "category"
                }

                HttpURLConnection connection = (HttpURLConnection) new URL(apiUrl).openConnection();
                connection.setRequestMethod("GET");

                String response = readStream(connection);

                handler.post(() -> {
                    try {
                        JSONObject json = new JSONObject(response);
                        if (json.has("articles")) {
                            newsArticles = json.getJSONArray("articles");
                            newsIndex = 0;
                            readNextHeadline();
                            currentAction = "news";
                        } else {
                            speakText("Sorry, I couldn't fetch the news right now.", "news_response");
                        }
                    } catch (Exception e) {
                        speakText("Sorry, I couldn't parse the news information.", "news_response");
                    }
                });
            } catch (Exception e) {
                handler.post(() -> speakText("Sorry, I couldn't retrieve the news.", "news_response"));
            }
        });
    }

    // =========================================================
    // SETTINGS
    // =========================================================
    private void setSpeechRate(float rate) {
        if (tts != null) {
            if (rate < 0.5f) rate = 0.5f;
            if (rate > 2.0f) rate = 2.0f;

            tts.setSpeechRate(rate);
            speechRate = rate;
            vibratePattern(VIBRATE_SUCCESS);
            speakText("Speech rate set to " + rate + ". Here is a preview. "
                    + "The quick brown fox jumps over the lazy dog.", "reset");
        }
        savePreferences();
    }


    private void setVolume(int volume) {
        if(volume < 0 ) volume = 0;
        if(volume > 15) volume = 15;

        AudioManager audioManager = (AudioManager) getSystemService((Context.AUDIO_SERVICE));
        if (audioManager != null) {
            int maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);

            //scale to device max
            int newVolume = (int)((volume/15.0f)* maxVolume);

            // --- detect direction ---
            int oldVolume = this.volumeLevel;

            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, newVolume,0);

            this.volumeLevel = volume;

            //vibrate confirmation
            vibratePattern(VIBRATE_SUCCESS);

            //Play a short beep as confirmation
            ToneGenerator toneGen = new ToneGenerator(AudioManager.STREAM_MUSIC,100);
            if(volume > oldVolume){
                toneGen.startTone(ToneGenerator.TONE_PROP_BEEP2, 150);
            }else if (volume < oldVolume){
                toneGen.startTone(ToneGenerator.TONE_CDMA_LOW_PBX_L, 150);
            }else {
                toneGen.startTone(ToneGenerator.TONE_PROP_BEEP, 150);
            }
            //TTS Confirmation
            speakText("Volume set to " + (int)(volume * 100) +" percent.","reset");
        }
        savePreferences();
    }

    private void setUserName(String name) {
        userName = name;
        vibratePattern(VIBRATE_SUCCESS);
        speakText("Your username is now set to " + name + ". Hello " + name + " ! ", "reset");
        savePreferences();
    }

    private void savePreferences() {
        SharedPreferences prefs = getSharedPreferences("app_settings", MODE_PRIVATE);
        SharedPreferences.Editor editor = prefs.edit();
        editor.putString("username", userName);
        editor.putInt("volume_level", volumeLevel);
        editor.putFloat("speech_rate", speechRate);
        editor.apply();
    }

    private void loadPreferences() {
        SharedPreferences prefs = getSharedPreferences("app_settings", MODE_PRIVATE);
        userName = prefs.getString("username", "User");
        speechRate = prefs.getFloat("speech_rate", 1.0f);
        volumeLevel = prefs.getInt("volume_level", 7);
    }

    // =========================================================
    // DIAL FLOW (voice-prompted and automatic call)
    // =========================================================
    private void startDialFlow() {
        // Set the state to expect a number
        currentAction = "dial";
        stepIndex = 1;
        tempNumber = null;
        vibratePattern(VIBRATE_SPEECH);
        // Prompt user by voice to say the number
        speakText("Please say the number you want to dial.", "dial_prompt");
        // startVoiceInput() will be triggered automatically when the TTS "dial_prompt" is done (onDone)
    }

    private void handleDialResponse(String userSpeech) {
        if (userSpeech == null) {
            speakText("I didn't hear a number. Returning to menu.", "reset");
            resetCallFlow();
            return;
        }
        // Clean and extract digits
        String cleaned = cleanNumber(userSpeech);
        tempNumber = cleaned;

        if (tempNumber.isEmpty()) {
            speakText("I couldn't find any digits. Returning to menu.", "reset");
            resetCallFlow();
            return;
        }

        // If it's a reasonably long number, proceed
        if (isValidMalaysiaNumber(tempNumber) || tempNumber.length() >= 7) {
            // Confirm to user and then attempt to call
            speakText("You said " + tempNumber + ". Calling now.", "dial_confirm");

            // Try to make direct call if permission is granted
            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
                try {
                    Intent intent = new Intent(Intent.ACTION_CALL);
                    intent.setData(Uri.parse("tel:" + tempNumber));
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(intent);
                } catch (Exception e) {
                    Log.e("MainActivity", "direct call failed", e);
                    // fallback to dialer
                    try {
                        Intent intent = new Intent(Intent.ACTION_DIAL);
                        intent.setData(Uri.parse("tel:" + tempNumber));
                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(intent);
                    } catch (Exception ex) {
                        speakText("Sorry, I couldn't open the phone app.", "reset");
                    }
                }
            } else {
                // Request permission and open dialer as fallback
                ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.CALL_PHONE}, 2);
                try {
                    Intent intent = new Intent(Intent.ACTION_DIAL);
                    intent.setData(Uri.parse("tel:" + tempNumber));
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(intent);
                    speakText("Opening dialer. To allow automatic calling, please grant call permission.", "reset");
                } catch (Exception e) {
                    speakText("Sorry, I couldn't open the dialer.", "reset");
                }
            }
            // After dial attempt, reset flow
            resetCallFlow();
        } else {
            speakText("That doesn't look like a valid number. Returning to menu.", "reset");
            resetCallFlow();
        }
    }

    // =========================================================
    // COMMAND HANDLER
    // =========================================================
    private void processCommand(String command) {
        command = (command == null) ? "" : command.toLowerCase().trim();

        // If we're currently in dial flow and expecting the number, route to dial handler
        if ("dial".equals(currentAction) && stepIndex == 1) {
            handleDialResponse(command);
            return;
        }

        // --- Global menu commands ---
        if (command.contains("menu") || command.contains("start")) {
            speakText("Returning to main menu.", "reset");
            resetCallFlow();
            return;
        }
        if (command.contains("later")) {
            speakText("Okay, returning to main menu.", "reset");
            resetCallFlow();
            return;
        }
        if (command.contains("again")) {
            speakText("There's nothing to repeat. Returning to main menu.", "reset");
            resetCallFlow();
            return;
        }

        // --- SETTINGS MENU ---
        if (command.contains("settings") || command.contains("custom")) {
            vibratePattern(VIBRATE_MENU);
            speakText("Settings menu. You can say: change volume, change speech rate, or change name.", "settings_menu");
            currentAction = "settings";
            stepIndex = 0;
            return;
        }

        if ("settings".equals(currentAction)) {
            if (stepIndex == 0) {
                if (command.contains("volume")) {
                    vibratePattern(VIBRATE_VOLUME);
                    speakText("What volume level? Say a number between 0 and 15.", "settings_volume");
                    stepIndex = 1;
                    return;
                } else if (command.contains("speech rate") || command.contains("speed")) {
                    vibratePattern(VIBRATE_SPEECH);
                    speakText("What speech rate? Say 1 for normal, 0.5 for slow, 1.5 for faster.", "settings_speed");
                    stepIndex = 2;
                    return;
                } else if (command.contains("name") || command.contains("username")) {
                    vibratePattern(VIBRATE_NAME);
                    speakText("What is your name?", "settings_name");
                    stepIndex = 3;
                    return;
                }
            }

            if (stepIndex == 1) { // volume
                try {
                    int vol = Integer.parseInt(command.replaceAll("[^0-9]", ""));
                    setVolume(vol);
                } catch (Exception e) {
                    vibratePattern(VIBRATE_ERROR);
                    speakText("Sorry, I didn't get the number. Try again.", "settings_error");
                }
                resetCallFlow();
                return;
            }
            if (stepIndex == 2) { // speech rate
                try {
                    float rate = Float.parseFloat(command.replaceAll("[^0-9.]", ""));
                    setSpeechRate(rate);
                } catch (Exception e) {
                    speakText("Sorry, I didn't get the number. Try again.", "settings_error");
                    vibratePattern(VIBRATE_ERROR);
                }
                resetCallFlow();
                return;
            }
            if (stepIndex == 3) { // username
                String name = command.replace("my name is", "").trim();
                setUserName(name);
                resetCallFlow();
                return;
            }
        }

        // --- Battery ---
        if (command.contains("battery") || command.contains("power") || command.contains("battery status")) {
            getBatteryStatus();
            return;
        }

        // --- Dial ---
        if (command.startsWith("dial") || command.equals("dial")) {
            // If user said "dial <digits>" in one utterance, handle immediately
            if (command.matches("^dial\\s+[0-9+\\s\\-()]+$")) {
                String digits = command.replaceFirst("^dial\\s+", "");
                // directly attempt dial without extra prompt
                handleDialResponse(digits);
                return;
            }
            // Otherwise start the dial voice prompt flow
            startDialFlow();
            return;
        }

        // --- News ---
        if ("news".equals(currentAction)) {
            if (command.contains("yes") || command.contains("more")) {
                readNextHeadline();
                return;
            } else if (command.contains("no") || command.contains("stop")) {
                speakText("Okay, returning to main menu.", "reset");
                resetCallFlow();
                return;
            } else if (command.contains("full")) {
                try {
                    JSONObject article = newsArticles.getJSONObject(newsIndex - 1);
                    String url = article.optString("url", "");
                    if (!url.isEmpty()) {
                        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
                        startActivity(intent);
                        speakText("Opening full article in browser.", "news_response");
                    }
                } catch (Exception e) {
                    speakText("Sorry, I couldn't get the article link.", "news_response");
                }
                return;
            }
        }
        if (command.contains("news") || command.contains("headline") || command.contains("breaking")) {
            String category = null;
            if (command.contains("sports")) category = "sports";
            else if (command.contains("business")) category = "business";
            else if (command.contains("technology")) category = "technology";
            fetchNews(category);
            return;
        }

        // --- Time & Date ---
        if (command.contains("time") && command.contains("date")) {
            SimpleDateFormat sdf = new SimpleDateFormat("hh:mm a", Locale.getDefault());
            speakText("Current time is " + sdf.format(new Date()) +
                    " and today's date is " + java.text.DateFormat.getDateInstance().format(new Date()) +
                    ". Say start to return to menu.", "time_response");
            return;
        }
        if (command.contains("time")) {
            SimpleDateFormat sdf = new SimpleDateFormat("hh:mm a", Locale.getDefault());
            speakText("Current time is " + sdf.format(new Date()) + ". Say start to return to menu.", "time_response");
            return;
        }
        if (command.contains("date")) {
            speakText("Today's date is " + java.text.DateFormat.getDateInstance().format(new Date()) +
                    ". Say start to return to menu.", "date_response");
            return;
        }

        // --- Weather (trigger only on user request) ---
        if (command.contains("weather") || command.contains("temperature")) {
            // If user says "weather in <city>", extract city; otherwise use default
            String city = null;
            if (command.contains(" in ")) {
                city = command.replaceAll(".* in ", "").trim();
            } else {
                // If they said "weather" without city, use default
                city = DEFAULT_WEATHER_CITY;
            }
            fetchWeather(city);
            return;
        }

        // --- Default fallback ---
        speakText("You said: " + command + ". I didn't understand. Say start to return to menu.", "reset");
    }
}
