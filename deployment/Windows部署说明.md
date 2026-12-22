# 火龙果生长监测系统 Windows 开发部署

使用开发包 `DragonFruit-Windows-Dev-x64.zip`，在 64 位 Windows 上解压到例如 `C:\Apps\Dragon-Fruit-Growth-Monitoring-System`。开发包包含可编辑项目源码、Java 17 JDK、Apache Maven 和完整 SQL。目标机使用已有的 MySQL 和 Node.js。项目锁定的 Vite 7 要求 Node.js 20.19+ 或 22.12+，本次验证使用 Node.js 22。 [Vite 环境要求](https://vite.dev/guide/)

随包的 JDK 为 Azul Zulu 17.0.21.1，Maven 为 Apache Maven 3.9.16。启动脚本按需设置当前窗口的工具路径，并使用 `runtime/maven-repository` 与 `runtime/npm-cache`。修改依赖版本后，Maven 或 npm 会联网补齐缺失内容。

以下命令默认在**项目根目录**的 CMD 中执行。先确认工具版本。

```cmd
dev.cmd tools
```

## 1. 导入项目数据库并设置新密码

启动目标电脑上的 MySQL 服务。导出 SQL 会创建 `dragon_fruit_growth` 库，适合导入到没有同名库的 MySQL 实例。已有同名库时，先核对数据并备份，再选择干净的实例导入。

```cmd
mysql --default-character-set=utf8mb4 -h 127.0.0.1 -P 3306 -u root -p < dragon_fruit_growth.sql
mysql --default-character-set=utf8mb4 -h 127.0.0.1 -P 3306 -u root -p -e "SELECT COUNT(*) AS observations FROM dragon_fruit_growth.observation;"
```

输入目标机的 MySQL 管理员密码。若系统找不到 `mysql`，可使用带双引号的 `mysql.exe` 完整路径。导入后应有 12 张表、2 个视图及 9,095 条观测。SQL 已在 MySQL 5.7.34 上验证。

再运行 `mysql -h 127.0.0.1 -P 3306 -u root -p` 进入 MySQL。用以下 SQL 创建项目的数据库账号。执行前把密码占位符换成自己的新密码。

```sql
CREATE USER 'dfg_app'@'127.0.0.1' IDENTIFIED BY '这里替换成新密码';
GRANT SELECT, INSERT, UPDATE, DELETE ON dragon_fruit_growth.* TO 'dfg_app'@'127.0.0.1';
EXIT;
```

如果账号已经建好，只需要改密码，在 MySQL 管理连接执行：

```sql
ALTER USER 'dfg_app'@'127.0.0.1' IDENTIFIED BY '这里替换成新密码';
```

启动 `dev.cmd backend` 时，终端会提示输入 **dfg_app 的新密码**。脚本只向当前 Java 进程提供 `DFG_DB_PASSWORD`，无需修改 `backend/src/main/resources/application.yml`。后续改密码时，停止原后端，再启动并输入新密码。网页登录仍使用系统原有账号。

## 2. 迁移百炼模型配置

将原电脑项目的 `doc\ai.txt` 放到新电脑项目下的同一相对路径。也可以在新电脑创建该文件并以 UTF-8 保存。开发包不包含 API Key。

```text
key=填入你的阿里云百炼 API Key
url=https://dashscope.aliyuncs.com/compatible-mode/v1
model=qwen-plus
```

如果密钥属于专属业务空间或其他地域，使用与该密钥匹配的 URL。 [阿里云百炼 Base URL 文档](https://help.aliyun.com/zh/model-studio/base-url)

## 3. 从源码启动

首次启动或前端依赖发生变化时，在项目根目录安装 npm 依赖。

```cmd
dev.cmd install-frontend
```

打开三个 CMD 窗口。每个窗口都进入项目根目录，再分别执行：

| 窗口 | 启动命令 | 实际运行 |
| --- | --- | --- |
| Spring AI | `dev.cmd ai` | 在 `ai-demo/pom.xml` 上运行 `mvn spring-boot:run`，监听 `8081` |
| Java 后端 | `dev.cmd backend` | 在 `backend/pom.xml` 上运行 `mvn spring-boot:run`，监听 `8080`。按提示输入新数据库密码 |
| Vue 前端 | `dev.cmd frontend` | 在 `frontend` 下运行 `npm run dev`，Vite 监听 `5173` 并代理 `/api` 到后端 |

打开 `http://127.0.0.1:5173/`。Vue 源码修改由 Vite 热更新。修改 Java 源码后，在对应窗口按 Ctrl+C，再运行该服务的启动命令。

如果 MySQL 不是默认端口或使用了其他应用账号，例如 `3307` 和 `dfg_local`：

```cmd
dev.cmd backend -DbPort 3307 -DbUser dfg_local
```

如需修改三个应用端口，分别执行：

```cmd
dev.cmd ai -AiPort 18081
dev.cmd backend -BackendPort 18080 -AiPort 18081
dev.cmd frontend -BackendPort 18080 -WebPort 15173
```

如果报 `Access denied`，检查 `-DbUser`、新密码和 MySQL 授权的主机。报 `Unknown database` 时，确认 SQL 导入的实例与 `-DbPort` 一致。助手中输入「你好」和「你是谁」可验证模型对话。技术员打开观测并点击「生成智能解读」，可查看「Spring AI 真实解读」来源。

## 4. 用 IDE 或 PowerShell 手动启动

IDE 的项目 JDK 选 `runtime\jdk`，Maven 选 `runtime\maven`。后端和 AI 可分别导入各自的 `pom.xml`。

若需要在 PowerShell 手动启动 Java 服务，先在每个 Java 窗口的项目根目录执行：

```powershell
$env:JAVA_HOME = (Resolve-Path -LiteralPath 'runtime/jdk').Path
$mvn = (Resolve-Path -LiteralPath 'runtime/maven/bin/mvn.cmd').Path
$repo = Join-Path (Get-Location).Path 'runtime/maven-repository'
```

启动 Spring AI：

```powershell
$env:DFG_AI_MODE = 'live'
$env:DFG_AI_CONFIG_FILE = (Resolve-Path -LiteralPath 'doc/ai.txt').Path
& $mvn "-Dmaven.repo.local=$repo" -f ai-demo/pom.xml spring-boot:run
```

启动后端：

```powershell
$env:DFG_DB_URL = 'jdbc:mysql://127.0.0.1:3306/dragon_fruit_growth?connectionTimeZone=UTC&characterEncoding=UTF-8'
$env:DFG_DB_USER = 'dfg_app'
$password = Read-Host 'MySQL 应用账号新密码' -AsSecureString
$env:DFG_DB_PASSWORD = [Net.NetworkCredential]::new('', $password).Password
$env:DFG_AI_READ_TIMEOUT = '15000'
$env:DFG_ASSISTANT_AI_READ_TIMEOUT = '15000'
try {
    & $mvn "-Dmaven.repo.local=$repo" -f backend/pom.xml spring-boot:run
} finally {
    Remove-Item Env:DFG_DB_PASSWORD -ErrorAction SilentlyContinue
}
```

启动前端：

```powershell
Set-Location frontend
npm.cmd ci --cache ../runtime/npm-cache --prefer-offline --no-audit --no-fund
npm.cmd run dev -- --port 5173 --strictPort
```
