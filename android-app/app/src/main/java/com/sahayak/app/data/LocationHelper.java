package com.sahayak.app.data;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.widget.Toast;

import androidx.core.content.ContextCompat;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.Priority;
import com.google.android.gms.tasks.CancellationTokenSource;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Shared helper for resolving Google Maps links (including shortened maps.app.goo.gl links),
 * searching places, reverse-geocoding coordinates, and fetching current GPS location.
 */
public final class LocationHelper {

    private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool();
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    public static class LocationResult {
        public final double latitude;
        public final double longitude;
        public final Address address;
        public final String displayLabel;

        public LocationResult(double latitude, double longitude, Address address, String displayLabel) {
            this.latitude = latitude;
            this.longitude = longitude;
            this.address = address;
            this.displayLabel = displayLabel;
        }
    }

    public interface LocationCallback {
        void onSuccess(LocationResult result);
        void onFailure(String errorMessage);
    }

    private LocationHelper() {}

    public static boolean hasLocationPermission(Context context) {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    public static boolean isLocationEnabled(Context context) {
        LocationManager lm = (LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
        if (lm == null) return false;
        boolean gps = false;
        boolean net = false;
        try { gps = lm.isProviderEnabled(LocationManager.GPS_PROVIDER); } catch (Exception ignored) {}
        try { net = lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER); } catch (Exception ignored) {}
        return gps || net;
    }

    /**
     * Resolves a pasted Google Maps link (shortened or full), raw coordinates, or place text.
     */
    public static void resolvePastedLocation(Context context, String rawInput, LocationCallback callback) {
        if (rawInput == null || rawInput.trim().isEmpty()) {
            MAIN_HANDLER.post(() -> callback.onFailure("Please paste a Google Maps link or coordinates."));
            return;
        }
        final Context appCtx = context.getApplicationContext();
        final String input = rawInput.trim();

        EXECUTOR.execute(() -> {
            try {
                // 1. Check if coordinates are already directly present in the input
                double[] coords = extractCoordsFromText(input);
                if (coords != null) {
                    reverseGeocodeSync(appCtx, coords[0], coords[1], callback);
                    return;
                }

                // 2. If there is a URL (e.g. https://maps.app.goo.gl/...), expand redirects and parse
                Matcher urlMatcher = Pattern.compile("(https?://\\S+)").matcher(input);
                if (urlMatcher.find()) {
                    String urlStr = urlMatcher.group(1);
                    if (urlStr != null) {
                        ResolvedUrl resolved = expandUrl(urlStr);
                        double[] urlCoords = extractCoordsFromText(resolved.finalUrl);
                        if (urlCoords == null && resolved.htmlSnippet != null) {
                            urlCoords = extractCoordsFromText(resolved.htmlSnippet);
                        }
                        if (urlCoords != null) {
                            reverseGeocodeSync(appCtx, urlCoords[0], urlCoords[1], callback);
                            return;
                        }

                        // Try extracting place name from expanded URL or HTML meta tags
                        String placeQuery = extractPlaceName(resolved.finalUrl, resolved.htmlSnippet);
                        if (placeQuery != null && !placeQuery.isEmpty()) {
                            geocodeNameSync(appCtx, placeQuery, callback);
                            return;
                        }
                    }
                }

                // 3. Fallback: strip URLs if any and geocode remaining text
                String cleanText = input.replaceAll("https?://\\S+", "").trim();
                if (!cleanText.isEmpty()) {
                    geocodeNameSync(appCtx, cleanText, callback);
                } else {
                    MAIN_HANDLER.post(() -> callback.onFailure("Could not extract location from that link. Try opening it in Google Maps and sharing coordinates, or search the area name."));
                }
            } catch (Exception e) {
                MAIN_HANDLER.post(() -> callback.onFailure("Could not resolve link: " + e.getMessage()));
            }
        });
    }

    public static void searchByName(Context context, String query, LocationCallback callback) {
        if (query == null || query.trim().isEmpty()) {
            MAIN_HANDLER.post(() -> callback.onFailure("Enter an area, city, or landmark to search."));
            return;
        }
        final Context appCtx = context.getApplicationContext();
        EXECUTOR.execute(() -> geocodeNameSync(appCtx, query.trim(), callback));
    }

    public static void reverseGeocode(Context context, double lat, double lng, LocationCallback callback) {
        final Context appCtx = context.getApplicationContext();
        EXECUTOR.execute(() -> reverseGeocodeSync(appCtx, lat, lng, callback));
    }

    @SuppressLint("MissingPermission")
    public static void fetchCurrentLocation(Context context, FusedLocationProviderClient fusedClient, LocationCallback callback) {
        if (!hasLocationPermission(context)) {
            MAIN_HANDLER.post(() -> callback.onFailure("PERMISSION_REQUIRED"));
            return;
        }
        if (!isLocationEnabled(context)) {
            MAIN_HANDLER.post(() -> {
                Toast.makeText(context, "Please turn ON Location (GPS) in device settings.", Toast.LENGTH_LONG).show();
                try {
                    Intent intent = new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS);
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    context.startActivity(intent);
                } catch (Exception ignored) {}
                callback.onFailure("Location services are turned off.");
            });
            return;
        }

        final Context appCtx = context.getApplicationContext();
        CancellationTokenSource cts = new CancellationTokenSource();

        fusedClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.getToken())
                .addOnSuccessListener(loc -> {
                    if (loc != null) {
                        reverseGeocode(appCtx, loc.getLatitude(), loc.getLongitude(), callback);
                    } else {
                        // Fallback 1: Balanced accuracy
                        fusedClient.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, null)
                                .addOnSuccessListener(balLoc -> {
                                    if (balLoc != null) {
                                        reverseGeocode(appCtx, balLoc.getLatitude(), balLoc.getLongitude(), callback);
                                    } else {
                                        // Fallback 2: Fused last location
                                        fusedClient.getLastLocation().addOnSuccessListener(lastLoc -> {
                                            if (lastLoc != null) {
                                                reverseGeocode(appCtx, lastLoc.getLatitude(), lastLoc.getLongitude(), callback);
                                            } else {
                                                // Fallback 3: Android LocationManager last known
                                                Location lmLoc = getLastKnownFromManager(appCtx);
                                                if (lmLoc != null) {
                                                    reverseGeocode(appCtx, lmLoc.getLatitude(), lmLoc.getLongitude(), callback);
                                                } else {
                                                    MAIN_HANDLER.post(() -> callback.onFailure(
                                                            "GPS fix unavailable right now. Make sure Location is ON (or paste a Google Maps link / search area)."));
                                                }
                                            }
                                        }).addOnFailureListener(e -> tryManagerFallback(appCtx, callback, e.getMessage()));
                                    }
                                })
                                .addOnFailureListener(e -> tryManagerFallback(appCtx, callback, e.getMessage()));
                    }
                })
                .addOnFailureListener(e -> tryManagerFallback(appCtx, callback, e.getMessage()));
    }

    private static void tryManagerFallback(Context appCtx, LocationCallback callback, String errMsg) {
        Location lmLoc = getLastKnownFromManager(appCtx);
        if (lmLoc != null) {
            reverseGeocode(appCtx, lmLoc.getLatitude(), lmLoc.getLongitude(), callback);
        } else {
            MAIN_HANDLER.post(() -> callback.onFailure("Could not get GPS location: " + errMsg));
        }
    }

    @SuppressLint("MissingPermission")
    private static Location getLastKnownFromManager(Context context) {
        try {
            LocationManager lm = (LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
            if (lm == null) return null;
            Location gps = null;
            Location net = null;
            try { gps = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER); } catch (Exception ignored) {}
            try { net = lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER); } catch (Exception ignored) {}
            if (gps != null && net != null) {
                return gps.getTime() >= net.getTime() ? gps : net;
            }
            return gps != null ? gps : net;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static void reverseGeocodeSync(Context appCtx, double lat, double lng, LocationCallback callback) {
        Address resolvedAddress = null;
        try {
            Geocoder geocoder = new Geocoder(appCtx, Locale.getDefault());
            List<Address> addresses = geocoder.getFromLocation(lat, lng, 1);
            if (addresses != null && !addresses.isEmpty()) {
                resolvedAddress = addresses.get(0);
            }
        } catch (Exception ignored) {}

        String label = String.format(Locale.US, "%.4f° N, %.4f° E", lat, lng);
        if (resolvedAddress != null && resolvedAddress.getAddressLine(0) != null) {
            label = resolvedAddress.getAddressLine(0) + " (" + label + ")";
        }
        final LocationResult res = new LocationResult(lat, lng, resolvedAddress, label);
        MAIN_HANDLER.post(() -> callback.onSuccess(res));
    }

    private static void geocodeNameSync(Context appCtx, String query, LocationCallback callback) {
        try {
            Geocoder geocoder = new Geocoder(appCtx, Locale.getDefault());
            List<Address> addresses = geocoder.getFromLocationName(query, 5);
            if (addresses != null && !addresses.isEmpty()) {
                Address addr = addresses.get(0);
                double lat = addr.hasLatitude() ? addr.getLatitude() : 0.0;
                double lng = addr.hasLongitude() ? addr.getLongitude() : 0.0;
                String label = addr.getAddressLine(0) != null ? addr.getAddressLine(0) : query;
                final LocationResult res = new LocationResult(lat, lng, addr, label);
                MAIN_HANDLER.post(() -> callback.onSuccess(res));
            } else {
                MAIN_HANDLER.post(() -> callback.onFailure("Could not resolve address for \"" + query + "\". Try adding city name."));
            }
        } catch (Exception e) {
            MAIN_HANDLER.post(() -> callback.onFailure("Search error: " + e.getMessage()));
        }
    }

    private static class ResolvedUrl {
        String finalUrl;
        String htmlSnippet;
    }

    private static ResolvedUrl expandUrl(String startUrl) {
        ResolvedUrl result = new ResolvedUrl();
        result.finalUrl = startUrl;
        String currentUrl = startUrl;

        for (int hop = 0; hop < 8; hop++) {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(currentUrl);
                conn = (HttpURLConnection) url.openConnection();
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(6000);
                conn.setReadTimeout(6000);
                conn.setRequestMethod("GET");
                conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36");

                int code = conn.getResponseCode();
                if (code >= 300 && code < 400) {
                    String location = conn.getHeaderField("Location");
                    if (location == null || location.isEmpty()) break;
                    if (location.startsWith("/")) {
                        URL base = new URL(currentUrl);
                        location = base.getProtocol() + "://" + base.getHost() + location;
                    }
                    currentUrl = location;
                    result.finalUrl = currentUrl;
                    // Stop early if the redirect URL already contains exact coordinates
                    if (extractCoordsFromText(currentUrl) != null) {
                        break;
                    }
                } else {
                    // Read a snippet of the HTML in case coordinates/place title are embedded in meta/js
                    StringBuilder sb = new StringBuilder();
                    try (BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                        char[] buf = new char[4096];
                        int read;
                        int total = 0;
                        while ((read = reader.read(buf)) != -1 && total < 65536) {
                            sb.append(buf, 0, read);
                            total += read;
                        }
                    } catch (Exception ignored) {}
                    result.htmlSnippet = sb.toString();
                    break;
                }
            } catch (Exception ignored) {
                break;
            } finally {
                if (conn != null) conn.disconnect();
            }
        }
        return result;
    }

    private static double[] extractCoordsFromText(String text) {
        if (text == null || text.isEmpty()) return null;

        // Pattern 1: Google Maps exact pin !3d<lat>!4d<lng>
        Matcher mPin = Pattern.compile("!3d(-?\\d{1,3}\\.\\d+)!4d(-?\\d{1,3}\\.\\d+)").matcher(text);
        if (mPin.find()) {
            double[] c = parseValidCoords(mPin.group(1), mPin.group(2));
            if (c != null) return c;
        }

        // Pattern 2: @lat,lng (map center in Google Maps URLs)
        Matcher mAt = Pattern.compile("@(-?\\d{1,3}\\.\\d+),(-?\\d{1,3}\\.\\d+)").matcher(text);
        if (mAt.find()) {
            double[] c = parseValidCoords(mAt.group(1), mAt.group(2));
            if (c != null) return c;
        }

        // Pattern 3: q=lat,lng / query=lat,lng / ll=lat,lng / center=lat,lng
        Matcher mParam = Pattern.compile("(?:q|query|ll|center)=(-?\\d{1,3}\\.\\d+)(?:,|%2C|\\s|\\+)+(-?\\d{1,3}\\.\\d+)").matcher(text);
        if (mParam.find()) {
            double[] c = parseValidCoords(mParam.group(1), mParam.group(2));
            if (c != null) return c;
        }

        // Pattern 4: Plain "lat, lng"
        Matcher mPlain = Pattern.compile("(-?\\d{1,3}\\.\\d{3,})[\\s,]+(-?\\d{1,3}\\.\\d{3,})").matcher(text);
        if (mPlain.find()) {
            double[] c = parseValidCoords(mPlain.group(1), mPlain.group(2));
            if (c != null) return c;
        }

        return null;
    }

    private static double[] parseValidCoords(String latStr, String lngStr) {
        try {
            double lat = Double.parseDouble(latStr);
            double lng = Double.parseDouble(lngStr);
            if (lat >= -90.0 && lat <= 90.0 && lng >= -180.0 && lng <= 180.0 && (lat != 0.0 || lng != 0.0)) {
                return new double[]{lat, lng};
            }
        } catch (Exception ignored) {}
        return null;
    }

    private static String extractPlaceName(String url, String html) {
        if (url != null) {
            try {
                Matcher placeMatcher = Pattern.compile("/maps/place/([^/@?]+)").matcher(url);
                if (placeMatcher.find() && placeMatcher.group(1) != null) {
                    return URLDecoder.decode(placeMatcher.group(1).replace('+', ' '), "UTF-8").trim();
                }
                Uri uri = Uri.parse(url);
                String q = uri.getQueryParameter("q");
                if (q != null && !q.trim().isEmpty()) {
                    return q.trim();
                }
            } catch (Exception ignored) {}
        }
        if (html != null) {
            Matcher ogTitle = Pattern.compile("<meta[^>]+property=[\"']og:title[\"'][^>]+content=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE).matcher(html);
            if (ogTitle.find() && ogTitle.group(1) != null) {
                String title = ogTitle.group(1).replace(" - Google Maps", "").trim();
                if (!title.isEmpty() && !title.equalsIgnoreCase("Google Maps")) {
                    return title;
                }
            }
        }
        return null;
    }
}
