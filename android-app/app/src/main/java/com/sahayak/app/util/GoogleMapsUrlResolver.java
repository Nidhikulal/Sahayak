package com.sahayak.app.util;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class GoogleMapsUrlResolver {

    private static final String TAG = "GoogleMapsUrlResolver";

    public interface LocationResultCallback {
        void onLocationResolved(double lat, double lng, String placeName);
        void onFailure(String errorMessage);
    }

    public static class ParsedCoords {
        public double lat;
        public double lng;
        public String placeName;

        public ParsedCoords(double lat, double lng, String placeName) {
            this.lat = lat;
            this.lng = lng;
            this.placeName = placeName;
        }
    }

    /**
     * Parses a raw pasted text input or URL and resolves latitude, longitude, or location name.
     * Handles:
     * 1. Shortened Google Maps links (e.g. https://maps.app.goo.gl/..., https://goo.gl/maps/...)
     * 2. Full Google Maps URLs with @lat,lng (e.g. https://www.google.com/maps/place/.../@12.8756,74.8432,17z)
     * 3. Query params with q=lat,lng or ll=lat,lng or query=lat,lng or center=lat,lng
     * 4. Google Maps 3D/4D data params with !3dlat!4dlng
     * 5. Raw coordinates (e.g. 12.8756, 74.8432)
     * 6. Google Maps place names
     */
    public static void resolveLocationLink(String input, LocationResultCallback callback) {
        if (input == null || input.trim().isEmpty()) {
            if (callback != null) callback.onFailure("Empty input");
            return;
        }

        String raw = input.trim();

        // 1. Immediate regex parsing on raw input string
        ParsedCoords immediate = extractCoordsFromString(raw);
        if (immediate != null) {
            if (callback != null) {
                callback.onLocationResolved(immediate.lat, immediate.lng, immediate.placeName);
            }
            return;
        }

        // 2. If input contains a URL, resolve HTTP redirect in background thread
        if (raw.contains("http://") || raw.contains("https://") || raw.contains("goo.gl") || raw.contains("maps")) {
            new Thread(() -> {
                try {
                    String finalUrl = expandShortUrl(raw);
                    Log.d(TAG, "Expanded URL: " + finalUrl);

                    ParsedCoords coords = extractCoordsFromString(finalUrl);
                    if (coords == null) {
                        coords = fetchCoordsFromPageSource(finalUrl);
                    }

                    final ParsedCoords finalCoords = coords;
                    if (finalCoords != null) {
                        new Handler(Looper.getMainLooper()).post(() -> {
                            if (callback != null) {
                                callback.onLocationResolved(finalCoords.lat, finalCoords.lng, finalCoords.placeName);
                            }
                        });
                    } else {
                        String placeName = extractPlaceNameFromUrl(finalUrl);
                        if (placeName == null || placeName.isEmpty()) {
                            placeName = extractPlaceNameFromUrl(raw);
                        }
                        final String finalPlace = placeName;
                        new Handler(Looper.getMainLooper()).post(() -> {
                            if (finalPlace != null && !finalPlace.isEmpty() && callback != null) {
                                callback.onLocationResolved(0.0, 0.0, finalPlace);
                            } else if (callback != null) {
                                callback.onFailure("Could not extract location from link.");
                            }
                        });
                    }
                } catch (Exception e) {
                    Log.e(TAG, "Error resolving URL: " + e.getMessage(), e);
                    new Handler(Looper.getMainLooper()).post(() -> {
                        if (callback != null) {
                            callback.onFailure("Failed to resolve location link: " + e.getMessage());
                        }
                    });
                }
            }).start();
        } else {
            if (callback != null) {
                callback.onFailure("Invalid location link or coordinates format.");
            }
        }
    }

    public static ParsedCoords extractCoordsFromString(String text) {
        if (text == null || text.trim().isEmpty()) return null;

        // Pattern 1: Google Maps 3D/4D data params !3d12.8756!4d74.8432
        Matcher m1 = Pattern.compile("!3d(-?\\d+\\.\\d+)!4d(-?\\d+\\.\\d+)").matcher(text);
        if (m1.find()) {
            try {
                return new ParsedCoords(Double.parseDouble(m1.group(1)), Double.parseDouble(m1.group(2)), null);
            } catch (Exception ignored) {}
        }

        // Pattern 2: At symbol format @12.8756,74.8432
        Matcher m2 = Pattern.compile("@(-?\\d+\\.\\d+),(-?\\d+\\.\\d+)").matcher(text);
        if (m2.find()) {
            try {
                return new ParsedCoords(Double.parseDouble(m2.group(1)), Double.parseDouble(m2.group(2)), null);
            } catch (Exception ignored) {}
        }

        // Pattern 3: Query parameters q=12.8756,74.8432 or ll=12.8756,74.8432 or query=12.8756,74.8432
        Matcher m3 = Pattern.compile("[?&](?:q|ll|center|query|daddr|saddr|near)=(-?\\d+\\.\\d+)[,%2C]+(-?\\d+\\.\\d+)").matcher(text);
        if (m3.find()) {
            try {
                return new ParsedCoords(Double.parseDouble(m3.group(1)), Double.parseDouble(m3.group(2)), null);
            } catch (Exception ignored) {}
        }

        // Pattern 4: Path format /place/12.8756,74.8432 or /dir//12.8756,74.8432
        Matcher m4 = Pattern.compile("/(?:place|dir|search)/+@?(-?\\d+\\.\\d+)[,%2C]+(-?\\d+\\.\\d+)").matcher(text);
        if (m4.find()) {
            try {
                return new ParsedCoords(Double.parseDouble(m4.group(1)), Double.parseDouble(m4.group(2)), null);
            } catch (Exception ignored) {}
        }

        // Pattern 5: Direct lat,lng coordinates (e.g. 12.8756, 74.8432)
        Matcher m5 = Pattern.compile("(-?\\d{1,2}\\.\\d{3,})[\\s,%2C]+(-?\\d{1,3}\\.\\d{3,})").matcher(text);
        if (m5.find()) {
            try {
                return new ParsedCoords(Double.parseDouble(m5.group(1)), Double.parseDouble(m5.group(2)), null);
            } catch (Exception ignored) {}
        }

        return null;
    }

    private static String expandShortUrl(String address) throws Exception {
        Matcher urlMatcher = Pattern.compile("(https?://\\S+)").matcher(address);
        String targetUrl = urlMatcher.find() ? urlMatcher.group(1) : address;

        int redirects = 0;
        while (redirects < 6) {
            URL url = new URL(targetUrl);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(6000);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36");

            int code = conn.getResponseCode();
            if (code == HttpURLConnection.HTTP_MOVED_PERM || code == HttpURLConnection.HTTP_MOVED_TEMP || code == 307 || code == 308) {
                String loc = conn.getHeaderField("Location");
                if (loc != null && !loc.isEmpty()) {
                    targetUrl = loc.startsWith("http") ? loc : new URL(url, loc).toString();
                    redirects++;
                    continue;
                }
            }
            targetUrl = conn.getURL().toString();
            break;
        }
        return targetUrl;
    }

    private static ParsedCoords fetchCoordsFromPageSource(String urlString) {
        try {
            URL url = new URL(urlString);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(5000);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)");
            BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream()));
            StringBuilder html = new StringBuilder();
            String line;
            int lineCount = 0;
            while ((line = reader.readLine()) != null && lineCount < 100) {
                html.append(line).append("\n");
                lineCount++;
            }
            reader.close();

            return extractCoordsFromString(html.toString());
        } catch (Exception e) {
            Log.e(TAG, "Error fetching page source: " + e.getMessage());
        }
        return null;
    }

    private static String extractPlaceNameFromUrl(String url) {
        try {
            Matcher m = Pattern.compile("/place/([^/@?]+)").matcher(url);
            if (m.find()) {
                String rawName = m.group(1);
                return java.net.URLDecoder.decode(rawName, "UTF-8").replace('+', ' ');
            }
        } catch (Exception ignored) {}
        return null;
    }
}
