# BizPay Manager V1.0（Android 起始项目）

这是可在 Android Studio 打开的 Kotlin + Jetpack Compose 项目起始版，包含：
- Firebase Email/Password 登录
- 五个指定渠道：TOUCH & GO、BIGPAY、MAYBANK、TANTHAI、TRIP
- 收款 IN / 出款 OUT 记录
- 收款、出款、净资金流入汇总
- Firestore 实时记录监听
- 导出 Excel 可打开的 CSV 文件
- Firestore 安全规则示例

## 重要：目前还不是可直接安装的 APK

项目需要先连接你自己的 Firebase 项目，并放入 `app/google-services.json`。没有这个配置，不能完成真实登录、云端同步或正式构建。此 ZIP 是开发源代码，不是已经签名的 APK。

## Firebase 设置步骤

1. 在 Firebase Console 建立一个项目。
2. 新增 Android App，Package name 填 `com.bizpay.manager`。
3. 下载 `google-services.json`，放入 `app/` 文件夹。
4. 在 Firebase Authentication 启用 Email/Password 登录。
5. 建立 Cloud Firestore 数据库。
6. 将项目根目录的 `firestore.rules` 发布到 Firestore Rules。
7. 在 Authentication 中建立 1 个老板账号和 4 个员工账号。
8. 在 Firestore 建立 `users` 集合，为每个 Authentication UID 建立同 UID 文档：
   - 老板：`role: "owner"`, `active: true`
   - 员工：`role: "staff"`, `active: true`
9. 在 Android Studio 打开本项目，等待 Gradle Sync，连接 Android 手机或使用模拟器运行。

## 权限设计（本起始版）

- 老板和员工都可以新增收款/出款，并查看共享记录。
- 只有老板可修改或删除记录。
- 员工不能管理账号或修改其他人的记录。
- 不提供应用内自行注册；账号由老板/管理员在 Firebase Console 建立。

## 数据结构

Firestore `transactions` 文档：
- `type`: `IN` 或 `OUT`
- `channel`: 五个指定渠道之一
- `amountCents`: 整数分（例如 RM 12.34 存为 1234）
- `date`: `YYYY-MM-DD`
- `purpose`: 用途/备注
- `createdBy`: Firebase UID
- `createdAt`: 毫秒时间戳
- `deleted`: 布尔值

## 目前原型的范围与下一步

这是第一阶段起始版，已实现基本登录、实时读取、收款/出款新增、总额计算及 CSV 导出界面。后续正式发布前还应加入：
- 老板专属管理页面、账号停用/重设密码流程
- 记录修改/软删除及完整审计日志
- 日期筛选（日/周/月/年/自选）
- 导出筛选范围及更完整的 Excel `.xlsx` 格式
- 离线新增队列、网络恢复冲突处理
- Firestore 索引、备份与安全规则测试
- Firebase App Check、正式签名 APK 与设备测试

金额以整数分保存，避免浮点数舍入误差。CSV 使用 UTF-8，Excel 可打开；它不是原生 `.xlsx` 工作簿。


## 更简单的云端编译方式（GitHub Actions）

项目内已附 `.github/workflows/build-apk.yml`。完成 Firebase 配置并把项目放进 GitHub 的 `main` 分支后：
1. 打开 GitHub 仓库的 Actions 页面。
2. 选择 `Build BizPay Manager APK`。
3. 点击 `Run workflow`，等待编译完成。
4. 在成功的运行记录底部下载 `BizPayManager-debug-apk` artifact，解压后取得 `app-debug.apk`。

注意：GitHub 只负责云端编译，不会替你建立 Firebase 项目或员工账号。必须先放入从 Firebase 下载的 `google-services.json`，并发布 Firestore 安全规则。debug APK 适合内部测试，不是正式上架 Google Play 的 release 签名版本。
