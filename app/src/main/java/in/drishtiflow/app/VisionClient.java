package in.drishtiflow.app;

import android.graphics.Bitmap;
import android.location.Location;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

import javax.net.ssl.HttpsURLConnection;

final class VisionClient {
    private static final String ANALYZE_URL = "https://drishtiflow-backend.vercel.app/api/analyze";
    private static final int MAX_IMAGE_EDGE = 1280;
    private static final int MAX_JPEG_BYTES = 380_000;

    JSONObject analyze(Bitmap frame, String question, String language, JSONArray context, Location location)
            throws IOException, JSONException {
        JSONObject payload = new JSONObject()
                .put("image", encodeFrame(frame))
                .put("mimeType", "image/jpeg")
                .put("question", question)
                .put("language", language)
                .put("history", context)
                .put("device_time", new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).format(new Date()))
                .put("timezone", TimeZone.getDefault().getID());
        if (location != null) {
            payload.put("weather_location", new JSONObject()
                    .put("latitude", Math.round(location.getLatitude() * 100) / 100.0)
                    .put("longitude", Math.round(location.getLongitude() * 100) / 100.0));
        }
        byte[] body = payload.toString().getBytes(StandardCharsets.UTF_8);
        HttpsURLConnection connection = (HttpsURLConnection) new URL(ANALYZE_URL).openConnection();
        try {
            connection.setConnectTimeout(7000);
            connection.setReadTimeout(28_000);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestMethod("POST");
            connection.setRequestProperty("Content-Type", "application/json");
            connection.setDoOutput(true);
            connection.setFixedLengthStreamingMode(body.length);
            try (OutputStream output = connection.getOutputStream()) {
                output.write(body);
            }
            int status = connection.getResponseCode();
            if (status != 200) throw responseError(connection, status);
            JSONObject result = new JSONObject(readResponse(connection.getInputStream()));
            if (result.getString("spoken_response").trim().isEmpty()) {
                throw new ServiceException("The camera response was empty. Try again.");
            }
            return result;
        } finally {
            connection.disconnect();
        }
    }

    private static String encodeFrame(Bitmap frame) throws ServiceException {
        float scale = Math.min(1f, (float) MAX_IMAGE_EDGE / Math.max(frame.getWidth(), frame.getHeight()));
        Bitmap scaled = scale == 1f ? frame : Bitmap.createScaledBitmap(frame,
                Math.max(1, Math.round(frame.getWidth() * scale)),
                Math.max(1, Math.round(frame.getHeight() * scale)), true);
        ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
        for (int quality = 88; quality >= 52; quality -= 12) {
            jpeg.reset();
            if (scaled.compress(Bitmap.CompressFormat.JPEG, quality, jpeg) && jpeg.size() <= MAX_JPEG_BYTES) {
                return Base64.encodeToString(jpeg.toByteArray(), Base64.NO_WRAP);
            }
        }
        throw new ServiceException("I couldn't prepare that camera frame. Try again.");
    }

    private static ServiceException responseError(HttpsURLConnection connection, int status) {
        if (status == 429) return new ServiceException("Too many questions. Try again in a minute.");
        if (status == 504) return new ServiceException("Online analysis took too long. Try again.");
        if (status == 503) {
            try {
                JSONObject error = new JSONObject(readResponse(connection.getErrorStream()));
                if ("weather_unavailable".equals(error.optString("code"))) {
                    return new ServiceException("I couldn't get the current weather report. Try Local weather again shortly.");
                }
                if ("not_configured".equals(error.optString("code"))
                        || "Live analysis is not configured.".equals(error.optString("error"))) {
                    return new ServiceException("Gemini isn't configured yet. You can still use Read Text Offline.");
                }
            } catch (IOException | JSONException ignored) {
                // Show the generic service message if the response has no usable error details.
            }
        }
        return new ServiceException("Online analysis is unavailable right now. Try again or tap Read Text Offline.");
    }

    private static String readResponse(InputStream stream) throws IOException {
        if (stream == null) return "";
        try (InputStream input = stream) {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] bytes = new byte[4096];
            int count;
            while ((count = input.read(bytes)) != -1) {
                if (buffer.size() + count > 65_536) throw new IOException("Camera response too large");
                buffer.write(bytes, 0, count);
            }
            return new String(buffer.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    static final class ServiceException extends IOException {
        ServiceException(String message) {
            super(message);
        }
    }
}
