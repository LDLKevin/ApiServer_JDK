# 統一回應格式 `{code, message, data}`，以 Gson 序列化 record

原本 Handler 要手動拼 JSON 字串，動態值都得經過 `JsonUtil.quote()`。欄位一多就容易漏掉跳脫或拼錯格式，每支 API 的回應形狀也各不相同。現在改成 Handler 回傳 `ApiResult<T>`，`data` 放 Repository 查出的 record，由框架用 Gson 序列化成 `{"code":0|1,"message":"...","data":...}`。框架自己產生的 404、405、400、409、500 也使用同一個格式。

## Considered Options

- **Jackson**：功能最完整，但需要 databind、core、annotations 三個 jar，處理 `java.time` 還要再加 jsr310 模組。Gson 只有一個 jar，2.10 版以後支援 record，`java.time` 只要在 `JsonUtil` 註冊三個 adapter 就能處理。
- **一律回 HTTP 200，只靠 `code` 判斷成敗**：前端寫起來較單純，但 log、監控和瀏覽器開發工具就分不出失敗。所以保留 HTTP 狀態碼的意義，`code` 只是方便前端的欄位，固定為 0 或 1，不開放自訂。
- **工廠方法用 `ok` / `notFound` / `conflict`**：名稱本身就看得出狀態碼，但使用者希望只記 `success` 和 `error` 兩個名字，所以失敗時的狀態碼改由 `error(status, message)` 的參數指定。

## Consequences

- 新增 API 時多寫一個 record。Repository 負責把 `ResultSet` 轉成 record，Handler 不接觸 `ResultSet`。
- 成功一律回 200，POST 新增也不回 201。
- `null` 一律輸出（`serializeNulls`），回應的欄位永遠固定。
- 日期時間只支援 `LocalDate`、`LocalDateTime`、`LocalTime`，輸出 ISO-8601 格式。`java.sql.Date`、`Timestamp`、`java.util.Date` 會被 Gson 依系統語系格式化，因此規定不使用。
- `success(String)` 會被解析成 `success(T data)`。只有訊息、沒有資料時，必須寫成 `success(message, null)`。
- 移除 `ApiResult.of(status, rawJson)`，只保留一種寫法。
