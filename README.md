# 河南IPTV

Android 8.0 及以上版本的电视精简版。使用[大象网官方「看电视」](https://static.hntv.tv/kds/)页面播放河南电视频道直播和节目单回放，并提供 DLNA 投屏入口。

## 使用

1. 打开应用，在官方页面选择频道看直播，或选择节目日期后点击可回放的节目。
2. 投屏前，在官方页面登录并开始播放。让手机和支持 DLNA 媒体接收的电视连接同一个局域网。
3. 点击应用顶部的「投屏」，选择电视。电视会收到当前视频地址，由电视直接请求媒体。点击「停止投屏」可结束播放。

官方页面的登录、试看和播放地址有效期适用于本应用。电视需要支持对应的媒体格式和 HTTPS，部分电视可能接收播放指令后仍无法打开视频。

## 构建与验证

使用 JDK 17 或更新版本，设置 `ANDROID_SDK_ROOT`，并安装 Android 35 平台与 Build Tools 35.0.0。

```sh
scripts/build-apk.sh
scripts/test.sh
```

APK 位于 `build/henan-iptv.apk`，默认使用本地调试签名。测试脚本还需要 Node.js，检查直播和回放媒体选择、登录与试看到期约束，以及模拟 DLNA 电视收到的播放和停止指令。

已在 Chrome 检查官方页面能加载播放器、河南卫视和节目单。安卓真机与实体电视的端到端直播和回放投屏尚待验收。

## REA 初查

- 样本为大象新闻 5.7.1，包名 `com.hnr.dxxw`，版本号 `202505026`。
- 主 DEX 仅能静态读取资源类及加载相关类。APK 含电视频道、节目单和投屏相关布局与资源。
- 当前实现接入官方网页，并使用 DLNA AVTransport 发送播放指令。

样本 SHA-256 为 `4346b64463e57bd0cd5d9c4e866102cfb400031190c7c261143938bd201dfc43`。REA 清单证据 ID 为 `ev_4ba2598c1d84a16cbf12ccf230d22748a60abd5facd9dde0670e2cabcff81475`。

### 原版实机复核

在安装大象新闻 5.7.1 的安卓手机上，“我的”页面显示“登录/注册”。该状态下确认河南卫视直播、新闻频道《河南午间报道》节目单回放均可播放，直播和回放都能打开“选择要投屏的电视设备”。首次测试时设备列表为空。后续用模拟 DLNA 接收器复核了投屏协议。

REA 在原版 `StubApp.attachBaseContext` 中观察到本地加载器初始化。启动方法的证据 ID 为 `ev_b98111dec872676bddc996c3c2ca50a2f2ffaa4fdd74ef734552184e4a5fa4d7`。目前尚未确认原版游客播放的数据接口或第三方接入方式。上面的原版实机结果不代表本项目的 WebView 版本支持免登录播放。

### 原版 DLNA 数据验证

原版「看电视」视图包含 `com.example.videoview.MyListVideoView` 和 GSYVideoPlayer 组件。安卓媒体日志也记录到 GSYVideoView 请求音频焦点。

在同一手机上使用独立的临时 DLNA 接收进程，验证了原版会通过 SSDP 发现接收器，并对 AVTransport 发送 `SetAVTransportURI` 和 `Play`。接收器使用收到的地址发起少量字节的 HTTPS 请求，未附带大象新闻账号会话。

| 样本 | CDN 和格式 | 接收器实测 |
| --- | --- | --- |
| 河南卫视直播 | `tvcdn.stream3.hndt.com`，HLS，参数名 `wsSecret` 和 `wsTime` | HTTP 206，`#EXTM3U` |
| 新闻频道《河南午间报道》回放 | `new-file.hntv.tv`，MP4，无查询参数 | HTTP 206，`ftyp` |

以上结果验证了两条投屏指令和媒体响应头。实体电视解码、完整 HLS 分片播放、直播签名的更新来源，以及节目单如何映射到回放地址均待验证。公开记录只保存域名、格式和参数名。

原版 `classes.dex` 长 39,754,436 字节，DEX 声明的映射表结束于约 34 KiB，之后存在未被 DEX 映射条目描述的数据。REA 使用 Ghidra 分析了原版据以启动的 ARM64 库 `libjgchd_a64.so`。`JNI_OnLoad` 会调用初始化例程，后续例程通过函数指针转入其他代码。相关证据 ID 为 `ev_e8891c20b25fefdab7a71c7dc7f9314ceaf60f36ec02b520aaf4352d3ee83651`、`ev_45f2feb27c90146997c8a0c5d6abbb6cb294d7be4540d1475041bf0920884adb`。这些观察还不足以定位原版应用请求频道或节目单的接口。
