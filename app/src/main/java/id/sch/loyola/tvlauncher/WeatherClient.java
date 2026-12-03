package id.sch.loyola.tvlauncher;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;

import javax.net.ssl.SSLException;

/**
 * Cuaca dari Open-Meteo (gratis, tanpa API key).
 * Data terakhir disimpan di SharedPreferences supaya dashboard tetap tampil saat offline.
 */
final class WeatherClient {

    static final String DEFAULT_CITY = "Semarang";
    static final double DEFAULT_LAT = -6.9932;
    static final double DEFAULT_LON = 110.4203;

    static final class Weather {
        double temp, feels, wind;
        int humidity, code;
        boolean isDay = true;
        long fetchedAt;
        String[] days = new String[0];
        int[] dayCodes = new int[0];
        double[] max = new double[0];
        double[] min = new double[0];
    }

    static final class Place {
        final String name;
        final double lat, lon;

        Place(String name, double lat, double lon) {
            this.name = name;
            this.lat = lat;
            this.lon = lon;
        }
    }

    private final SharedPreferences prefs;

    WeatherClient(Context c) {
        prefs = c.getSharedPreferences("weather", Context.MODE_PRIVATE);
    }

    String city() {
        return prefs.getString("city", DEFAULT_CITY);
    }

    private double lat() {
        return Double.longBitsToDouble(prefs.getLong("lat", Double.doubleToLongBits(DEFAULT_LAT)));
    }

    private double lon() {
        return Double.longBitsToDouble(prefs.getLong("lon", Double.doubleToLongBits(DEFAULT_LON)));
    }

    void setLocation(Place p) {
        prefs.edit()
                .putString("city", p.name)
                .putLong("lat", Double.doubleToLongBits(p.lat))
                .putLong("lon", Double.doubleToLongBits(p.lon))
                .remove("json")
                .putLong("ts", 0)
                .apply();
    }

    /** Umur data cuaca tersimpan (ms). Long.MAX_VALUE jika belum ada. */
    long ageMs() {
        long ts = prefs.getLong("ts", 0);
        return ts == 0 ? Long.MAX_VALUE : System.currentTimeMillis() - ts;
    }

    Weather cached() {
        String json = prefs.getString("json", null);
        if (json == null) return null;
        try {
            Weather w = parse(json);
            w.fetchedAt = prefs.getLong("ts", 0);
            return w;
        } catch (Exception e) {
            return null;
        }
    }

    Weather fetch() throws Exception {
        final double lat = lat(), lon = lon();
        String path = String.format(Locale.US,
                "api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f"
                        + "&current=temperature_2m,relative_humidity_2m,apparent_temperature,is_day,weather_code,wind_speed_10m"
                        + "&daily=weather_code,temperature_2m_max,temperature_2m_min"
                        + "&timezone=auto&forecast_days=4",
                lat, lon);
        String json = get(path);
        // Lokasi diganti saat sedang memuat -> buang hasil lama
        if (lat != lat() || lon != lon()) throw new IOException("lokasi berubah");
        Weather w = parse(json);
        long now = System.currentTimeMillis();
        w.fetchedAt = now;
        prefs.edit().putString("json", json).putLong("ts", now).apply();
        return w;
    }

    /** Cari koordinat dari nama kota. null jika tidak ditemukan. */
    Place geocode(String name) throws Exception {
        String json = get("geocoding-api.open-meteo.com/v1/search?count=1&language=id&format=json&name="
                + Uri.encode(name));
        JSONArray results = new JSONObject(json).optJSONArray("results");
        if (results == null || results.length() == 0) return null;
        JSONObject o = results.getJSONObject(0);
        String n = o.optString("name", name);
        String region = o.optString("admin1", "");
        if (!region.isEmpty() && !region.equalsIgnoreCase(n)) n = n + ", " + region;
        return new Place(n, o.getDouble("latitude"), o.getDouble("longitude"));
    }

    // ---------------------------------------------------------------- jaringan

    private static String get(String hostAndPath) throws IOException {
        try {
            return request("https://" + hostAndPath);
        } catch (SSLException e) {
            // TV lama (Android <= 7.0) sering gagal verifikasi sertifikat baru -> coba HTTP
            return request("http://" + hostAndPath);
        }
    }

    private static String request(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(10000);
        c.setRequestProperty("User-Agent", "LoyolaTV/1.0");
        try {
            int code = c.getResponseCode();
            if (code != 200) throw new IOException("HTTP " + code);
            BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            br.close();
            return sb.toString();
        } finally {
            c.disconnect();
        }
    }

    // ---------------------------------------------------------------- parsing

    static Weather parse(String json) throws Exception {
        JSONObject root = new JSONObject(json);
        JSONObject cur = root.getJSONObject("current");
        Weather w = new Weather();
        w.temp = cur.getDouble("temperature_2m");
        w.feels = cur.optDouble("apparent_temperature", w.temp);
        w.humidity = cur.optInt("relative_humidity_2m", 0);
        w.wind = cur.optDouble("wind_speed_10m", 0);
        w.code = cur.optInt("weather_code", 0);
        w.isDay = cur.optInt("is_day", 1) == 1;

        JSONObject d = root.optJSONObject("daily");
        if (d != null) {
            JSONArray t = d.getJSONArray("time");
            JSONArray c = d.getJSONArray("weather_code");
            JSONArray mx = d.getJSONArray("temperature_2m_max");
            JSONArray mn = d.getJSONArray("temperature_2m_min");
            int n = t.length();
            w.days = new String[n];
            w.dayCodes = new int[n];
            w.max = new double[n];
            w.min = new double[n];
            for (int i = 0; i < n; i++) {
                w.days[i] = t.getString(i);
                w.dayCodes[i] = c.optInt(i, 0);
                w.max[i] = mx.optDouble(i, 0);
                w.min[i] = mn.optDouble(i, 0);
            }
        }
        return w;
    }

    /** Kode cuaca WMO -> teks Indonesia */
    static String describe(int code) {
        switch (code) {
            case 0: return "Cerah";
            case 1: return "Cerah berawan";
            case 2: return "Berawan sebagian";
            case 3: return "Mendung";
            case 45: case 48: return "Berkabut";
            case 51: case 53: case 55: return "Gerimis";
            case 56: case 57: return "Gerimis dingin";
            case 61: return "Hujan ringan";
            case 63: return "Hujan sedang";
            case 65: return "Hujan lebat";
            case 66: case 67: return "Hujan dingin";
            case 71: case 73: case 75: case 77: return "Salju";
            case 80: return "Hujan lokal ringan";
            case 81: return "Hujan lokal";
            case 82: return "Hujan lokal lebat";
            case 85: case 86: return "Hujan salju";
            case 95: return "Badai petir";
            case 96: case 99: return "Badai petir & es";
            default: return "—";
        }
    }

    static String emoji(int code, boolean day) {
        if (code == 0) return day ? "☀️" : "🌙";
        if (code == 1) return day ? "🌤️" : "🌙";
        if (code == 2) return "⛅";
        if (code == 3) return "☁️";
        if (code == 45 || code == 48) return "🌫️";
        if (code >= 51 && code <= 57) return "🌦️";
        if (code >= 61 && code <= 67) return "🌧️";
        if (code >= 71 && code <= 77) return "❄️";
        if (code == 80 || code == 81) return "🌦️";
        if (code == 82) return "🌧️";
        if (code == 85 || code == 86) return "❄️";
        if (code >= 95) return "⛈️";
        return "🌡️";
    }
}
