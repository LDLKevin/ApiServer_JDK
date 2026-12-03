# Handler 不接觸 HttpExchange，錯誤對應集中在框架

專案要交接給只負責新增 API 的維護者，目標是「新增 API 只需要寫一個 Handler（內含回應資料的 record 與 SQL，見 [ADR 0010](0010-one-file-per-endpoint.md)），再在 `Routes.java` 加一行」。所以 Handler 只拿到已解析好的 `ApiRequest`，回傳 `ApiResult`（格式見 [ADR 0005](0005-api-result-envelope-with-gson.md)）。HTTP 細節、參數解析和錯誤轉換都由框架統一處理（現在集中在 `RequestDispatcher`，`ApiHttpServer` 只負責收送 HTTP，見下方 Consequences）：`IllegalArgumentException` → 400，ORA-00001 → 409，違反 table 限制的 Oracle 錯誤（ORA-01400、01407、01438、02290、02291、12899）→ 400 並附固定的中文訊息，其他例外 → 不含細節的 500。

## Considered Options

- **Handler 直接處理 `HttpExchange`、各自 try/catch（原做法）**：每支 API 重複一樣的程式碼，而且很容易有人把 SQL 錯誤訊息直接回給呼叫端，因此放棄。
- **自訂例外階層（`BadRequestException` 等）**：比較精確，但多一套要學的東西。目前沿用 `IllegalArgumentException` 的既有慣例，代價是 Handler 丟出的 `IllegalArgumentException` 訊息一定會回給呼叫端，訊息必須寫成給呼叫端看的句子。

## Consequences

- 路由表從 `ApiHttpServer` 抽出到 `api/Routes.java`，讓維護者完全不需要打開框架檔案。
- 請求處理（路由比對、405、解析、錯誤對應、access log）後來從 `ApiHttpServer` 抽到 `RequestDispatcher`：輸入是記憶體中的 `IncomingRequest`，輸出是 `OutgoingResponse`，不碰 socket。`ApiHttpServer` 只把 `HttpExchange` 轉成 `IncomingRequest` 並寫回應，所以上述對應規則可以不起 Server、不連 DB 直接驗證。
- 欄位長度、允許值、關聯是否存在都交給 table 的 CONSTRAINT 檢查，Handler 只檢查必填與型別。代價是 400 的訊息不會指出是哪個欄位，因為 Oracle 的錯誤訊息含有 SQL 物件名稱，不能回給呼叫端。
- Handler 透過連線名稱取得 `ConnectionProvider`，不自己讀設定。設定錯誤（找不到的連線名稱、格式不對的路徑）都在**啟動時**失敗。Handler 由 `Routes.java` 的 `db -> ...` 建立，只有開放的分類會執行（見 [ADR 0008](0008-one-process-per-entry.md)），所以只檢查到本程序用到的連線，不會等到第一個請求才發現。
