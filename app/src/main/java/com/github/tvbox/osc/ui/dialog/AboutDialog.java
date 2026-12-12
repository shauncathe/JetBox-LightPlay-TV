package com.github.tvbox.osc.ui.dialog;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Build;
import android.view.View;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.FileProvider;

import com.github.tvbox.osc.R;
import com.github.tvbox.osc.util.GiteeUpdateManager;

import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.util.Locale;

public class AboutDialog extends BaseDialog {
    private TextView currentVersion;
    private TextView releaseInfo;
    private TextView updateStatus;
    private TextView updateButton;
    private ProgressBar downloadProgress;
    private GiteeUpdateManager.UpdateInfo availableUpdate;
    private File downloadedApk;
    private boolean busy;

    public AboutDialog(@NonNull @NotNull Context context) {
        super(context);
        setContentView(R.layout.dialog_about);

        currentVersion = findViewById(R.id.aboutCurrentVersion);
        releaseInfo = findViewById(R.id.aboutReleaseInfo);
        updateStatus = findViewById(R.id.aboutUpdateStatus);
        updateButton = findViewById(R.id.aboutUpdateButton);
        downloadProgress = findViewById(R.id.aboutDownloadProgress);
        showCurrentVersion();
        updateButton.setOnClickListener(v -> onUpdateButtonClicked());
        updateButton.requestFocus();
    }

    private void showCurrentVersion() {
        try {
            PackageInfo info = getContext().getPackageManager()
                    .getPackageInfo(getContext().getPackageName(), 0);
            currentVersion.setText("当前版本：" + info.versionName + "（" + info.versionCode + "）");
        } catch (Exception ignored) {
            currentVersion.setText("当前版本信息不可用");
        }
    }

    private void onUpdateButtonClicked() {
        if (busy) return;
        if (downloadedApk != null && downloadedApk.isFile()) {
            installDownloadedApk();
        } else if (availableUpdate != null) {
            if (hasInstallPermission()) downloadUpdate();
        } else {
            checkForUpdates();
        }
    }

    private void checkForUpdates() {
        busy = true;
        availableUpdate = null;
        updateButton.setEnabled(false);
        updateButton.setText("正在检查…");
        updateStatus.setText("正在连接 Gitee 查询最新 Release");
        downloadProgress.setVisibility(View.VISIBLE);
        downloadProgress.setIndeterminate(true);

        GiteeUpdateManager.checkLatest(getContext(), new GiteeUpdateManager.CheckCallback() {
            @Override
            public void onChecked(GiteeUpdateManager.UpdateInfo update, long installedVersionCode,
                                  boolean hasUpdate) {
                if (!isShowing()) return;
                busy = false;
                downloadProgress.setVisibility(View.GONE);
                releaseInfo.setVisibility(View.VISIBLE);
                releaseInfo.setText(formatReleaseInfo(update));
                if (hasUpdate) {
                    availableUpdate = update;
                    updateStatus.setText("发现新版本 " + update.tag + "，可从 Gitee 下载并安装。");
                    setButton("下载并安装", true);
                } else {
                    updateStatus.setText("当前版本已不低于 Gitee 最新版 " + update.tag + "。");
                    setButton("重新检查", true);
                }
            }

            @Override
            public void onError(String message) {
                if (!isShowing()) return;
                busy = false;
                downloadProgress.setVisibility(View.GONE);
                releaseInfo.setVisibility(View.GONE);
                updateStatus.setText(message);
                setButton("重新检查", true);
            }
        });
    }

    private String formatReleaseInfo(GiteeUpdateManager.UpdateInfo update) {
        String title = update.name == null || update.name.trim().isEmpty() ? update.tag : update.name.trim();
        String notes = update.notes == null ? "" : update.notes.trim();
        if (notes.length() > 500) notes = notes.substring(0, 500) + "…";
        return notes.isEmpty() ? title : title + "\n" + notes;
    }

    private boolean hasInstallPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O
                || getContext().getPackageManager().canRequestPackageInstalls()) {
            return true;
        }
        new AlertDialog.Builder(getContext())
                .setTitle("允许安装 JetBox 更新")
                .setMessage("Android 需要允许 JetBox 安装从 Gitee 下载的更新包。请在系统设置中开启后返回此页面，再点“下载并安装”。")
                .setPositiveButton("打开设置", (dialog, which) -> {
                    try {
                        Intent intent = new Intent("android.settings.MANAGE_UNKNOWN_APP_SOURCES",
                                Uri.parse("package:" + getContext().getPackageName()));
                        getContext().startActivity(intent);
                    } catch (ActivityNotFoundException ignored) {
                        updateStatus.setText("请在系统设置的“特殊应用权限 / 安装未知应用”中允许 JetBox 安装应用。");
                    }
                })
                .setNegativeButton("取消", null)
                .show();
        return false;
    }

    private void downloadUpdate() {
        busy = true;
        downloadedApk = null;
        setButton("正在下载…", false);
        updateStatus.setText("正在从 Gitee 下载 " + availableUpdate.apkName);
        downloadProgress.setVisibility(View.VISIBLE);
        downloadProgress.setIndeterminate(true);

        GiteeUpdateManager.downloadAndVerify(getContext(), availableUpdate,
                new GiteeUpdateManager.DownloadCallback() {
                    @Override
                    public void onProgress(long downloadedBytes, long totalBytes) {
                        if (!isShowing()) return;
                        if (totalBytes > 0) {
                            downloadProgress.setIndeterminate(false);
                            downloadProgress.setMax(100);
                            int percent = (int) Math.min(100, downloadedBytes * 100L / totalBytes);
                            downloadProgress.setProgress(percent);
                            updateStatus.setText(String.format(Locale.ROOT,
                                    "正在下载：%d%%（%s / %s）",
                                    percent, formatMegabytes(downloadedBytes), formatMegabytes(totalBytes)));
                        } else {
                            updateStatus.setText("正在下载：" + formatMegabytes(downloadedBytes));
                        }
                    }

                    @Override
                    public void onDownloaded(File apkFile) {
                        if (!isShowing()) return;
                        busy = false;
                        downloadedApk = apkFile;
                        downloadProgress.setVisibility(View.GONE);
                        updateStatus.setText("下载完成，APK 包名、版本和签名已核对。点击安装更新继续。");
                        setButton("安装更新", true);
                    }

                    @Override
                    public void onError(String message) {
                        if (!isShowing()) return;
                        busy = false;
                        downloadProgress.setVisibility(View.GONE);
                        updateStatus.setText(message);
                        setButton("重试下载", true);
                    }
                });
    }

    private String formatMegabytes(long bytes) {
        return String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0));
    }

    private void installDownloadedApk() {
        if (!hasInstallPermission()) return;
        try {
            Uri apkUri = FileProvider.getUriForFile(getContext(),
                    getContext().getPackageName() + ".fileprovider", downloadedApk);
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(apkUri, "application/vnd.android.package-archive");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(intent);
        } catch (ActivityNotFoundException error) {
            updateStatus.setText("此设备没有可用的系统安装器。");
        } catch (IllegalArgumentException error) {
            updateStatus.setText("无法打开更新文件，请重新下载。");
            downloadedApk = null;
            setButton("重试下载", true);
        }
    }

    private void setButton(String text, boolean enabled) {
        updateButton.setText(text);
        updateButton.setEnabled(enabled);
        updateButton.setAlpha(enabled ? 1f : 0.55f);
    }
}
