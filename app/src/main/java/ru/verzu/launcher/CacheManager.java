package ru.verzu.launcher;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class CacheManager {
    public interface Listener {
        void onStatus(String message);
        void onProgress(int percent);
        void onComplete(String message);
        void onError(String message);
    }

    private static final String MANIFEST_URL =
            "https://raw.githubusercontent.com/verik0082025-coder/blackrusisa/main/cache/manifest.json";
    private static final int CONNECT_TIMEOUT = 15000;
    private static final int READ_TIMEOUT = 30000;

    private final Context context;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    public CacheManager(Context context) {
        this.context = context.getApplicationContext();
    }

    public void checkAndDownload(Listener listener) {
        executor.execute(() -> {
            try {
                postStatus(listener, "Получаем список файлов…");
                JSONObject manifest = new JSONObject(readText(MANIFEST_URL));
                JSONArray files = manifest.optJSONArray("files");
                if (files == null || files.length() == 0) {
                    postComplete(listener, "Манифест доступен. Игровые файлы пока не добавлены.");
                    return;
                }

                File root = new File(context.getExternalFilesDir(null), "game-cache");
                if (!root.exists() && !root.mkdirs()) {
                    throw new Exception("Не удалось создать папку кэша");
                }

                int total = files.length();
                int completed = 0;
                for (int i = 0; i < total; i++) {
                    JSONObject item = files.getJSONObject(i);
                    String relativePath = item.getString("path");
                    String url = item.getString("url");
                    String expectedHash = item.getString("sha256").toLowerCase();
                    if (!url.startsWith("https://")) throw new Exception("Разрешены только HTTPS-ссылки");
                    if (relativePath.startsWith("/") || relativePath.contains("..") || relativePath.contains("\\")) {
                        throw new Exception("Недопустимый путь файла: " + relativePath);
                    }

                    File target = new File(root, relativePath);
                    if (!target.getCanonicalPath().startsWith(root.getCanonicalPath() + File.separator)) {
                        throw new Exception("Недопустимый путь назначения");
                    }
                    File parent = target.getParentFile();
                    if (parent != null && !parent.exists() && !parent.mkdirs()) {
                        throw new Exception("Не удалось создать папку: " + relativePath);
                    }

                    if (target.isFile() && expectedHash.equals(sha256(target))) {
                        completed++;
                        postProgress(listener, completed * 100 / total);
                        continue;
                    }

                    postStatus(listener, "Скачивание: " + relativePath);
                    File temp = new File(target.getAbsolutePath() + ".part");
                    download(url, temp);
                    if (!expectedHash.equals(sha256(temp))) {
                        temp.delete();
                        throw new Exception("Контрольная сумма не совпала: " + relativePath);
                    }
                    if (target.exists() && !target.delete()) throw new Exception("Не удалось заменить файл");
                    if (!temp.renameTo(target)) throw new Exception("Не удалось сохранить файл: " + relativePath);

                    completed++;
                    postProgress(listener, completed * 100 / total);
                }
                postComplete(listener, "Кэш проверен. Файлов: " + total);
            } catch (Exception e) {
                postError(listener, e.getMessage() == null ? "Неизвестная ошибка" : e.getMessage());
            }
        });
    }

    private String readText(String address) throws Exception {
        HttpURLConnection connection = open(address);
        try (InputStream in = new BufferedInputStream(connection.getInputStream())) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int count;
            while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
            return out.toString("UTF-8");
        } finally {
            connection.disconnect();
        }
    }

    private void download(String address, File destination) throws Exception {
        HttpURLConnection connection = open(address);
        try (InputStream in = new BufferedInputStream(connection.getInputStream());
             FileOutputStream out = new FileOutputStream(destination)) {
            byte[] buffer = new byte[64 * 1024];
            int count;
            while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
            out.getFD().sync();
        } finally {
            connection.disconnect();
        }
    }

    private HttpURLConnection open(String address) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        connection.setConnectTimeout(CONNECT_TIMEOUT);
        connection.setReadTimeout(READ_TIMEOUT);
        connection.setInstanceFollowRedirects(true);
        connection.setRequestProperty("User-Agent", "VERZU-Launcher/0.1");
        int code = connection.getResponseCode();
        if (code < 200 || code >= 300) {
            connection.disconnect();
            throw new Exception("Сервер вернул HTTP " + code);
        }
        return connection;
    }

    private String sha256(File file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new BufferedInputStream(new java.io.FileInputStream(file))) {
            byte[] buffer = new byte[64 * 1024];
            int count;
            while ((count = in.read(buffer)) != -1) digest.update(buffer, 0, count);
        }
        StringBuilder result = new StringBuilder();
        for (byte b : digest.digest()) result.append(String.format("%02x", b));
        return result.toString();
    }

    private void postStatus(Listener l, String value) { main.post(() -> l.onStatus(value)); }
    private void postProgress(Listener l, int value) { main.post(() -> l.onProgress(value)); }
    private void postComplete(Listener l, String value) { main.post(() -> l.onComplete(value)); }
    private void postError(Listener l, String value) { main.post(() -> l.onError(value)); }
}
