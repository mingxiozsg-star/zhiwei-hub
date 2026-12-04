# 知微中心 v2.0.0

**更新要点**

- 内置完整 Shizuku 特权引擎（server / starter / provider / api / rish / shell），无需电脑激活 ADB，装好即可启动服务。
- 对外保持 `moe.shizuku.privileged.api` 包名与官方协议，Scene、黑阈等第三方应用可直接识别并入账。
- 新增「授权中心」：查看服务运行状态与运行身份，列出所有申请过权限的应用，逐个授权或撤销。
- 授权弹窗改为 Compose 玻璃态界面，与主界面视觉统一；授予逻辑保持与官方一致。
- 补齐知微系列应用目录，新增「知微桌面」。
- 修正底栏 Tab 与页面错位问题，设置页跳转恢复正常。
- 启动服务改走 libsu root shell，与官方启动链路一致，避免无特权时静默失败。

**下载方式**

- GitHub Releases：https://github.com/mingxiozsg-star/zhiwei-hub/releases

**官方群**

- QQ 群：1137595303
- 邮箱：ailixiya@qycxkjit.wecom.work
