# JetBox Gitee 更新约定

关于窗口里的“检查 Gitee 更新”读取公开接口：

```text
https://gitee.com/api/v5/repos/shauncat/JetBox-LightPlay-TV/releases/latest
```

发新版时按以下约定发布：

1. `app/build.gradle` 的 `versionCode` 每次加 1，Release 标签使用 `V<versionCode>`，例如 `V6`、`V7`。
2. APK 内的 `versionCode` 必须与 Release 标签数字一致。
3. Release 附件只放一个 JetBox APK，文件名建议为 `JetBox-LightPlay-TV-v<versionCode>-YYYYMMDD.apk`。更新器会从最新 Release 的 APK 附件中选取唯一的 JetBox APK。
4. APK 必须使用和 V5 相同的签名密钥，否则更新器会拒绝安装。签名密钥应保存在本机或安全的发布环境，不能提交到 Gitee。
5. 发布前确认新包的包名仍为 `com.github.tvbox.osc.fonttest`。

更新器下载 APK 后会检查包名、`versionCode` 和签名，再打开 Android 系统安装器。用户仍需在系统安装器中确认安装；Android 8 及以上设备首次使用时，还要允许 JetBox 安装未知来源应用。

V5 不含更新器，因此已安装 V5 的设备需要先通过现有安装方式安装一次含更新器的 V6。之后的新版本可从 JetBox 的“关于”窗口直接检查和下载。
