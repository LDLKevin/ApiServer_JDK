# 每支 API 一個檔案：record、HTTP 處理與 SQL 都放在 Handler 內

原本每支 API 拆成三個檔案：回應資料的 record 與 Repository 放在 `api.{分類}`，供各版本共用；Handler 放在 `api.{分類}.v{版本}`（[ADR 0009](0009-versioned-routes.md)）。現在改成每支 API 只有一個 `api.{分類}.v{版本}.XxxHandler`，裡面依序放 `public record`、HTTP 處理、SQL 的 private 方法。建構子直接接收 `ConnectionProvider`。

這個專案沒有 IoC 容器，目前的 API 都是簡單的 CRUD，三層之間只是一對一轉手：一支 API 要開三個檔案、在三個檔案之間跳來跳去，換來的分層卻沒有被其他程式重複使用。合併後，8 支 API 從 24 個檔案變成 8 個，維護者打開一個檔案就能看到這支 API 的參數、回應欄位與 SQL。SQL 以 text block 寫在使用它的方法內，不再拆成常數，讀方法時就能直接看到完整的語句。

## Considered Options

- **維持 record、Repository、Handler 三個檔案**：SQL 與 HTTP 分開，`v2` 可以直接共用 `v1` 的 Repository。但目前沒有任何 API 有第二個版本，共用只是預留，日常卻要一直付出三個檔案的成本。
- **record 收進 Repository，Handler 獨立（每支 API 兩個檔案）**：保留版本共用 SQL 的能力，檔案數減少三分之一。是折衷方案，但維護者仍要在兩個檔案之間切換。

## Consequences

- 升版時，`v2` 是從 `v1` 複製出來的獨立檔案，各自擁有一份 record 與 SQL。資料表之後若有變更，兩個版本的 Handler 都要檢查；這是選擇單一檔案的代價。若某個分類開始有多個版本長期並存，屆時再考慮把共用的 SQL 抽出來。
- 單一檔案較長：單表 CRUD 約 250 行，巢狀的艙單約 350 行。檔案內固定分成 `// ---- HTTP ----` 與 `// ---- SQL ----` 兩段，SQL 方法命名為 `findAll`、`find`、`insertRow`、`updateRow`、`deleteRow`，避免與 HTTP 的 `delete(request)` 混淆。
- 原本的規則「SQL 只放在 Repository」改為「SQL 只放在 Handler 的 private 方法」：HTTP 處理的部分仍不直接接觸 `ResultSet`，一律透過 `toXxx(ResultSet)` 轉成 record。
- `Routes.java` 的註冊簡化為 `db -> new XxxHandler(db.getDefault())`。
