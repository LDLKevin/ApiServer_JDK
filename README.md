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

## 新增一支 API

1. 在 `com.eitc.apiserver.api.<分類>` 建立 Repository，所有 SQL 放這裡，一律用 `PreparedStatement` 與 try-with-resources。建構子接收 `ConnectionProvider`。
2. 在同一套件建立實作 `ApiHandler` 的 Handler：`methods()` 宣告允許的 HTTP method，`handle(ApiRequest)` 回傳 `ApiResult`。
3. 在 `Routes.java` 加一行 `routes.add("/api/<分類>/<服務>", new XxxHandler(new XxxRepository(databases.getDefault())));`

路徑必須是 `/api/{分類}/{服務}`，兩段都只能用小寫英數字，格式不符或重複註冊時 Server 會拒絕啟動。範本見 `api/demo/`（`/api/demo/test`，對 `WPS1.API_TEST` 做 CRUD）。

## 框架統一處理的事

- 參數：POST、PUT、PATCH 讀 `application/x-www-form-urlencoded` body（上限 8 KiB），其他 method 讀 query string。用 `requireParam`、`optionalParam`、`ensureOnlyParams` 取值與檢查。
- 錯誤對應：`IllegalArgumentException` → 400（訊息會回給呼叫端）；Oracle ORA-00001 → 409；其他例外 → 500（不回傳細節，細節只寫 log）。未註冊路徑 → 404；不支援的 method → 405 並附 `Allow` header。
- JSON 以字串手動組合，動態值一律經過 `JsonUtil.quote()`。
