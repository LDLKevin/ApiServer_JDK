# 依路由拆分 log 檔（SiftingAppender + MDC）

每條路由有自己的 log 檔 `logs/api/{分類}/{版本}/{服務}.log`（版本見 [ADR 0009](0009-versioned-routes.md)），方便各業務窗口只看自己的 API。框架在 Handler 執行期間設定 MDC `apiRoute`，再由 Logback 的 SiftingAppender 依此分檔。這樣 Handler 和 Repository 只要照一般方式取得 SLF4J Logger，寫出的 log 就會自動落到正確的檔案，不必知道 log 的檔名或目錄。

## Consequences

- 路由格式因此被限制為 `/api/{分類}/v{版本}/{服務}`，而且只能用小寫英數字，讓路徑可以直接當作安全的目錄與檔名，在註冊時就檢查。
- 不屬於任何路由的事件（啟動、停止、404、405）寫進 `logs/server/server.log`；所有 ERROR 會**同時**寫進路由檔與 server.log，讓維運只看一個檔就能掌握所有錯誤。
- `LOG_TOTAL_SIZE_CAP` 是 Logback 依每個 appender 各自計算的上限，因此是**每條路由各自**的上限，不是全部加總，預設值刻意調低到 200MB。
- 設定檔取名為 `logback-apiserver.xml`，而不是 `logback.xml`，以免 Logback 在讀取 `.env` 之前就自動載入它。它在每次啟動 Server 時由框架明確套用，所以修改 `LOG_*` 後重新啟動就會生效。
- 若 Handler 自己開執行緒，新執行緒不會帶著 MDC，該執行緒寫的 log 會進 server.log。
