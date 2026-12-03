---
status: accepted
---

# 請求 body 同時支援 form、JSON 與 multipart/form-data

原本 POST、PUT、PATCH 只收 `application/x-www-form-urlencoded`（[ADR 0003](0003-handler-contract-and-central-error-mapping.md) 的 `ApiRequest`）。form 只能表達一層字串，做不到巢狀寫入（例如艙單連同提單、明細一次新增），也不能上傳檔案。業界的 RESTful API 以 JSON 為主，但現有客戶都用 form；依 [ADR 0009](0009-versioned-routes.md)，改變必填參數的格式算破壞性變更。

因此框架對每條路由都同時接受三種 Content-Type，由 Handler 依需要讀取：

| Content-Type | 扁平參數（`text()`、`requireDate()`…） | 額外能力 |
|---|---|---|
| `application/x-www-form-urlencoded` | body 的 key=value | — |
| `application/json` | 最外層物件的字串、數字、布林 | `request.body(Xxx.class)`：整份 body 轉成 record，可巢狀 |
| `multipart/form-data` | 沒有 `filename` 的文字欄位 | `request.file(name)`、`requireFile(name)`、`files(name)`：上傳的檔案 |

現有 Handler 不需要修改：客戶改送 JSON 或 multipart，`requireText("no")` 照樣拿得到值，不必升版。需要巢狀資料的 API 用 `body()`，再用 `Validate` 檢查必填；需要檔案的 API 用 `file()`。請求格式不對時，這些方法回 400，並說明應該用哪種 Content-Type。

## 規則

**共通**
- 只有 POST、PUT、PATCH 讀 body；其他 method 讀 query string。
- 其他 Content-Type（含沒帶）回 **415**；body 超過上限回 **413**。這兩個原本都是 400，改成業界慣用的狀態碼。
- 上限是 `.env` 的 `REQUEST_MAX_FORM_SIZE`（預設 64KB）、`REQUEST_MAX_JSON_SIZE`（256KB）、`REQUEST_MAX_MULTIPART_SIZE`（10MB，整個請求），GUI「設定」分頁可以修改。有 `Content-Length` 時先比對，沒有時邊讀邊算，超過就停止讀取。
- 字元編碼一律 UTF-8。扁平參數的規則不變：空的或重複的名稱回 400，空白視為沒帶，Handler 沒讀的參數忽略。

**JSON**
- body 必須是 JSON 物件。格式錯誤（含註解、單引號、尾端多餘字元）回 400「JSON 格式錯誤」，不帶 Gson 的細節。
- 扁平參數：數字以 `BigDecimal.toPlainString()` 轉成字串，所以 `"qty": "3"` 和 `"qty": 3` 對 `requireInteger("qty")` 一樣；`null` 視為沒帶；物件和陣列只能用 `body()` 讀。
- `body(Class<T>)` 使用 `JsonUtil` 同一組 adapter：日期為 ISO 格式，不認得的欄位忽略，型別或日期格式不符回 400。
- Gson 遇到缺少的欄位會填 `null`，數字型別若用 `int` 則會變成 0，所以 body 用的 record 要用 `Integer`、`BigDecimal` 等包裝型別。必填由 Handler 用 `Validate` 檢查：`require(value, "no")`、`requireNonEmpty(list, "bills")`、`each(list, "bills", (bill, path) -> ...)`，訊息會指出完整路徑，例如「缺少欄位：bills[1].items[0].seq」。長度與允許值仍交給 table 的 CONSTRAINT（ADR 0003）。

**multipart/form-data**
- 用 Apache Commons FileUpload 2 的串流 API 解析，每個段落讀進記憶體，不寫暫存檔。
- 沒有 `filename` 的段落是文字欄位，進參數表，名稱重複回 400。
- 有 `filename` 的段落轉成 `UploadedFile(fileName, contentType, content)`。同一個名稱可以有多個檔案：`files(name)` 回傳全部；`file(name)` 只取一個，多個時回 400。`fileName` 去掉客戶端的目錄；`contentType` 是客戶自己填的，不可信。瀏覽器表單裡沒選檔案的欄位（`filename=""`）會被略過。
- 框架不存檔。存進 DB（BLOB）或磁碟、檢查副檔名與大小，都是 Handler 的事。

**Log**
- form 照舊：名稱含 `password`、`token`、`secret` 的值遮罩。
- JSON 輸出遮罩後的 JSON，任何深度的敏感欄位都遮。
- multipart 文字欄位同 form；檔案只記 `doc=<file 報表.pdf, 12345 bytes, application/pdf>`，不記內容。

## Considered Options

- **只收 JSON**：符合業界慣例，但 kuanmao、weixingquan 的客戶都要改，所有 API 都要升到 v2。
- **只收 form，巢狀用 `bills[0].no=...` 的寫法**：這種寫法沒有標準，各家框架解析方式不同。
- **每條路由宣告接受哪些 Content-Type（類似 `methods()`）**：415 可以更精確，但每個 Handler 要多寫一個方法。現在讓框架全收，由 `body()`、`file()` 在讀取時檢查。
- **自己寫 multipart parser**：符合 [ADR 0004](0004-plain-jdk-no-build-tool.md) 的純 JDK 原則，約 150 行，但會多一個自己維護的攻擊面（boundary 錯誤、段落沒結尾、超大 header），而專案沒有自動化測試。選擇引入 FileUpload 2（`commons-fileupload2-core` 加上它依賴的 `commons-io`），用兩個 jar 換來處理過大量邊界情況的實作。
- **必填檢查交給 Handler 自己寫 if**：不用多學東西，但巢狀資料的欄位路徑（`bills[1].no`）每個 Handler 都要自己組，訊息也會不一致。所以由框架提供 `Validate`。
- **檔案串流到暫存檔**：可以接收很大的檔案，但要處理暫存檔清理，Handler 也要面對檔案路徑。目前放在記憶體，上限可設定。

## Consequences

- `ApiRequest` 多出 `body()`、`file()`、`requireFile()`、`files()`，新增 `UploadedFile` 與 `Validate`。這是 Handler 契約的擴充，現有方法都不變。
- 送錯 Content-Type 從 400 變 415，body 過大從 400 變 413。框架內部用 `RequestRejectedException` 帶狀態碼，Handler 不使用它。
- **FileUpload 2 目前只有 milestone 版（2.0.0-M5），還沒有正式版。** API 在正式版前可能變動；升版時要重跑 multipart 的冒煙測試。只用到串流 API（`AbstractFileUpload.getItemIterator(RequestContext)`），轉接程式碼集中在 `ApiRequest` 底部。
- **記憶體**：請求內容整個放在記憶體，最壞情況約是 `SERVER_THREAD_POOL_SIZE × REQUEST_MAX_MULTIPART_SIZE`（預設 10 × 10MB）。調大任何一個都要考慮主機記憶體與 JVM 的 `-Xmx`。
- **安全**：瀏覽器把 form 和 multipart 視為 simple request，跨站送出時不會先發 preflight（CSRF 風險），JSON 會。本專案靠 WAF 的 API Key 防護，瀏覽器端的呼叫者不該把 API Key 放在跨站可用的地方。
- 部署前要確認 WAF 的請求大小上限與檔案檢查規則，否則上傳可能在 WAF 就被擋下。
