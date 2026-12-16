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
    private static final int CONNECT_TIMEOUT = 30000;
    private static final int READ_TIMEOUT = 120000;
    private static final int MAX_ATTEMPTS = 4;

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

                File externalBase = context.getExternalFilesDir(null);
                File externalRoot = externalBase == null ? null : new File(externalBase, "game-cache");
                File root = chooseWritableRoot(externalRoot);
                File legacyRoot = root.equals(externalRoot) ? null : externalRoot;

                int total = files.length();
                int completed = 0;
                for (int i = 0; i < total; i++) {
                    JSONObject item = files.getJSONObject(i);
                    String relativePath = item.getString("path");
                    String url = item.getString("url");
                    String expectedHash = item.getString("sha256").toLowerCase();
                    long expectedSize = item.optLong("size", -1L);

                    if (!url.startsWith("https://")) throw new Exception("Разрешены только HTTPS-ссылки");
                    if (relativePath.startsWith("/") || relativePath.contains("..") || relativePath.contains("\\")) {
                        throw new Exception("Недопустимый путь файла: " + relativePath);
                    }

                    File target = new File(root, relativePath);
                    if (!target.getCanonicalPath().startsWith(root.getCanonicalPath() + File.separator)) {
                        throw new Exception("Недопустимый путь назначения");
                    }
                    ensureParentDirectories(root, relativePath);

                    // Preserve completed files and partial downloads from the previous cache location.
                    if (legacyRoot != null) {
                        File oldTarget = new File(legacyRoot, relativePath);
                        if (!target.exists() && oldTarget.isFile() && expectedHash.equals(sha256(oldTarget))) {
                            copyFile(oldTarget, target, false);
                        }
                    }

                    if (target.isFile() && expectedHash.equals(sha256(target))) {
                        completed++;
                        postProgress(listener, completed * 100 / total);
                        continue;
                    }

                    postStatus(listener, "Скачивание: " + relativePath);
                    File temp = new File(target.getAbsolutePath() + ".part");
                    if (legacyRoot != null && !temp.exists()) {
                        File oldPart = new File(new File(legacyRoot, relativePath).getAbsolutePath() + ".part");
                        if (oldPart.isFile()) copyFile(oldPart, temp, false);
                    }
                    downloadWithResume(url, temp, expectedSize);

                    if (!expectedHash.equals(sha256(temp))) {
                        temp.delete();
                        throw new Exception("Контрольная сумма не совпала: " + relativePath);
                    }
                    if (expectedSize >= 0 && temp.length() != expectedSize) {
                        temp.delete();
                        throw new Exception("Размер файла не совпал: " + relativePath);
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


    private File chooseWritableRoot(File externalRoot) throws Exception {
        Exception externalError = null;
        if (externalRoot != null) {
            try {
                ensureWritableDirectory(externalRoot);
                return externalRoot;
            } catch (Exception e) {
                externalError = e;
            }
        }

        File internalRoot = new File(context.getFilesDir(), "game-cache");
        try {
            ensureWritableDirectory(internalRoot);
            return internalRoot;
        } catch (Exception e) {
            throw new Exception("Не удалось открыть хранилище кэша. Внешнее: "
                    + (externalError == null ? "недоступно" : externalError.getMessage())
                    + "; внутреннее: " + e.getMessage());
        }
    }

    private void ensureWritableDirectory(File directory) throws Exception {
        if (directory.exists() && !directory.isDirectory()) {
            throw new Exception("Путь занят файлом: " + directory.getAbsolutePath());
        }
        if (!directory.exists() && !directory.mkdirs() && !directory.isDirectory()) {
            throw new Exception("Не удалось создать: " + directory.getAbsolutePath());
        }
        File probe = new File(directory, ".verzu-write-test");
        try (FileOutputStream out = new FileOutputStream(probe, false)) {
            out.write(1);
            out.flush();
            out.getFD().sync();
        } finally {
            if (probe.exists() && !probe.delete()) probe.deleteOnExit();
        }
    }

    private void copyFile(File source, File destination, boolean append) throws Exception {
        try (InputStream in = new BufferedInputStream(new java.io.FileInputStream(source));
             FileOutputStream out = new FileOutputStream(destination, append)) {
            byte[] buffer = new byte[64 * 1024];
            int count;
            while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
            out.getFD().sync();
        }
    }

    private void ensureParentDirectories(File root, String relativePath) throws Exception {
        if (root.exists() && !root.isDirectory()) {
            if (!root.delete()) throw new Exception("Путь к кэшу занят файлом: " + root.getAbsolutePath());
        }
        if (!root.exists() && !root.mkdirs() && !root.isDirectory()) {
            throw new Exception("Не удалось создать папку кэша: " + root.getAbsolutePath());
        }

        String[] parts = relativePath.split("/");
        File current = root;
        for (int i = 0; i < parts.length - 1; i++) {
            current = new File(current, parts[i]);
            if (current.exists() && !current.isDirectory()) {
                if (!current.delete()) {
                    throw new Exception("Папка заблокирована файлом: " + current.getAbsolutePath());
                }
            }
            if (!current.exists() && !current.mkdirs() && !current.isDirectory()) {
                throw new Exception("Не удалось создать папку: " + current.getAbsolutePath()
                        + " (exists=" + current.exists()
                        + ", isDirectory=" + current.isDirectory()
                        + ", canWrite=" + current.getParentFile().canWrite() + ")");
            }
        }
    }

    private String readText(String address) throws Exception {
        HttpURLConnection connection = open(address, 0);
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

    private void downloadWithResume(String address, File destination, long expectedSize) throws Exception {
        Exception lastError = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            HttpURLConnection connection = null;
            try {
                long offset = destination.isFile() ? destination.length() : 0L;
                if (expectedSize >= 0 && offset > expectedSize) {
                    if (!destination.delete()) throw new Exception("Не удалось очистить повреждённую временную загрузку");
                    offset = 0L;
                }
                if (expectedSize >= 0 && offset == expectedSize) return;

                connection = open(address, offset);
                int code = connection.getResponseCode();

                if (offset > 0 && code == HttpURLConnection.HTTP_OK) {
                    // Server ignored Range: restart this file cleanly.
                    if (!destination.delete()) throw new Exception("Не удалось перезапустить загрузку");
                    offset = 0L;
                } else if (offset > 0 && code != HttpURLConnection.HTTP_PARTIAL) {
                    throw new Exception("Сервер не поддерживает докачку: HTTP " + code);
                } else if (offset == 0 && code != HttpURLConnection.HTTP_OK) {
                    throw new Exception("Сервер вернул HTTP " + code);
                }

                try (InputStream in = new BufferedInputStream(connection.getInputStream());
                     FileOutputStream out = new FileOutputStream(destination, offset > 0)) {
                    byte[] buffer = new byte[64 * 1024];
                    int count;
                    while ((count = in.read(buffer)) != -1) {
                        out.write(buffer, 0, count);
                    }
                    out.getFD().sync();
                }

                if (expectedSize >= 0 && destination.length() != expectedSize) {
                    throw new Exception("Загрузка прервалась: получено " + destination.length()
                            + " из " + expectedSize + " байт");
                }
                return;
            } catch (Exception e) {
                lastError = e;
                if (attempt < MAX_ATTEMPTS) {
                    try {
                        Thread.sleep(1500L * attempt);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw new Exception("Загрузка прервана");
                    }
                }
            } finally {
                if (connection != null) connection.disconnect();
            }
        }
        throw new Exception("Не удалось скачать файл после " + MAX_ATTEMPTS
                + " попыток. Частичная загрузка сохранена для продолжения. "
                + (lastError == null ? "" : lastError.getMessage()));
    }

    private HttpURLConnection open(String address, long offset) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        connection.setConnectTimeout(CONNECT_TIMEOUT);
        connection.setReadTimeout(READ_TIMEOUT);
        connection.setInstanceFollowRedirects(true);
        connection.setRequestProperty("User-Agent", "VERZU-Launcher/0.2");
        if (offset > 0) connection.setRequestProperty("Range", "bytes=" + offset + "-");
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
