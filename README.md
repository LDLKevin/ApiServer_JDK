# API Server

> 本專案正在進行框架重構（GitHub issue #1–#5），完整文件會在 #5 重寫。本頁只記錄目前確定的內容。

純 JDK 的輕量 API Server：HTTP 用 JDK 內建的 `com.sun.net.httpserver.HttpServer`，Oracle 透過 `lib/ojdbc8.jar` 存取。編譯目標 Java 17。主要使用 Swing GUI（`com.eitc.apiserver.gui.SwingApplication`），也可用 CLI（`com.eitc.apiserver.ApiServer [port]`）。

## 套件

| 套件 | 內容 | 誰維護 |
|---|---|---|
| `com.eitc.apiserver.core`（含子套件） | 框架：HTTP Server、路由、參數解析、錯誤對應、DB 連線 | 框架維護者 |
| `com.eitc.apiserver.gui` | Swing 介面 | 框架維護者 |
| `com.eitc.apiserver.api` | `Routes.java`：所有端點清單 | API 維護者 |
| `com.eitc.apiserver.api.<分類>` | 各分類的 Handler 與 Repository | API 維護者 |

## 設定（`.env`）

設定檔是工作目錄下的 `.env`（含密碼，不進 git），欄位說明寫在 `.env.example` 的註解裡。修改後要重新啟動 Server 才會生效。

- **GUI**：在「設定」分頁填寫後按「存檔」。存檔時只更新值，保留註解與其他自訂 key，並用與啟動時相同的規則先驗證。可按「讀取 Config.ini」取得段落清單，選一列連線按「測試連線」確認帳密。找不到 `.env` 時 GUI 會自動切到此分頁。
- **CLI**：複製 `.env.example` 為 `.env` 後手動填寫。

- DB 的 IP、PORT、SID 由 DBA 維護在 `DB_CONFIG_INI_PATH` 指向的 Config.ini；`.env` 只填段落名稱與帳號密碼。
- 具名連線格式為 `DB_<連線名稱>_SECTION/USERNAME/PASSWORD`，至少要有 `DEFAULT`。Repository 用 `databases.get("名稱")` 取得其他連線。
- 每次啟動 Server 都會重新讀取 `.env` 與 Config.ini，讀不到或缺欄位就拒絕啟動，並說明是哪個檔案、段落或欄位的問題。

## Log

使用 SLF4J + Logback，`LOG_*` 設定在 `.env`，啟動 Server 時套用。

```text
logs/
├── server/server.log            ← 啟動/停止、404/405、所有 ERROR
└── api/<分類>/<服務>.log         ← 該路由的每筆請求，以及處理期間 Handler/Repository 寫的 log
```

- 每筆請求一行：狀態碼、method、URI、耗時、來源、request body（`password`/`token`/`secret` 欄位遮罩）、response body（超過 2000 字截斷）。
- 500 的 stack trace 同時寫進該路由檔與 server.log。
- 每天輪轉，單檔超過 `LOG_MAX_FILE_SIZE` 時同一天再切（`service1.2026-12-01.0.log`…）；保留 `LOG_MAX_HISTORY_DAYS` 天。`LOG_TOTAL_SIZE_CAP` 是**每條路由各自**的上限，不是全部加總。
- 在 Handler 或 Repository 裡寫 log：`private static final Logger LOG = LoggerFactory.getLogger(XxxHandler.class);`，會自動寫進該路由的檔案。

## 新增一支 API

1. 在 `com.eitc.apiserver.api.<分類>` 建立 Repository，所有 SQL 放這裡，一律用 `PreparedStatement` 與 try-with-resources。建構子接收 `ConnectionProvider`。
2. 在同一套件建立實作 `ApiHandler` 的 Handler：`methods()` 宣告允許的 HTTP method，`handle(ApiRequest)` 回傳 `ApiResult`。
3. 在 `Routes.java` 加一行 `routes.add("/api/<分類>/<服務>", new XxxHandler(new XxxRepository(databases.getDefault())));`

路徑必須是 `/api/{分類}/{服務}`，兩段都只能用小寫英數字，格式不符或重複註冊時 Server 會拒絕啟動。範本見 `api/demo/`（`/api/demo/test`，對 `WPS1.API_TEST` 做 CRUD）。

## 框架統一處理的事

- 參數：POST、PUT、PATCH 讀 `application/x-www-form-urlencoded` body（上限 8 KiB），其他 method 讀 query string。用 `requireParam`、`optionalParam`、`ensureOnlyParams` 取值與檢查。
- 錯誤對應：`IllegalArgumentException` → 400（訊息會回給呼叫端）；Oracle ORA-00001 → 409；其他例外 → 500（不回傳細節，細節只寫 log）。未註冊路徑 → 404；不支援的 method → 405 並附 `Allow` header。
- JSON 以字串手動組合，動態值一律經過 `JsonUtil.quote()`。
