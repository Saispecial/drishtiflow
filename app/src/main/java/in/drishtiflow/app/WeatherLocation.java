package in.drishtiflow.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.location.Location;
import android.location.LocationManager;
import android.os.Build;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.core.content.ContextCompat;
import androidx.core.location.LocationManagerCompat;

import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.regex.Pattern;

final class WeatherLocation {
    private static final Pattern WEATHER_WORDS = Pattern.compile(
            "\\b(weather|forecast|rain|raining|rainfall|mausam|barish|varsham|mazhai|vaanilai|"
                    + "hawaamaan|varsad|vathavaranam)\\b|मौसम|बारिश|हवामान|पाऊस|వాతావరణ|వర్ష|"
                    + "வானிலை|மழை|હવામાન|વરસાદ|ਮੌਸਮ|ਮੀਂਹ|കാലാവസ്ഥ|മഴ"
                    + "|\\b(?:outside|outdoor|local) temperature\\b|\\btemperature (?:outside|today|here)\\b");
    private static final long CACHE_AGE_MS = TimeUnit.MINUTES.toMillis(10);

    private final Context context;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final CancellationSignal signal = new CancellationSignal();
    private final Runnable timeout = () -> finish(null);
    private Consumer<Location> result;

    WeatherLocation(Context context) {
        this.context = context;
    }

    static boolean isWeatherQuestion(String question) {
        return WEATHER_WORDS.matcher(question.toLowerCase(Locale.ROOT)).find();
    }

    @SuppressLint("MissingPermission") // The activity checks the runtime permission before starting.
    void find(Consumer<Location> callback) {
        result = callback;
        LocationManager manager = context.getSystemService(LocationManager.class);
        if (manager == null || !LocationManagerCompat.isLocationEnabled(manager)) {
            finish(null);
            return;
        }
        String provider = Build.VERSION.SDK_INT >= 31 && manager.isProviderEnabled("fused")
                ? "fused" : LocationManager.NETWORK_PROVIDER;
        try {
            Location last = manager.getLastKnownLocation(provider);
            if (last != null && SystemClock.elapsedRealtime()
                    - TimeUnit.NANOSECONDS.toMillis(last.getElapsedRealtimeNanos()) <= CACHE_AGE_MS) {
                finish(last);
                return;
            }
            handler.postDelayed(timeout, 6500);
            LocationManagerCompat.getCurrentLocation(manager, provider, signal,
                    ContextCompat.getMainExecutor(context), this::finish);
        } catch (IllegalArgumentException | SecurityException error) {
            finish(null);
        }
    }

    private void finish(Location location) {
        Consumer<Location> callback = result;
        cancel();
        if (callback != null) callback.accept(location);
    }

    void cancel() {
        result = null;
        handler.removeCallbacks(timeout);
        signal.cancel();
    }
}
