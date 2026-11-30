# API Server

## 專案目標

本專案是一個使用純 JDK 建立的輕量 API Server。HTTP 服務由 JDK 內建的 `com.sun.net.httpserver.HttpServer` 提供，Oracle Database 透過 `ojdbc8.jar` 存取。目前不使用 Spring Boot、Maven、Gradle或第三方 JSON 套件。

專案以 Java 17 為編譯目標（Eclipse 設定與命令列 `--release 17` 一致），根 package 為 `com.eitc.apiserver`。

## 目錄結構

```text
ApiServer/
├─ lib/
│  └─ ojdbc8.jar
├─ src/com/eitc/apiserver/
│  ├─ ApiServer.java
│  ├─ ApiHandler.java
│  ├─ ApiResponse.java
│  ├─ ApiResult.java
│  ├─ JsonUtil.java
│  ├─ RequestParameters.java
│  ├─ server/
│  │  ├─ ApiHttpServer.java
│  │  ├─ ConsoleServerEventListener.java
│  │  ├─ RequestLog.java
│  │  └─ ServerEventListener.java
│  ├─ gui/
│  │  ├─ ServerFrame.java
│  │  └─ SwingApplication.java
│  ├─ db/
│  │  ├─ DatabaseConfig.java
│  │  ├─ OracleConnectionFactory.java
│  │  └─ ApiTestRepository.java
│  └─ handlers/
│     └─ TestHandler.java
├─ bin/
├─ CLAUDE.md
└─ README.md
```

## 請求處理流程

```text
HTTP Request
    ↓
ApiHttpServer：路由、HTTP method 驗證及 Request/Response log
    ↓
TestHandler：參數驗證與 CRUD 流程
    ↓
ApiTestRepository：PreparedStatement 與 SQL
    ↓
OracleConnectionFactory：建立 JDBC Connection
    ↓
WPS1.API_TEST
```

所有 Connection、PreparedStatement 及 ResultSet 都使用 try-with-resources 關閉。SQL 參數一律透過 `PreparedStatement` 傳入。

## 元件職責

- `ApiServer`：保留原本 CLI 入口，預設使用 8080，也可接受一個 Port 參數。
- `ApiHttpServer`：CLI 與 GUI 共用的 Server 核心，提供 `start(port)`、`stop()` 與 `isRunning()`。
- `ServerEventListener`：將啟停、Request/Response log 及錯誤通知給 CLI 或 GUI。
- `ConsoleServerEventListener`：將共用 Server 事件輸出到 Console。
- `RequestLog`：保存時間、來源 IP、method、URI、request body、status、response body 與耗時。
- `SwingApplication`：GUI 程式進入點。
- `ServerFrame`：顯示本機 IPv4、Port、啟停控制及 Request/Response log。
- `ApiHandler`：定義 Handler 支援的 methods 與請求處理介面。
- `ApiResult`：保存 Handler 要回傳的 HTTP status code 和 JSON body。
- `ApiResponse`：統一輸出 UTF-8 JSON，以及 404、405、500 回應。
- `RequestParameters`：解析 query string 與 `application/x-www-form-urlencoded` body，body 上限為 8 KiB。
- `JsonUtil`：跳脫資料庫字串，避免產生無效 JSON。
- `DatabaseConfig`：從環境變數取得 JDBC URL、帳號與密碼。
- `OracleConnectionFactory`：載入 Oracle Driver 並建立 JDBC Connection。
- `ApiTestRepository`：集中管理 `WPS1.API_TEST` 的 CRUD SQL。
- `TestHandler`：驗證輸入並依 GET、POST、PUT、DELETE 呼叫 Repository。

## 資料庫設定

程式需要以下環境變數：

| 變數 | 用途 | 格式範例 |
|---|---|---|
| `DB_URL` | Oracle JDBC URL | `jdbc:oracle:thin:@//db-host:1521/service-name` |
| `DB_USER` | 登入帳號 | 不應寫入原始碼 |
| `DB_PASSWORD` | 登入密碼 | 不應寫入原始碼或 log |

程式操作 `WPS1.API_TEST`，因此登入帳號必須是 `WPS1`，或具有該 table 的 `SELECT`、`INSERT`、`UPDATE`、`DELETE` 權限。

CRUD 將 `NAME` 視為資料的唯一識別值。Table 應建立唯一或主鍵限制：

```sql
ALTER TABLE WPS1.API_TEST
ADD CONSTRAINT PK_API_TEST PRIMARY KEY (NAME);
```

`NAME` 是 `VARCHAR2(10 BYTE)`；多位元文字即使少於 10 個 Java 字元，仍可能超過資料庫的 10 bytes 限制。

## API

目前在 `ApiHttpServer.createRoutes()` 註冊的路由如下，全部由 `TestHandler` 處理（操作同一張 `WPS1.API_TEST`）：

| 路由 | Handler |
|---|---|
| `/api/關務1` | `TestHandler` |
| `/api/關務2` | `TestHandler` |
| `/api/關務3` | `TestHandler` |
| `/api/其他1` | `TestHandler` |
| `/api/其他2` | `TestHandler` |

路由採完全比對，未註冊的路徑回傳 404。每個路由支援的操作相同，以下以 `/api/關務1` 為例：

| Method | Path／參數 | 功能 |
|---|---|---|
| `GET` | `/api/關務1` | 查詢全部資料 |
| `GET` | `/api/關務1?name=BEN` | 依 NAME 查詢 |
| `POST` | `/api/關務1`，body `name=BEN` | 新增資料 |
| `PUT` | `/api/關務1`，body `oldName=BEN&newName=TOM` | 修改資料 |
| `DELETE` | `/api/關務1?name=TOM` | 刪除資料 |

路徑含中文，用 curl 等工具呼叫時需以 UTF-8 percent-encoding，例如 `/api/%E9%97%9C%E5%8B%991`。

POST 和 PUT 的 Content-Type 必須是 `application/x-www-form-urlencoded`。

## HTTP 狀態碼

| 狀態碼 | 使用情境 |
|---|---|
| 200 | 查詢、修改或刪除成功 |
| 201 | 新增成功 |
| 400 | 缺少參數、未知參數或輸入不符合規格 |
| 404 | API 路由或資料不存在 |
| 405 | HTTP method 不支援；同時回傳 `Allow` header |
| 409 | NAME 違反 Oracle unique／primary key constraint |
| 500 | 資料庫連線或其他未預期錯誤 |

500 回應不包含 SQLException、SQL、帳號或密碼；詳細錯誤只寫入管理端的 Console 或 GUI log。

## CLI 與 GUI

CLI 和 GUI 共用同一個 `ApiHttpServer`、路由、Handler 與 Repository，只有操作及 log 顯示方式不同。

CLI：

```text
ApiServer → ApiHttpServer → ConsoleServerEventListener
```

GUI：

```text
SwingApplication → ServerFrame → ApiHttpServer → ServerEventListener
```

GUI 只有「已停止」與「執行中」兩個狀態：

- 已停止：Port 可修改、啟動按鈕可用、停止按鈕不可用。
- 執行中：Port 鎖定、啟動按鈕不可用、停止按鈕可用。
- 啟停作業進行期間會暫時停用兩個按鈕，但狀態仍保持原狀，成功後才切換。

Server 監聽所有網路介面 (`0.0.0.0`)，GUI 會列出目前可使用的非 loopback IPv4。若 CLI 與 GUI 同時使用相同 Port，後啟動者會收到 Port 已占用錯誤。

Request/Response log 最多保存 100,000 個字元；單筆 request 或 response body 最多記錄 2,000 個字元。表單欄位名稱包含 `password`、`token` 或 `secret` 時，log 會將值遮罩。

## 編譯與執行

命令列使用 STS 內附的 Java 21（含 `javac`），並以 `--release 17` 編譯，與 Eclipse 的 Java 17 設定一致。系統 PATH 上的 `java` 為 Java 8，無法執行 `--release 17` 產生的 class，因此執行時也要使用 Java 21。

PowerShell：

```powershell
$env:JAVA_HOME = "D:\IDE\sts-4.30.0.RELEASE\plugins\org.eclipse.justj.openjdk.hotspot.jre.full.win32.x86_64_21.0.6.v20250130-0529\jre"
$env:Path = "$env:JAVA_HOME\bin;$env:Path"

New-Item -ItemType Directory -Path run-bin -Force

javac --release 17 -encoding UTF-8 -cp "lib\ojdbc8.jar" -d run-bin `
  src/com/eitc/apiserver/*.java `
  src/com/eitc/apiserver/db/*.java `
  src/com/eitc/apiserver/handlers/*.java `
  src/com/eitc/apiserver/server/*.java `
  src/com/eitc/apiserver/gui/*.java

java -cp "run-bin;lib\ojdbc8.jar" com.eitc.apiserver.ApiServer
```

命令列使用獨立的 `run-bin`，避免與 Eclipse 自動產生的 `bin` class 互相覆蓋。`bin/`、`run-bin/`、`.verify-bin/` 皆列於 `.gitignore`。

CLI 指定 Port：

```powershell
java -cp "run-bin;lib\ojdbc8.jar" com.eitc.apiserver.ApiServer 9090
```

啟動 Swing GUI：

```powershell
java -cp "run-bin;lib\ojdbc8.jar" com.eitc.apiserver.gui.SwingApplication
```

Linux 的 classpath 分隔符應改為冒號：

```shell
java -cp 'run-bin:lib/ojdbc8.jar' com.eitc.apiserver.ApiServer
```

## 擴充端點

1. 在適合的 package 建立 Repository，集中管理 SQL。
2. 在 `com.eitc.apiserver.handlers` 建立實作 `ApiHandler` 的類別。
3. 由 `methods()` 宣告允許的 HTTP methods。
4. 在 `handle()` 驗證輸入並回傳 `ApiResult`。
5. 在 `ApiHttpServer.createRoutes()` 註冊路由。

目前 JSON 較簡單，因此由 `JsonUtil` 安全輸出字串。資料模型變複雜時，應導入成熟的 JSON serialization library。
