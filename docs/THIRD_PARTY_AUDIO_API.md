# 响投第三方直通音频 API v1

响投允许第三方音乐 App 把解码后的 PCM 直接送入 AirPlay 投送管线，不经过麦克风、内录或 Root 采集。接口只监听本机回环地址，音频不会离开设备局域网。

## 工作流

1. 在响投 HomePod 页把“播放源”切到“直通”。
2. 选择一台或多台 HomePod，点“开始投送”。
3. 音乐 App 访问 `http://127.0.0.1:47830/v1/hello` 握手。
4. 用 `POST /v1/metadata` 上报歌曲信息与封面。
5. 用 `POST /v1/stream` 持续写入 44.1 kHz、16-bit、双声道 PCM。
6. 轮询 `GET /v1/events` 接收播放、暂停、上一首、下一首、跳转等遥控事件。
7. 结束时调用 `POST /v1/stop` 或直接关闭流连接。

服务端只在“直通”投送启动后监听；停止投送会关闭端口。同一时间只接受一个音频流。

## 音频格式

| 项目 | 值 |
|---|---|
| 容器 | HTTP/1.1 |
| 地址 | 127.0.0.1:47830 |
| 编码 | PCM signed 16-bit little-endian |
| 采样率 | 44100 Hz |
| 声道 | 2，左声道在前 |
| 每帧 | 4 字节 |
| Content-Type | audio/L16;rate=44100;channels=2 |

第一版只接受上述固定格式。采样率或声道不符会返回 415。后续适配器可以在保持 `/v1/stream` 不变的情况下增加 AAC、FLAC 或带时间戳的封装。

## 握手

`GET /v1/hello`

```json
{
  "app": "XiangTou",
  "version": "1.9.2",
  "api": 1,
  "audio": {
    "format": "pcm_s16le",
    "sampleRate": 44100,
    "channels": 2,
    "bytesPerFrame": 4,
    "contentType": "audio/L16;rate=44100;channels=2"
  },
  "capabilities": {
    "airplay2": true,
    "dlna": true,
    "directAudio": true,
    "soundGlow": true,
    "siriControl": true,
    "multiDevice": true,
    "stereoPair": true,
    "panorama": true,
    "perDeviceVolume": true,
    "groupVolumeRule": "max",
    "syncStart": true,
    "requiresAllDevices": true,
    "autoSyncCompensationDefault": false,
    "volumeLinkModes": ["native", "sync", "offset", "ratio", "independent"],
    "latencyModes": ["native", "performance", "weak", "ultra"],
    "widget": true,
    "controlCenterTile": true
  },
  "direct": {
    "host": "127.0.0.1",
    "port": 47830,
    "serverRunning": true,
    "attached": true,
    "streaming": false,
    "playing": false
  }
}
```

`GET /v1/state` 返回当前投送设备、总音量、当前曲目和直通连接状态。`GET /v1/options` 返回完整选项清单与当前值。

## 元数据

`POST /v1/metadata`

```json
{
  "title": "Track title",
  "artist": "Artist",
  "album": "Album",
  "durationMs": 213000,
  "positionMs": 0,
  "artworkBase64": "/9j/4AAQSkZJRgABAQ..."
}
```

`artworkBase64` 可省略，建议 JPEG，最大 2 MB。元数据可以在一首歌开始时发送一次，也可以在跳转、暂停、恢复时重复发送。

## 音频流

`POST /v1/stream`

请求头：

```
Content-Type: audio/L16;rate=44100;channels=2
X-XiangTou-Client: com.example.music
Expect: 100-continue
```

请求体是连续 PCM。支持两种长度模式：

- `Content-Length`：适合本地文件或已知长度的缓存。
- `Transfer-Encoding: chunked`：适合实时解码输出。

服务端先返回 `100 Continue`，客户端收到后开始写 PCM；流结束后返回 `200 OK` 和 `{"ok":true}`。如果连接中断、格式错误或已有流占用，返回 4xx。

PCM 必须按 4 字节帧对齐。跨 HTTP chunk 的不足一帧字节会在服务端拼接，不会丢弃。

## 客户端状态

`POST /v1/state`

```json
{
  "playing": true,
  "positionMs": 12500,
  "durationMs": 213000
}
```

用于上报播放/暂停与进度。服务端会用 PCM 字节数自动推进进度作为兜底；显式上报优先。

## 遥控事件

`GET /v1/events?since=0`

```json
{
  "events": [
    {"id": 1, "type": "toggle", "value": 0},
    {"id": 2, "type": "seek", "value": 95000}
  ],
  "next": 3
}
```

事件类型：

| type | value |
|---|---|
| play | 0 |
| pause | 0 |
| toggle | 0 |
| next | 0 |
| previous | 0 |
| seek | 目标毫秒 |
| seekBy | 相对毫秒，可为负 |

音乐 App 保存最后处理的 `id`，下次用 `since=<id>` 轮询。服务端最多保留最近 64 条事件。

## 选项

`GET /v1/options` 返回 `schema` 与 `options` 数组。每项包含 `id`、`key`、`type`、`default`、`values`、`value`、`writable`、`restartRequired`。`value` 使用可读值：布尔为 `true/false`，枚举为英文 token，整数为数字，字符串为原文。

`POST /v1/options`

```json
{"id": "volume.master", "value": 65}
```

支持立即生效的选项包括总音量、主从音量模式、声音光晕、ALAC、自动同步补偿、冗余发包、额外缓冲、左右声道时延、通知栏音量。其余选项写入后由下一次投送或界面重建生效。完整清单见 `docs/FEATURES.md`。

## 错误码

| HTTP | error | 说明 |
|---|---|---|
| 400 | invalid_json | 请求体不是合法 JSON |
| 400 | invalid_metadata | 封面或字段不合法 |
| 400 | invalid_option | 选项 ID 或值不合法 |
| 404 | not_found | 路径不存在 |
| 405 | method_not_allowed | 方法不支持 |
| 409 | stream_busy | 已有音频流 |
| 415 | unsupported_content_type | 音频格式不支持 |

## 最小客户端示例

Python：

```python
import json
import requests

base = "http://127.0.0.1:47830"
hello = requests.get(base + "/v1/hello", timeout=2).json()
requests.post(base + "/v1/metadata", json={
    "title": "Demo",
    "artist": "XiangTou",
    "durationMs": 180000,
    "positionMs": 0,
}, timeout=2)

with open("demo.pcm", "rb") as pcm:
    response = requests.post(
        base + "/v1/stream",
        data=pcm,
        headers={
            "Content-Type": "audio/L16;rate=44100;channels=2",
            "X-XiangTou-Client": "python-demo",
        },
        timeout=300,
    )
print(response.status_code, response.text)
```

实时解码器可以把 `data` 换成生成器；`requests` 在长度未知时会自动使用 chunked。

Android/OkHttp 侧建议用自定义 `RequestBody` 写入 PCM，并在 `writeTo` 中持续读取解码器输出；请求头设置相同的 `Content-Type` 与 `X-XiangTou-Client`。

## 安全边界

- 服务只绑定 `127.0.0.1`，不监听局域网地址。
- 同一设备上的其他 App 可以访问该端口；这是本地音频接入的预期行为。
- 接口不传输文件、不上传网络、不读取音乐 App 私有数据。
- 停止投送或切换播放源会立即关闭端口。
