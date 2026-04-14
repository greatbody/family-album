package com.greatbody.familyalbum;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;

public class ApiClient {

    private static final int CONNECT_TIMEOUT_MS = 10000;
    private static final int READ_TIMEOUT_MS = 15000;

    public List<PhotoItem> fetchPhotos(String serverBaseUrl) throws IOException, JSONException {
        Object payload = requestJson(serverBaseUrl + "/api/photos");
        JSONArray array;
        if (payload instanceof JSONArray) {
            array = (JSONArray) payload;
        } else if (payload instanceof JSONObject && ((JSONObject) payload).has("photos")) {
            array = ((JSONObject) payload).optJSONArray("photos");
        } else {
            array = new JSONArray();
        }

        List<PhotoItem> items = new ArrayList<PhotoItem>();
        if (array == null) {
            return items;
        }

        for (int index = 0; index < array.length(); index++) {
            Object value = array.opt(index);
            String filename = null;
            if (value instanceof JSONObject) {
                filename = ((JSONObject) value).optString("filename", null);
            } else if (value instanceof String) {
                filename = (String) value;
            }
            if (filename != null && filename.length() > 0) {
                items.add(new PhotoItem(filename, buildUploadUrl(serverBaseUrl, filename)));
            }
        }
        return items;
    }

    public PlaybackSettings fetchSettings(String serverBaseUrl) throws IOException, JSONException {
        PlaybackSettings settings = new PlaybackSettings();
        Object payload = requestJson(serverBaseUrl + "/api/settings");

        if (payload instanceof JSONObject) {
            JSONObject object = (JSONObject) payload;
            if (object.has("settings") && object.opt("settings") instanceof JSONObject) {
                applySettingsObject(settings, object.optJSONObject("settings"));
            } else if (object.has("settings") && object.opt("settings") instanceof JSONArray) {
                applySettingsArray(settings, object.optJSONArray("settings"));
            } else {
                applySettingsObject(settings, object);
            }
        } else if (payload instanceof JSONArray) {
            applySettingsArray(settings, (JSONArray) payload);
        }

        settings.displayDurationMs = clamp(settings.displayDurationMs, 1000, 600000);
        settings.transitionDurationMs = clamp(settings.transitionDurationMs, 200, settings.displayDurationMs);
        settings.autoSyncIntervalMs = clamp(settings.autoSyncIntervalMs, 5000, 3600000);
        return settings;
    }

    public byte[] downloadBytes(String imageUrl) throws IOException {
        HttpURLConnection connection = openConnection(imageUrl);
        InputStream inputStream = null;
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        try {
            int statusCode = connection.getResponseCode();
            if (statusCode < 200 || statusCode >= 300) {
                throw new IOException("HTTP " + statusCode + " for " + imageUrl);
            }
            inputStream = new BufferedInputStream(connection.getInputStream());
            byte[] buffer = new byte[8192];
            int count;
            while ((count = inputStream.read(buffer)) != -1) {
                outputStream.write(buffer, 0, count);
            }
            return outputStream.toByteArray();
        } finally {
            closeQuietly(inputStream);
            connection.disconnect();
            closeQuietly(outputStream);
        }
    }

    private Object requestJson(String url) throws IOException, JSONException {
        HttpURLConnection connection = openConnection(url);
        InputStream inputStream = null;
        BufferedReader reader = null;
        try {
            int statusCode = connection.getResponseCode();
            if (statusCode < 200 || statusCode >= 300) {
                throw new IOException("HTTP " + statusCode + " for " + url);
            }

            inputStream = new BufferedInputStream(connection.getInputStream());
            reader = new BufferedReader(new InputStreamReader(inputStream, "UTF-8"));
            StringBuilder builder = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                builder.append(line);
            }
            return new JSONTokener(builder.toString()).nextValue();
        } finally {
            closeQuietly(reader);
            closeQuietly(inputStream);
            connection.disconnect();
        }
    }

    private HttpURLConnection openConnection(String urlValue) throws IOException {
        URL url = new URL(urlValue);
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
        connection.setReadTimeout(READ_TIMEOUT_MS);
        connection.setRequestMethod("GET");
        connection.setUseCaches(false);
        connection.setDoInput(true);
        return connection;
    }

    private void applySettingsObject(PlaybackSettings settings, JSONObject object) {
        settings.displayDurationMs = readIntValue(object, "display_duration", settings.displayDurationMs);
        settings.transitionDurationMs = readIntValue(object, "transition_duration", settings.transitionDurationMs);
        settings.autoSyncIntervalMs = readIntValue(object, "auto_sync_interval", settings.autoSyncIntervalMs);
        settings.playOrder = readStringValue(object, "play_order", settings.playOrder);
        settings.fitMode = readStringValue(object, "fit_mode", settings.fitMode);
    }

    private void applySettingsArray(PlaybackSettings settings, JSONArray array) {
        for (int index = 0; index < array.length(); index++) {
            JSONObject item = array.optJSONObject(index);
            if (item == null) {
                continue;
            }
            String key = item.optString("key", "");
            String value = item.optString("value", "");
            if ("display_duration".equals(key)) {
                settings.displayDurationMs = parseInt(parseJsonEncodedString(value), settings.displayDurationMs);
            } else if ("transition_duration".equals(key)) {
                settings.transitionDurationMs = parseInt(parseJsonEncodedString(value), settings.transitionDurationMs);
            } else if ("auto_sync_interval".equals(key)) {
                settings.autoSyncIntervalMs = parseInt(parseJsonEncodedString(value), settings.autoSyncIntervalMs);
            } else if ("play_order".equals(key)) {
                settings.playOrder = parseJsonEncodedString(value);
            } else if ("fit_mode".equals(key)) {
                settings.fitMode = parseJsonEncodedString(value);
            }
        }
    }

    private int readIntValue(JSONObject object, String key, int defaultValue) {
        Object rawValue = object.opt(key);
        if (rawValue == null) {
            return defaultValue;
        }
        if (rawValue instanceof Number) {
            return ((Number) rawValue).intValue();
        }
        if (rawValue instanceof JSONObject) {
            JSONObject wrapped = (JSONObject) rawValue;
            if (wrapped.has("value")) {
                return parseInt(String.valueOf(wrapped.opt("value")), defaultValue);
            }
        }
        return parseInt(String.valueOf(rawValue), defaultValue);
    }

    private String readStringValue(JSONObject object, String key, String defaultValue) {
        Object rawValue = object.opt(key);
        if (rawValue == null) {
            return defaultValue;
        }
        if (rawValue instanceof JSONObject) {
            JSONObject wrapped = (JSONObject) rawValue;
            if (wrapped.has("value")) {
                return String.valueOf(wrapped.opt("value"));
            }
        }
        return String.valueOf(rawValue);
    }

    private String buildUploadUrl(String serverBaseUrl, String filename) throws IOException {
        return serverBaseUrl + "/uploads/" + URLEncoder.encode(filename, "UTF-8").replace("+", "%20");
    }

    private int parseInt(String value, int defaultValue) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException ignored) {
            return defaultValue;
        }
    }

    private String parseJsonEncodedString(String value) {
        if (value == null) {
            return "";
        }
        try {
            Object parsed = new JSONTokener(value).nextValue();
            if (parsed == null) {
                return "";
            }
            return String.valueOf(parsed);
        } catch (JSONException ignored) {
            return value;
        }
    }

    private int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private void closeQuietly(InputStream stream) {
        if (stream != null) {
            try {
                stream.close();
            } catch (IOException ignored) {
            }
        }
    }

    private void closeQuietly(BufferedReader reader) {
        if (reader != null) {
            try {
                reader.close();
            } catch (IOException ignored) {
            }
        }
    }

    private void closeQuietly(ByteArrayOutputStream stream) {
        try {
            stream.close();
        } catch (IOException ignored) {
        }
    }
}
