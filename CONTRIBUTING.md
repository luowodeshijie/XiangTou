# 贡献指南

感谢你愿意改进响投。这个仓库是 Apache-2.0 开源版，提交前请先确认以下事项。

## 构建

环境要求见 README 的「环境要求」与「构建」章节。最小流程：

```bash
export JAVA_HOME=/path/to/jdk-17
export ANDROID_SDK_ROOT=/path/to/android-sdk
export ANDROID_NDK_HOME=/path/to/android-sdk/ndk/27.2.12479018
export KOTLINC=/path/to/kotlinc/bin/kotlinc

bash tools/build_native.sh
SIGNING_KEY=/path/to/your.jks \
SIGNING_STORE_PASS='your-store-password' \
SIGNING_KEY_PASS='your-key-password' \
bash tools/build_apk.sh
```

## 测试

协议层离线测试不需要 Android 设备：

```bash
KOTLINC=/path/to/kotlinc ./tools/test/run_protocol_smoke.sh
```

涉及音频采集、HomePod 投送、后台保活、控制中心磁贴的改动，请在 PR 中写明真机型号、Android 版本、HomePod 型号与验证结果；没有真机验证也请明确说明。

## 提交前检查

1. 不提交 JKS、keystore、签名密码、`local.properties`、APK、日志或设备隐私数据。
2. 新增第三方代码或资源时，同步更新 `NOTICE`、`NOTICE.md`、`LICENSE` 相关声明与 `app/src/main/res/raw/third_party_licenses.txt`。
3. 不把「响投 / XiangTou」名称和图标用于修改版的官方性暗示；见 `TRADEMARK.md`。
4. 修改协议层时至少运行一次 `tools/test/run_protocol_smoke.sh`。
5. 提交信息说明「改了什么、为什么改、怎么验证」。

## PR 描述建议

- 问题：当前行为与预期行为。
- 方案：关键实现与取舍。
- 验证：编译命令、测试结果、真机结果。
- 风险：可能影响的设备、系统版本或协议路径。
