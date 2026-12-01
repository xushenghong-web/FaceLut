# 贡献指南

## 流程

1. Fork 本仓库，从 `main` 创建分支：`feat/<主题>`、`fix/<问题>` 或 `dev/<主题>`。
2. 做最小必要改动，遵循现有分层（`core` / `feature`）与命名风格。涉及 UI 的改动需同步 `appdev/design/ui-design.html` 中的 UI-SPEC。
3. 本地跑质量门：

   ```bash
   ./gradlew detekt lintDebug testDebugUnitTest
   ./gradlew assembleDebug
   ```

   detekt / lint 必须 0 错误，单测必须通过；涉及真机行为的改动请附截图或复现步骤。
4. 一个功能点一个 commit，写清「改了什么 + 为什么」。
5. `git push` 到自己的 fork，向本仓库 `main` 发起 Pull Request，按模板填写变更与验证结果。

## 不要提交

- `keystore.properties`、`*.jks`、`*.keystore`、`*.apk`
- `local.properties`、`.idea/`、`.gradle/`、`build/`
- `.workbuddy/`、测试截图与 logcat（`appdev/test/shots/`、`appdev/test/tc-results/shots/`）
- 任何 token、密码、真实用户照片或个人信息

## PR 检查清单

- [ ] 质量门全绿（detekt / lint / 单测）
- [ ] 变更范围只包含本次功能点
- [ ] 未包含密钥、密码、私人数据
- [ ] 描述中注明验证层级（编译 / 单测 / 真机）
