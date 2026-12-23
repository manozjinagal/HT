package com.manoz.habits.lan;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

import com.manoz.habits.MainActivity;
import com.manoz.habits.R;
import com.manoz.habits.photo.Photos;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Wi-Fi mode: a small web server on the phone so a laptop on the same Wi-Fi can open
 * the app in its browser and use the phone's data. Runs as a foreground service with a
 * notification, so it keeps working with the screen off or while other apps are open.
 * A laptop must first enter the 6-digit code shown on the phone; it then gets a random
 * token that it sends with every request. Nothing leaves the home network.
 */
public class LanService extends Service {
    public static final String ACTION_START = "com.manoz.habits.lan.START";
    public static final String ACTION_STOP = "com.manoz.habits.lan.STOP";
    private static final String CHANNEL = "lan";
    private static final int NOTE_ID = 7;
    private static final int MAX_BODY = 30 * 1024 * 1024;

    private static volatile boolean running;
    private static volatile int port;
    private static volatile String code = "";
    private static volatile int badTries;
    private static final Map<String, Long> lastSeen = new ConcurrentHashMap<>();
    private static volatile Runnable onStatus;

    private ServerSocket server;
    private ExecutorService pool;
    private PowerManager.WakeLock wake;
    private WifiManager.WifiLock wifi;
    private final SecureRandom rnd = new SecureRandom();

    public static void setOnStatus(Runnable r) { onStatus = r; }
    private static void statusChanged() { Runnable r = onStatus; if (r != null) r.run(); }

    /** {running, port, code, urls:[...], paired, active} for the app's settings screen. */
    public static String status(Context c) {
        try {
            JSONObject o = new JSONObject();
            o.put("running", running);
            o.put("port", port);
            o.put("code", running ? code : "");
            JSONArray urls = new JSONArray();
            if (running) for (String ip : wifiAddresses()) urls.put("http://" + ip + ":" + port);
            o.put("urls", urls);
            o.put("paired", tokens(c).size());
            long now = System.currentTimeMillis();
            int active = 0;
            for (Long t : lastSeen.values()) if (now - t < 60000) active++;
            o.put("active", active);
            return o.toString();
        } catch (Exception e) { return "{}"; }
    }

    public static void forgetLaptops(Context c) {
        prefs(c).edit().putStringSet("tokens", new HashSet<>()).apply();
        lastSeen.clear();
        statusChanged();
    }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("lan", MODE_PRIVATE); }
    private static Set<String> tokens(Context c) { return new HashSet<>(prefs(c).getStringSet("tokens", new HashSet<>())); }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) { stopSelf(); return START_NOT_STICKY; }
        if (running) { showNotification(); return START_STICKY; }
        code = String.format(Locale.US, "%06d", rnd.nextInt(1000000));
        badTries = 0;
        showNotification();
        try {
            server = null;
            for (int p = 8080; p <= 8090 && server == null; p++) {
                try {
                    ServerSocket s = new ServerSocket();
                    s.setReuseAddress(true);
                    s.bind(new InetSocketAddress(p));
                    server = s;
                    port = p;
                } catch (Exception ignored) { }
            }
            if (server == null) throw new Exception("No free port");
        } catch (Exception e) { stopSelf(); return START_NOT_STICKY; }
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "habits:lan");
        wake.acquire();
        WifiManager wm = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
        if (wm != null) {
            //noinspection deprecation
            wifi = wm.createWifiLock(Build.VERSION.SDK_INT >= 29 ? WifiManager.WIFI_MODE_FULL_LOW_LATENCY : WifiManager.WIFI_MODE_FULL_HIGH_PERF, "habits:lan");
            wifi.acquire();
        }
        running = true;
        pool = Executors.newFixedThreadPool(4);
        new Thread(this::acceptLoop, "lan-accept").start();
        showNotification();
        statusChanged();
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        running = false;
        try { if (server != null) server.close(); } catch (Exception ignored) { }
        if (pool != null) pool.shutdownNow();
        if (wake != null && wake.isHeld()) wake.release();
        if (wifi != null && wifi.isHeld()) wifi.release();
        lastSeen.clear();
        statusChanged();
        super.onDestroy();
    }

    private void showNotification() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Laptop over Wi-Fi", NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("Shown while your laptop can use Habits over Wi-Fi");
            nm.createNotificationChannel(ch);
        }
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class).putExtra("open", "settings-lan"),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop = PendingIntent.getService(this, 1, new Intent(this, LanService.class).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE);
        List<String> ips = wifiAddresses();
        String where = ips.isEmpty() ? "Connect this phone to Wi-Fi" : "Open http://" + ips.get(0) + ":" + (port == 0 ? 8080 : port) + " on your laptop";
        Notification n = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_note)
                .setContentTitle("Habits is open to your laptop")
                .setContentText(where + ". Code " + code)
                .setStyle(new Notification.BigTextStyle().bigText(where + "\nPairing code: " + code))
                .setContentIntent(open)
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(null, "Stop", stop).build())
                .build();
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTE_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
        else startForeground(NOTE_ID, n);
    }

    static List<String> wifiAddresses() {
        List<String> wlan = new ArrayList<>(), other = new ArrayList<>();
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                String name = ni.getName();
                if (name.startsWith("rmnet") || name.startsWith("ccmni") || name.startsWith("dummy") || name.startsWith("tun")) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (a instanceof Inet4Address && a.isSiteLocalAddress()) {
                        (name.startsWith("wlan") || name.startsWith("ap") || name.startsWith("swlan") ? wlan : other).add(a.getHostAddress());
                    }
                }
            }
        } catch (Exception ignored) { }
        wlan.addAll(other);
        return wlan;
    }

    private void acceptLoop() {
        while (running) {
            try {
                Socket s = server.accept();
                s.setSoTimeout(30000);
                pool.execute(() -> handle(s));
            } catch (Exception e) {
                if (!running) return;
            }
        }
    }

    // ---- a very small HTTP/1.1 server: one request per connection ----

    private void handle(Socket s) {
        try (Socket sock = s) {
            InputStream in = new BufferedInputStream(sock.getInputStream());
            String line = readLine(in);
            if (line == null) return;
            String[] parts = line.split(" ");
            if (parts.length < 2) return;
            String method = parts[0], target = parts[1];
            int len = 0;
            String token = "", range = "";
            String h;
            while ((h = readLine(in)) != null && !h.isEmpty()) {
                int i = h.indexOf(':');
                if (i < 0) continue;
                String k = h.substring(0, i).trim().toLowerCase(Locale.US), v = h.substring(i + 1).trim();
                if (k.equals("content-length")) len = Integer.parseInt(v);
                else if (k.equals("x-token")) token = v;
                else if (k.equals("range")) range = v;
            }
            if (len < 0 || len > MAX_BODY) { send(sock, 413, "text/plain", "Too large".getBytes()); return; }
            byte[] body = new byte[len];
            int got = 0;
            while (got < len) { int n = in.read(body, got, len - got); if (n < 0) break; got += n; }
            String path = target, query = "";
            int q = target.indexOf('?');
            if (q >= 0) { path = target.substring(0, q); query = target.substring(q + 1); }
            if (method.equals("GET") && path.startsWith("/api/rec/")) { serveRecording(sock, path, query, token, range); return; }
            if (method.equals("GET") && path.startsWith("/api/photo/")) { servePhoto(sock, path, query, token); return; }
            route(sock, method, path, query, token, new String(body, 0, got, StandardCharsets.UTF_8));
        } catch (Exception ignored) { }
    }

    private void route(Socket s, String method, String path, String query, String token, String body) throws Exception {
        if (method.equals("GET") && (path.equals("/") || path.equals("/index.html"))) {
            String html = new String(readAsset("index.html"), StandardCharsets.UTF_8)
                    .replaceFirst("<head>", "<head>\n<script>window.HT_LAN = true;</script>");
            send(s, 200, "text/html; charset=utf-8", html.getBytes(StandardCharsets.UTF_8));
            return;
        }
        if (method.equals("GET") && path.startsWith("/fonts/") && !path.contains("..")) {
            send(s, 200, path.endsWith(".woff2") ? "font/woff2" : "text/plain", readAsset(path.substring(1)));
            return;
        }
        if (method.equals("POST") && path.equals("/api/pair")) {
            String c = "";
            try { c = new JSONObject(body).optString("code"); } catch (Exception ignored) { }
            if (badTries >= 5) { json(s, 429, "{\"error\":\"Too many wrong codes. Stop and start Wi-Fi mode on the phone for a new code.\"}"); return; }
            if (!c.equals(code)) { badTries++; json(s, 403, "{\"error\":\"That code doesn't match the one on your phone.\"}"); return; }
            byte[] b = new byte[24];
            rnd.nextBytes(b);
            StringBuilder t = new StringBuilder();
            for (byte x : b) t.append(String.format(Locale.US, "%02x", x));
            Set<String> all = tokens(this);
            all.add(t.toString());
            prefs(this).edit().putStringSet("tokens", all).apply();
            lastSeen.put(t.toString(), System.currentTimeMillis());
            statusChanged();
            json(s, 200, "{\"token\":\"" + t + "\"}");
            return;
        }
        if (path.startsWith("/api/")) {
            if (token.isEmpty() || !tokens(this).contains(token)) { json(s, 401, "{\"error\":\"Not paired\"}"); return; }
            Long before = lastSeen.put(token, System.currentTimeMillis());
            if (before == null || System.currentTimeMillis() - before > 60000) statusChanged();
            if (path.equals("/api/data") && method.equals("GET")) { json(s, 200, LanStore.get(this)); return; }
            if (path.equals("/api/rev") && method.equals("GET")) { json(s, 200, "{\"rev\":" + LanStore.rev(this) + "}"); return; }
            if (path.equals("/api/data") && method.equals("PUT")) {
                int expect = -1;
                for (String kv : query.split("&")) if (kv.startsWith("rev=")) expect = Integer.parseInt(kv.substring(4));
                int r = LanStore.put(this, body, expect, true);
                json(s, r > 0 ? 200 : 409, r > 0 ? "{\"rev\":" + r + "}" : "{\"error\":\"changed\"}");
                return;
            }
            // Prescription photos added or removed on the laptop; the picture arrives as base64 JPEG.
            if (path.startsWith("/api/photo/") && (method.equals("PUT") || method.equals("DELETE"))) {
                String id = path.substring("/api/photo/".length());
                boolean ok = false;
                if (method.equals("DELETE")) ok = Photos.delete(this, id);
                else try { ok = Photos.saveNew(this, id, android.util.Base64.decode(body, android.util.Base64.DEFAULT)); } catch (Exception ignored) { }
                json(s, ok ? 200 : 404, ok ? "{\"ok\":true}" : "{\"error\":\"photo\"}");
                return;
            }
        }
        send(s, 404, "text/plain", "Not found".getBytes());
    }

    /** Sends a prescription photo to the laptop. An <img> can't add headers, so the token comes in the link. */
    private void servePhoto(Socket s, String path, String query, String token) throws Exception {
        if (token.isEmpty()) for (String kv : query.split("&")) if (kv.startsWith("t=")) token = kv.substring(2);
        if (token.isEmpty() || !tokens(this).contains(token)) { json(s, 401, "{\"error\":\"Not paired\"}"); return; }
        lastSeen.put(token, System.currentTimeMillis());
        String id = path.substring("/api/photo/".length());
        java.io.File f = Photos.file(this, id);
        if (f == null || !f.isFile()) { send(s, 404, "text/plain", "Not on the phone".getBytes()); return; }
        send(s, 200, "image/jpeg", java.nio.file.Files.readAllBytes(f.toPath()));
    }

    /** Streams a journal voice note to the laptop's audio player. The player can't add headers,
     *  so the token may come in the link (?t=...). Supports Range so the laptop can seek. */
    private void serveRecording(Socket s, String path, String query, String token, String range) throws Exception {
        if (token.isEmpty()) for (String kv : query.split("&")) if (kv.startsWith("t=")) token = kv.substring(2);
        if (token.isEmpty() || !tokens(this).contains(token)) { json(s, 401, "{\"error\":\"Not paired\"}"); return; }
        lastSeen.put(token, System.currentTimeMillis());
        String id = path.substring("/api/rec/".length());
        if (id.endsWith(".m4a")) id = id.substring(0, id.length() - 4);
        java.io.File f = com.manoz.habits.rec.Recorder.file(this, id);
        if (f == null || !f.isFile()) { send(s, 404, "text/plain", "Not on the phone".getBytes()); return; }
        long total = f.length(), from = 0, to = total - 1;
        boolean partial = false;
        if (range.startsWith("bytes=")) {
            try {
                String[] r = range.substring(6).split(",")[0].trim().split("-", -1);
                if (r[0].isEmpty()) { from = Math.max(0, total - Long.parseLong(r[1])); }
                else { from = Long.parseLong(r[0]); if (r.length > 1 && !r[1].isEmpty()) to = Math.min(total - 1, Long.parseLong(r[1])); }
                partial = true;
            } catch (Exception ignored) { from = 0; to = total - 1; }
        }
        if (from > to || from >= total) {
            String head = "HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */" + total + "\r\nContent-Length: 0\r\nConnection: close\r\n\r\n";
            s.getOutputStream().write(head.getBytes(StandardCharsets.ISO_8859_1));
            return;
        }
        long len = to - from + 1;
        String head = "HTTP/1.1 " + (partial ? "206 Partial Content" : "200 OK") + "\r\nContent-Type: audio/mp4\r\nContent-Length: " + len
                + "\r\nAccept-Ranges: bytes\r\n" + (partial ? "Content-Range: bytes " + from + "-" + to + "/" + total + "\r\n" : "")
                + "Cache-Control: private, max-age=3600\r\nX-Content-Type-Options: nosniff\r\nReferrer-Policy: no-referrer\r\nConnection: close\r\n\r\n";
        OutputStream o = s.getOutputStream();
        o.write(head.getBytes(StandardCharsets.ISO_8859_1));
        try (java.io.RandomAccessFile r = new java.io.RandomAccessFile(f, "r")) {
            r.seek(from);
            byte[] b = new byte[65536];
            long left = len;
            while (left > 0) {
                int n = r.read(b, 0, (int) Math.min(b.length, left));
                if (n < 0) break;
                o.write(b, 0, n);
                left -= n;
            }
        }
        o.flush();
    }

    private byte[] readAsset(String name) throws Exception {
        try (InputStream a = getAssets().open(name)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[16384];
            int n;
            while ((n = a.read(b)) > 0) o.write(b, 0, n);
            return o.toByteArray();
        }
    }

    private static void json(Socket s, int code, String text) throws Exception {
        send(s, code, "application/json; charset=utf-8", text.getBytes(StandardCharsets.UTF_8));
    }

    private static void send(Socket s, int code, String type, byte[] body) throws Exception {
        String reason = code == 200 ? "OK" : code == 404 ? "Not Found" : code == 401 ? "Unauthorized" : code == 403 ? "Forbidden" : code == 409 ? "Conflict" : "Error";
        String head = "HTTP/1.1 " + code + " " + reason + "\r\nContent-Type: " + type + "\r\nContent-Length: " + body.length
                + "\r\nCache-Control: no-store\r\nX-Content-Type-Options: nosniff\r\nReferrer-Policy: no-referrer\r\nConnection: close\r\n\r\n";
        OutputStream o = s.getOutputStream();
        o.write(head.getBytes(StandardCharsets.ISO_8859_1));
        o.write(body);
        o.flush();
    }

    private static String readLine(InputStream in) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) != -1) {
            if (c == '\n') break;
            if (c != '\r') b.write(c);
            if (b.size() > 16384) throw new Exception("line too long");
        }
        if (c == -1 && b.size() == 0) return null;
        return b.toString("ISO-8859-1");
    }
}
