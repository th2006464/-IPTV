# 河南IPTV

Android 8.0 及以上版本的电视精简版。默认播放河南都市频道，可以切换河南民生频道。两个频道的原生直播和 DLNA 投屏无需登录。

## 使用

1. 打开应用即可播放河南都市，点「河南民生」切换频道。
2. 让手机和支持 DLNA 的电视连接同一个局域网，点「投屏」并选择电视。点「已投屏」可以查看设备和频道，或停止投屏。结束投屏后，手机恢复播放，可以继续换台。
3. 「回看」打开大象网官方节目单，可选择日期和节目。官网的登录、试看和投屏条件适用于这个入口。[大象网「看电视」](https://static.hntv.tv/kds/)

直播播放和投屏开始前分别解析源入口，使用当时返回的 HLS 地址。民生主入口失效时会尝试备用入口。当前内置入口和媒体使用 HTTP，电视需要能直接访问播放清单与分片。[直播源记录](https://github.com/th2006464/henaniptv)

## 构建与验证

使用 JDK 17 或更新版本，设置 `ANDROID_SDK_ROOT`，并安装 Android 35 平台与 Build Tools 35.0.0。

```sh
scripts/build-apk.sh
scripts/test.sh
```

APK 位于 `build/henan-iptv.apk`，默认使用本地调试签名。测试脚本还需要 Node.js，检查直播和回放媒体选择、登录与试看到期约束，以及模拟 DLNA 电视收到的播放和停止指令。

在 Android 11 ARM64 模拟器上验证了两路真实直播的画面、换台和模拟接收器的投屏指令。民生频道在持续播放测试中超过五分钟，画面仍在更新。旧手机与实体电视的兼容性仍待验收。

### 替换直播源

默认线路放在 `app/src/main/assets/live-sources.properties`。如需使用其他线路，可创建一个 UTF-8 properties 文件，将都市和民生的地址填入 `city` 和 `civil`。可以通过 `city.backup` 或 `civil.backup` 配置备用入口。支持 HTTP 或 HTTPS 的 .m3u8 以及跳转到 HLS 的 .php 入口。电视需要能独立读取媒体，无需登录或携带专用请求头。配置文件会打包进 APK，适合放可公开使用的地址。

```sh
HENAN_LIVE_SOURCES=/path/to/live-sources.properties scripts/build-apk.sh
```

使用自定义线路时输出为 `build/henan-iptv-live.apk`。

## REA 调查

- 样本为大象新闻 5.7.1，包名 `com.hnr.dxxw`，版本号 `202505026`。
- JADX 共解析到 6 个类，包括资源类和加载相关类，未解析到电视页 `com.hnr.dxxw.m_video_tv.TvFragment` 的业务代码。APK 含电视频道、节目单和投屏相关布局与资源。类清单证据 ID 为 `ev_72603e0e26d7f4c64602050c55053537568925ea5c83568754b1a4674638215c`。
- `StubApp.attachBaseContext` 初始化本地加载器，启动方法的证据 ID 为 `ev_b98111dec872676bddc996c3c2ca50a2f2ffaa4fdd74ef734552184e4a5fa4d7`。
- `classes.dex` 长 39,754,436 字节，DEX 声明的映射表结束于约 34 KiB，之后存在未被映射条目描述的数据。REA 使用 Ghidra 检查了 ARM64 库 `libjgchd_a64.so`。`JNI_OnLoad` 调用初始化例程，后续例程通过函数指针转入其他代码。相关证据 ID 为 `ev_e8891c20b25fefdab7a71c7dc7f9314ceaf60f36ec02b520aaf4352d3ee83651`、`ev_45f2feb27c90146997c8a0c5d6abbb6cb294d7be4540d1475041bf0920884adb`。

样本 SHA-256 为 `4346b64463e57bd0cd5d9c4e866102cfb400031190c7c261143938bd201dfc43`。REA 清单证据 ID 为 `ev_4ba2598c1d84a16cbf12ccf230d22748a60abd5facd9dde0670e2cabcff81475`。

### 原版游客播放

2026 年 12 月 1 日，在安卓真机和隔离的 ARM64 模拟器运行原版，“我的”页面均显示“登录/注册”。两次直播测试均在同一频道停留超过五分钟，结束时画面仍在更新，未出现登录提示。

| 频道 | 环境 | 从切台到最后一次仍在播放的观察 |
| --- | --- | --- |
| 河南都市 | 安卓真机 | 约 5 分 56 秒 |
| 河南民生 | 全新安装的 ARM64 模拟器 | 约 5 分 18 秒 |

真机视图可见 `com.example.videoview.MyListVideoView` 和 `GSYTextureView`。安卓音频日志记录到电视页 `TvFragment` 的监听对象和 GSYVideoView 的音频焦点请求。早期真机结果也确认河南卫视游客直播、新闻频道《河南午间报道》游客回看可以起播。以上时长验证的是两路直播，回看仅验证了起播和媒体交付。

### 原版 DLNA 数据验证

在真机上使用临时 DLNA 接收器，验证了原版通过 SSDP 发现设备，对 AVTransport 依次发送 `SetAVTransportURI` 和 `Play`，停止时发送 `Stop`。接收器用收到的地址发起 HTTPS 小范围请求，未附带大象新闻账号会话。

| 样本 | CDN 和格式 | 接收器实测 |
| --- | --- | --- |
| 河南都市直播 | `tvcdn.stream3.hndt.com`，HLS，`wsSecret` 和 `wsTime` | 早期请求返回 HTTP 206 和 `#EXTM3U`，一次后续请求超时 |
| 河南民生直播 | `tvcdn.stream3.hndt.com`，HLS，`wsSecret` 和 `wsTime` | HTTP 206，`#EXTM3U` |
| 河南都市《打鱼晒网》回看 | `new-file.hntv.tv`，MP4，无查询参数 | HTTP 206，`ftyp` |
| 河南民生《双升英雄会》回看 | `new-file.hntv.tv`，MP4，无查询参数 | HTTP 206，`ftyp` |
| 河南卫视直播 | `tvcdn.stream3.hndt.com`，HLS，参数名 `wsSecret` 和 `wsTime` | HTTP 206，`#EXTM3U` |
| 新闻频道《河南午间报道》回放 | `new-file.hntv.tv`，MP4，无查询参数 | HTTP 206，`ftyp` |

两路目标频道的直播样本中，`wsTime` 比接收时刻晚约 3 小时 15–18 分钟。这个差值是样本中的 CDN 时间字段，官网的游客试看另有计时。实体电视解码、持续播放和完整 HLS 分片请求仍待验证。公开记录只保存域名、格式、参数名和时间差。

### 视频流接口线索

- **原版 App。** 隔离模拟器的被动抓包在进入「看电视」时先看到连接 `pubmod.hntv.tv`，随后连接 `tvcdn.stream3.hndt.com`。这把 `pubmod.hntv.tv` 列为候选服务。HTTPS 内的请求路径、参数、响应字段和签名刷新逻辑尚未确认。
- **官网。** 公开网页脚本请求 `pubmod.hntv.tv/program/getAuth/live/class/program/11/`，从 `video_streams[0]` 读取直播地址。节目单请求是 `/program/getAuth/vod/originStream/program/{cid}/{date}`。页面通过 `/mobile/common/ts` 检查 `wsTime`，过期后重新请求频道列表。这些路径的证据来自官网脚本。原版 App 是否使用同样的路径仍需验证。游客在官网受每日五分钟试看限制。[大象网「看电视」脚本](https://static.hntv.tv/kds/js/pages/kds/kds.05f27053.js)
- **官网对照。** 在游客浏览器中，民生频道直播和《大象直播间》回看均起播。都市频道回看起播，本轮都市直播未起播。
- **免登录取流复核。** 用普通 HTTPS 请求访问官网频道接口，HTTP 状态为 200，业务码为 `-2`，未返回频道清单。同一域名的校时接口正常响应。这只反映本次未附加网页请求参数的结果，原版游客取流方式仍需证实。
- **公开源筛查。** 早期清单中的教育网地址返回 HTTP 403，部分旧线路空响应、超时或断连。后来从用户提供的仓库拿到可用的都市、民生入口。两路分别跳转到 `tvcdn.stream3.hndt.com`，播放清单路径哈希与原版 DLNA 记录匹配，均实际读取到 MPEG-TS 视频分片。[直播源记录](https://github.com/th2006464/henaniptv)

两路现有直播入口可在每次打开或投屏时解析新地址。原版客户端的游客接口，以及节目单映射到完整回看地址的方式，仍有待确认。

### 原版裁剪试验

在同一 ARM64 模拟器上，原版可以启动。移除 32 位库并重签名后可安装，启动时在 `libjgchd_64.so` 的 `JNI_OnLoad` 崩溃。保留原始内容、仅重签名的对照包复现相同错误。裁剪包没有发布，后续开发使用本仓库自己的 APK。
