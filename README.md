# JetBox 轻映

JetBox 轻映是基于 [TVBoxOSC](https://github.com/q215613905/TVBoxOS) 改造的 Android TV 界面版本。它保留原项目的内容源配置与播放流程，并针对电视遥控器和客厅大屏重新整理首页、影片浏览、详情、搜索、历史、收藏与设置界面。

项目适合希望自行配置兼容内容源、并偏好更清晰电视操作界面的用户。JetBox 轻映与 TVBoxOSC 上游及任何影视平台均无官方关联。

## 界面与功能

- 首页海报墙、分类切换、内容筛选与来源选择
- 影片详情、搜索、观看历史和收藏
- 点播及直播播放入口，提供多种播放器与解码设置
- 面向遥控器的焦点导航、横向快捷入口和较快的焦点反馈
- MiSans 字体、深色界面、清晰的选中态，以及可调整的界面字号
- 设置页按来源、首页、播放、显示与维护分组
- 用户自行配置壁纸、DNS、内容源和直播源

具体可用功能取决于设备、Android 版本、用户配置的内容源及其兼容性。

## 安装与初次配置

1. 如果 Releases 已提供构建版，从那里下载适合设备架构的 APK；也可以按下方说明自行构建。
2. 在电视上安装并打开 JetBox 轻映。
3. 在“设置 → 配置地址”填写下列任意一个配置地址（顺序不分先后）；也可以按应用内的导入流程选择本地配置文件。
   - [肥猫](http://肥猫.net/tv)
   - [饭太硬](http://www.饭太硬.cc/tv)
   - [KStore Sun](https://9877.kstore.space/sun.json)
   - [Cyao2q m.json](https://cyao2q.github.io/files/m.json)
   - [Cyao2q xs.json](https://cyao2q.github.io/files/xs.json)
4. 返回首页，选择内容来源并浏览。

应用安装包不内置影视内容、内容源、直播线路或第三方账号；以上地址指向第三方配置服务，本项目不运营或托管这些服务。请只配置合法授权、由你自行管理的来源，并遵守所在地法律及服务条款。来源失效、播放失败或内容准确性由相应服务提供方决定。

## 配置格式

配置结构沿用 TVBoxOSC 的 JSON 接口约定。以下仅展示空配置的结构，不含可直接使用的内容源：

```json
{
  "spider": "",
  "wallpaper": "",
  "sites": [],
  "parses": [],
  "hosts": [],
  "lives": [],
  "rules": [],
  "doh": []
}
```

不同配置项的用途、播放器选项及接口类型请参阅上游项目说明和你所使用的配置提供方文档。配置文件由用户自行选择和维护。

## 从源码构建

需要 JDK 11、Android SDK Platform 33，以及可用的 Android SDK 构建工具。项目使用 Gradle Wrapper：

首次构建前复制 SDK 路径模板，并把 `sdk.dir` 改为本机 Android SDK 目录：

```bash
cp local.properties.example local.properties
```

```bash
./gradlew assembleJavaDebug
```

Java 版构建同时包含 `armeabi-v7a` 与 `arm64-v8a`，最低 Android 版本为 Android 4.4（API 19）。构建产物位于 `app/build/outputs/apk/java/debug/`。

为了减小仓库体积，MiSans 字体和播放器原生库压缩保存在 `vendor-assets/`；Gradle 构建开始时会自动还原这些资源，无需手动操作。

首次构建需要从 Gradle 配置的仓库下载依赖。若要签名发布版本，请使用自己的签名密钥，并妥善保管密钥与密码；本仓库不包含发布签名材料。

## 来源与许可

JetBox 轻映基于 [q215613905/TVBoxOS](https://github.com/q215613905/TVBoxOS) 的公开源码进行界面与交互改造。上游项目页面标明其派生自 [llazyl/TVBox](https://github.com/llazyl/TVBox)。感谢原作者及贡献者。

本项目保留上游的 GNU Affero General Public License v3.0（AGPL-3.0）许可文本，适用范围及分发义务请阅读 [LICENSE](LICENSE)。第三方库、字体和资源仍各自受其原有许可约束。

界面使用 MiSans Regular 字体；字体版权归小米所有。字体随应用资源使用，相关许可副本见 [`licenses/MiSans-Font-License.pdf`](licenses/MiSans-Font-License.pdf)，并请参阅[小米 MiSans 官方页面](https://hyperos.mi.com/font/download)。

JetBox 轻映是社区改造项目，不代表 TVBoxOSC、其上游作者或任何内容服务提供方的官方产品。
