# 协议测试

`run_protocol_smoke.sh` 是不依赖 Android 设备/JVM 以外环境的离线冒烟测试，用 Kotlin 编译器直接编译协议层源码后运行。

覆盖范围：

- `StartGate`：等待超时、全部到达、epoch 打开、线程中断。
- `AudioRtp`：帧数换算、NTP/时间戳往返、RTP 头、同步包、timing 响应。
- `ChaCha20Poly1305`：音频负载加解密往返、篡改后认证失败。
- `BplistReader` / `BplistWriter`：正常往返、过短/坏头/截断输入拒绝。
- `RtspResponseParser`：正常响应、错误状态、短 body、裸 bplist、畸形响应。
- `RtspFrameAssembler`：响应跨帧拼接、Content-Length 未收齐时的分片回调、零长度 body、裸 bplist 直返。

运行：

```bash
KOTLINC=/path/to/kotlinc ./tools/test/run_protocol_smoke.sh
```

尚未覆盖：HAP 配对、真实 socket 上的 RTSP 状态机、UDP 丢包/乱序/抖动。`mock.py` 仍是手工联调用的正常流程假接收端，不是自动化故障注入。
