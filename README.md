# FaceLut

Android 修图 App：从系统相册导入照片，进行调色与人脸提亮，并批量导出。

## 功能

- **图库导入**：Photo Picker + MediaStore 真名解析（兼容 ColorOS 等定制 ROM，避免导出名变成数字 ID）
- **调色**：曝光 / 对比度 / 高光 / 阴影 / 饱和度 / 色温，支持 `.cube` LUT 导入
- **人脸提亮**：ML Kit 本地人脸检测与蒙版处理，不依赖 Google Play 服务
- **批量导出**：GPU 渲染管线，原图不动，输出 `<原文件名>_edited.<扩展名>`

## 技术栈

| 项 | 版本 |
|---|---|
| Kotlin | 2.0.21 |
| UI | Jetpack Compose + Material 3 |
| Gradle / AGP | 8.13 / 8.7.3 |
| minSdk / targetSdk | 26 / 35 |
| JDK | 17 |

## 构建

```bash
./gradlew assembleDebug                       # debug APK
./gradlew assembleRelease                     # release APK（需本地签名配置）
./gradlew detekt lintDebug testDebugUnitTest  # 质量门
```

APK 输出到 `app/build/outputs/apk/<variant>/`，文件名含版本、构建类型、Git 短 hash 与日期。

### release 签名

仓库不包含 keystore 或密码：`.gitignore` 已排除 `*.jks`、`keystore.properties` 和 `*.apk`。本地打包 release 前先生成自己的密钥：

```bash
keytool -genkeypair -v -keystore app/release.jks -alias facelut-release \
  -keyalg RSA -keysize 2048 -validity 10000 -storetype JKS \
  -dname "CN=FaceLut, OU=Development, O=FaceLut, L=Unknown, ST=Unknown, C=CN"
```

然后复制 `keystore.properties.example` 为 `keystore.properties` 并填入密码。配置后 debug 与 release 共用同一签名，可互相覆盖安装；没有该文件时 fork 仍可构建（debug 使用默认调试签名，release 为未签名 APK）。

> 请自行备份 keystore 与密码；更换密钥后需先卸载旧版才能安装。

## 目录结构

- `app/` — Kotlin 源码与资源
- `appdev/requirement.md` — 需求基线（FR / 验收口径）
- `appdev/design/` — HTML 设计稿与 UI-SPEC
- `appdev/test/` — 测试用例、报告与比对产物
- `preview/` — 可交互原型

## 贡献

欢迎 fork、建分支并提交 Pull Request。流程与规范见 [CONTRIBUTING.md](CONTRIBUTING.md)。

## 许可

Apache License 2.0，见 [LICENSE](LICENSE)。
