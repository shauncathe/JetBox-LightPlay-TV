package com.github.tvbox.osc.util;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/** Checks and downloads JetBox APKs attached to the public Gitee Release. */
public final class GiteeUpdateManager {
    private static final String RELEASE_API =
            "https://gitee.com/api/v5/repos/shauncat/JetBox-LightPlay-TV/releases/latest";
    private static final long MAX_APK_BYTES = 500L * 1024L * 1024L;
    private static final Pattern VERSION_TAG = Pattern.compile("(?i)^v?([1-9][0-9]*)(?:[-._].*)?$");
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "jetbox-gitee-updater");
        thread.setDaemon(true);
        return thread;
    });
    private static final OkHttpClient HTTP = new OkHttpClient.Builder()
            .connectTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(120, java.util.concurrent.TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build();

    private GiteeUpdateManager() {
    }

    public interface CheckCallback {
        void onChecked(UpdateInfo update, long installedVersionCode, boolean hasUpdate);

        void onError(String message);
    }

    public interface DownloadCallback {
        void onProgress(long downloadedBytes, long totalBytes);

        void onDownloaded(File apkFile);

        void onError(String message);
    }

    public static final class UpdateInfo {
        public final String tag;
        public final String name;
        public final String notes;
        public final String apkName;
        public final String apkUrl;
        public final long versionCode;
        public final long apkSize;

        private UpdateInfo(String tag, String name, String notes, String apkName,
                           String apkUrl, long versionCode, long apkSize) {
            this.tag = tag;
            this.name = name;
            this.notes = notes;
            this.apkName = apkName;
            this.apkUrl = apkUrl;
            this.versionCode = versionCode;
            this.apkSize = apkSize;
        }
    }

    public static void checkLatest(Context context, CheckCallback callback) {
        Context appContext = context.getApplicationContext();
        WORKER.execute(() -> {
            try {
                UpdateInfo update = readLatestRelease();
                long installed = getInstalledVersionCode(appContext);
                boolean hasUpdate = update.versionCode > installed;
                MAIN.post(() -> callback.onChecked(update, installed, hasUpdate));
            } catch (Exception error) {
                String message = displayMessage(error, true);
                MAIN.post(() -> callback.onError(message));
            }
        });
    }

    public static void downloadAndVerify(Context context, UpdateInfo update, DownloadCallback callback) {
        Context appContext = context.getApplicationContext();
        WORKER.execute(() -> {
            File partial = null;
            try {
                File updateDir = new File(appContext.getCacheDir(), "gitee-updates");
                if (!updateDir.isDirectory() && !updateDir.mkdirs()) {
                    throw new UpdateException("无法创建更新缓存目录。");
                }
                File apk = new File(updateDir, "JetBox-v" + update.versionCode + ".apk");
                partial = new File(updateDir, apk.getName() + ".part");
                if (partial.exists() && !partial.delete()) {
                    throw new UpdateException("无法清理上次未完成的下载。");
                }

                Request request = new Request.Builder()
                        .url(update.apkUrl)
                        .header("User-Agent", "JetBox-Android-Updater")
                        .header("Accept", "application/vnd.android.package-archive, application/octet-stream")
                        .get()
                        .build();
                try (Response response = HTTP.newCall(request).execute()) {
                    if (!response.isSuccessful()) {
                        throw new UpdateException("APK 下载失败（HTTP " + response.code() + "），请稍后重试。");
                    }
                    ResponseBody body = response.body();
                    if (body == null) {
                        throw new UpdateException("Gitee 没有返回 APK 文件。");
                    }
                    String contentType = response.header("Content-Type", "").toLowerCase(Locale.ROOT);
                    if (contentType.contains("text/html") || contentType.contains("application/json")) {
                        throw new UpdateException("Gitee 返回的不是 APK 文件，请稍后重试。");
                    }
                    long total = body.contentLength();
                    if (total <= 0 && update.apkSize > 0) total = update.apkSize;
                    if (total > MAX_APK_BYTES) {
                        throw new UpdateException("更新包超过 500 MB，已停止下载。");
                    }

                    try (InputStream input = body.byteStream();
                         FileOutputStream output = new FileOutputStream(partial)) {
                        byte[] buffer = new byte[64 * 1024];
                        long downloaded = 0;
                        long lastReport = 0;
                        int count;
                        while ((count = input.read(buffer)) != -1) {
                            downloaded += count;
                            if (downloaded > MAX_APK_BYTES) {
                                throw new UpdateException("更新包超过 500 MB，已停止下载。");
                            }
                            output.write(buffer, 0, count);
                            if (downloaded - lastReport >= 512 * 1024 || (total > 0 && downloaded == total)) {
                                final long progressBytes = downloaded;
                                final long totalBytes = total;
                                MAIN.post(() -> callback.onProgress(progressBytes, totalBytes));
                                lastReport = downloaded;
                            }
                        }
                        output.getFD().sync();
                        if (downloaded == 0) throw new UpdateException("下载到的 APK 文件为空。");
                        if (total > 0 && downloaded != total) {
                            throw new UpdateException("下载未完成，请检查网络后重试。");
                        }
                    }
                }

                verifyDownloadedApk(appContext, partial, update.versionCode);
                if (apk.exists() && !apk.delete()) {
                    throw new UpdateException("无法替换缓存中的旧 APK。");
                }
                if (!partial.renameTo(apk)) {
                    throw new UpdateException("无法保存下载完成的 APK。");
                }
                MAIN.post(() -> callback.onDownloaded(apk));
            } catch (Exception error) {
                if (partial != null && partial.exists()) partial.delete();
                String message = displayMessage(error, false);
                MAIN.post(() -> callback.onError(message));
            }
        });
    }

    private static UpdateInfo readLatestRelease() throws IOException, JSONException {
        Request request = new Request.Builder()
                .url(RELEASE_API)
                .header("User-Agent", "JetBox-Android-Updater")
                .header("Accept", "application/json")
                .get()
                .build();
        try (Response response = HTTP.newCall(request).execute()) {
            if (response.code() == 404) throw new UpdateException("Gitee 上还没有可用的 Release。");
            if (!response.isSuccessful()) {
                throw new UpdateException("Gitee 更新服务暂时不可用（HTTP " + response.code() + "）。");
            }
            ResponseBody body = response.body();
            if (body == null) throw new UpdateException("Gitee 没有返回 Release 信息。");
            String json = body.string();
            JSONObject release = new JSONObject(json);
            String tag = release.optString("tag_name", "").trim();
            long versionCode = parseVersionCode(tag);
            if (versionCode <= 0) {
                throw new UpdateException("Release 标签格式不正确，应使用 V 加版本号，例如 V6。");
            }

            JSONArray assets = release.optJSONArray("assets");
            if (assets == null) throw new UpdateException("最新 Release 中没有 APK 附件。");
            JSONObject selected = selectApkAsset(assets);
            String downloadUrl = selected.optString("browser_download_url", "").trim();
            validateDownloadUrl(downloadUrl);
            long size = selected.optLong("size", -1);
            if (size <= 0) size = -1;
            return new UpdateInfo(tag,
                    release.optString("name", tag),
                    release.optString("body", "").trim(),
                    selected.optString("name", "JetBox.apk"),
                    downloadUrl,
                    versionCode,
                    size);
        }
    }

    private static JSONObject selectApkAsset(JSONArray assets) throws JSONException, UpdateException {
        JSONObject onlyApk = null;
        JSONObject jetBoxApk = null;
        int apkCount = 0;
        int jetBoxCount = 0;
        for (int i = 0; i < assets.length(); i++) {
            JSONObject asset = assets.optJSONObject(i);
            if (asset == null) continue;
            String name = asset.optString("name", "").trim();
            if (!name.toLowerCase(Locale.ROOT).endsWith(".apk")) continue;
            onlyApk = asset;
            apkCount++;
            if (name.toLowerCase(Locale.ROOT).contains("jetbox")) {
                jetBoxApk = asset;
                jetBoxCount++;
            }
        }
        if (jetBoxCount == 1) return jetBoxApk;
        if (jetBoxCount > 1 || (jetBoxCount == 0 && apkCount != 1)) {
            throw new UpdateException("最新 Release 中的 APK 附件不唯一，请只保留一个 JetBox APK。");
        }
        if (apkCount == 1) return onlyApk;
        throw new UpdateException("最新 Release 中没有 APK 附件。");
    }

    private static void validateDownloadUrl(String value) throws UpdateException {
        try {
            URI uri = URI.create(value);
            String host = uri.getHost();
            if (!"https".equalsIgnoreCase(uri.getScheme())
                    || host == null
                    || !(host.equalsIgnoreCase("gitee.com") || host.toLowerCase(Locale.ROOT).endsWith(".gitee.com"))) {
                throw new UpdateException("Release APK 下载地址不是 Gitee HTTPS 地址。");
            }
        } catch (IllegalArgumentException error) {
            throw new UpdateException("Release APK 下载地址无效。");
        }
    }

    private static long parseVersionCode(String tag) {
        Matcher matcher = VERSION_TAG.matcher(tag);
        if (!matcher.matches()) return -1;
        try {
            return Long.parseLong(matcher.group(1));
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }

    private static long getInstalledVersionCode(Context context) throws PackageManager.NameNotFoundException {
        PackageInfo installed = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
        return getVersionCode(installed);
    }

    private static long getVersionCode(PackageInfo info) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) return info.getLongVersionCode();
        return info.versionCode;
    }

    @SuppressWarnings("deprecation")
    private static void verifyDownloadedApk(Context context, File apk, long expectedVersionCode)
            throws UpdateException, PackageManager.NameNotFoundException {
        PackageManager packageManager = context.getPackageManager();
        PackageInfo archive = packageManager.getPackageArchiveInfo(apk.getAbsolutePath(), PackageManager.GET_SIGNATURES);
        if (archive == null) throw new UpdateException("下载文件不是有效的 Android APK。");
        if (!context.getPackageName().equals(archive.packageName)) {
            throw new UpdateException("APK 包名与当前 JetBox 不一致，已拒绝安装。");
        }
        if (getVersionCode(archive) != expectedVersionCode) {
            throw new UpdateException("APK 版本号与 Gitee Release 标签不一致，已拒绝安装。");
        }
        if (expectedVersionCode <= getInstalledVersionCode(context)) {
            throw new UpdateException("下载包不是比当前版本更新的版本，已拒绝安装。");
        }

        PackageInfo installed = packageManager.getPackageInfo(context.getPackageName(), PackageManager.GET_SIGNATURES);
        if (!sameSignatures(installed.signatures, archive.signatures)) {
            throw new UpdateException("APK 签名与当前安装版本不一致，已拒绝安装。");
        }
    }

    private static boolean sameSignatures(Signature[] installed, Signature[] downloaded) throws UpdateException {
        if (installed == null || downloaded == null || installed.length == 0 || downloaded.length == 0) return false;
        try {
            Set<String> left = signatureFingerprints(installed);
            Set<String> right = signatureFingerprints(downloaded);
            return left.equals(right);
        } catch (Exception error) {
            throw new UpdateException("无法验证 APK 签名。");
        }
    }

    private static Set<String> signatureFingerprints(Signature[] signatures) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        Set<String> result = new HashSet<>();
        for (Signature signature : signatures) {
            digest.reset();
            result.add(Base64.encodeToString(digest.digest(signature.toByteArray()), Base64.NO_WRAP));
        }
        return result;
    }

    private static String displayMessage(Exception error, boolean checking) {
        if (error instanceof UpdateException) return error.getMessage();
        if (error instanceof JSONException) return "Gitee Release 信息无法解析。";
        return checking
                ? "连接 Gitee 失败，请检查电视网络后重试。"
                : "下载或校验失败，请检查网络后重试。";
    }

    private static final class UpdateException extends IOException {
        UpdateException(String message) {
            super(message);
        }
    }
}
