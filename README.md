# API Server

純 JDK 的輕量 API Server：HTTP 用 JDK 內建的 `com.sun.net.httpserver.HttpServer`，Oracle 透過 `ojdbc8` 存取，log 用 SLF4J + Logback，回應用 Gson 序列化成 JSON。不使用 Spring 或 Maven（原因見 [ADR 0004](docs/adr/0004-plain-jdk-no-build-tool.md)、[ADR 0005](docs/adr/0005-api-result-envelope-with-gson.md)）。編譯目標 Java 17。

主要透過 Swing GUI 操作，也可用 CLI 啟動。用語定義見 [GLOSSARY.md](GLOSSARY.md)，重大設計決定見 [docs/adr/](docs/adr/)。

## 目錄

- [部署與啟動](#部署與啟動)
- [多入口部署](#多入口部署)
- [設定（.env）](#設定env)
- [新增一支 API](#新增一支-api)
- [版本政策](#版本政策)
- [框架統一處理的事](#框架統一處理的事)
- [Log](#log)
- [專案結構](#專案結構)
- [現有 API 與資料表](#現有-api-與資料表)
- [開發環境](#開發環境)

## 部署與啟動

### 匯出 runnable jar（Eclipse）

1. 在 `SwingApplication` 上執行一次 **Run As → Java Application**，建立 launch configuration。
2. **File → Export → Java → Runnable JAR file**：
   - Launch configuration：`SwingApplication - ApiServer`
   - Library handling：**Package required libraries into generated JAR**
3. `lib/` 裡的 jar（ojdbc8、slf4j、logback、gson、commons-fileupload2-core、commons-io）和 `src/logback-apiserver.xml` 都會一起打包進去。

### 部署資料夾

```text
某資料夾/
├── 關貿ApiServer.jar   ← 檔名可自訂，GUI 視窗標題會顯示檔名
├── .env                ← 第一次可由 GUI 的「設定」分頁產生
└── logs/               ← 第一次啟動時自動建立（位置由 LOG_DIR 決定）
```

`.env` 和相對路徑的 `logs/` 都以**工作目錄**為準。雙擊 jar 時工作目錄通常就是 jar 所在的資料夾；用捷徑或排程啟動時請確認「開始位置」。GUI「設定」分頁上方會顯示目前實際讀取的 `.env` 路徑。

### 啟動

- **GUI**：雙擊 jar，在「Server」分頁按「啟動 Server」。Port 一律使用 `.env` 的 `SERVER_PORT`，要改請到「設定」分頁。啟動後「開放分類」會用大字顯示本程序開放的分類與實際的 Port，視窗標題也會變成「檔名 — 分類 :Port」。
- **CLI**：`java -cp ApiServer.jar com.eitc.apiserver.ApiServer [port]`。沒帶 port 時使用 `.env` 的 `SERVER_PORT`；帶了而且和 `SERVER_PORT` 不同時，server.log 會寫一筆 WARN。

Server 監聽所有網路介面（`0.0.0.0`），GUI 會列出本機可連線的 IPv4。執行環境需要 Java 17 以上。

## 多入口部署

正式環境中，WAF 依客戶分成多個**入口**，每個入口轉送到不同的 port。WAF 無法依入口限制路徑，所以**每個入口各跑一個程序**，每個程序只開放 `.env` 的 `API_CATEGORIES` 列出的分類，其他分類的路由對它而言不存在（404）。設計見 [ADR 0008](docs/adr/0008-one-process-per-entry.md)。

| 入口 | WAF 檢查 | Port | `API_CATEGORIES` | 資料夾範例 |
|---|---|---|---|---|
| 關貿入口 | IP 白名單 + API Key | 8080 | `kuanmao` | `D:\ApiServer\kuanmao\關貿ApiServer.jar` |
| 衛星犬入口 | 任意 IP + API Key | 8081 | `weixingquan` | `D:\ApiServer\weixingquan\衛星犬ApiServer.jar` |

- 每個入口一個資料夾，放**同一份 jar**（檔名可不同）和各自的 `.env`。兩份 `.env` 的 `SERVER_PORT`、`API_CATEGORIES` 不同，`LOG_DIR` 用預設的相對路徑 `logs`，log 就會各自分開。
- **主機防火牆只允許 WAF 連入這些 port，這是必做項目**。程式本身不檢查連線來源，直接連到 port 的請求會繞過 WAF 的白名單與 API Key。
- 兩份 `.env` 不可以列出相同的分類。程式無法跨程序檢查，請在部署時確認。

**部署後驗證**（每個入口都要做）：

1. 經該入口呼叫**本分類**的一支 API，例如 `GET /api/kuanmao/v1/container` → 200。
2. 經該入口呼叫**另一個分類**的 API，例如 `GET /api/weixingquan/v1/device` → 404。這證明分類隔離有效。
3. 從非 WAF 的機器直接連該 port → 連不上（被主機防火牆擋下）。

## 設定（.env）

`.env` 含密碼，不進 git。欄位說明寫在 [`.env.example`](.env.example) 的註解裡；**修改後要重新啟動 Server 才會生效**。

- **GUI**：在「設定」分頁填寫後按「存檔」。存檔時只更新值，保留註解與其他自訂 key，並用與啟動時相同的規則先驗證。可按「讀取 Config.ini」取得段落清單，選一列連線按「測試連線」確認帳密。找不到 `.env` 時 GUI 會自動切到此分頁，並擋下啟動。
- **CLI**：複製 `.env.example` 為 `.env` 後手動填寫。

| Key | 說明 | 預設 |
|---|---|---|
| `API_CATEGORIES` | 本程序開放的分類，逗號分隔，例如 `kuanmao`。GUI 用勾選框選擇 | 必填 |
| `DB_CONFIG_INI_PATH` | DBA 維護的 Config.ini 路徑，提供各段落的 IP / PORT / SID | 必填 |
| `DB_<名稱>_SECTION` | 該連線使用 Config.ini 的哪個段落 | 必填 |
| `DB_<名稱>_USERNAME` / `DB_<名稱>_PASSWORD` | 該連線的帳號密碼；密碼由 GUI 加密成 `ENC(...)` | 必填 |
| `SERVER_PORT` | 監聽的 Port（1–65535）。GUI 一律使用此值；CLI 沒帶參數時使用 | `8080` |
| `SERVER_THREAD_POOL_SIZE` | 同時處理請求的執行緒數（1–1000），超過的請求排隊 | `10` |
| `REQUEST_MAX_FORM_SIZE` | form body 上限，超過回 413（最大 1GB，下同） | `64KB` |
| `REQUEST_MAX_JSON_SIZE` | JSON body 上限 | `256KB` |
| `REQUEST_MAX_MULTIPART_SIZE` | multipart 整個請求（含所有檔案）的上限 | `10MB` |
| `LOG_DIR` | log 根目錄 | `logs` |
| `LOG_LEVEL` | `TRACE` / `DEBUG` / `INFO` / `WARN` / `ERROR` | `INFO` |
| `LOG_MAX_FILE_SIZE` | 單檔超過此大小就在同一天切新檔 | `10MB` |
| `LOG_MAX_HISTORY_DAYS` | 保留天數（1–3650） | `30` |
| `LOG_TOTAL_SIZE_CAP` | **每條路由各自**的總容量上限 | `200MB` |

預設值與範圍只寫在 `AppConfig`：啟動時的檢查和 GUI「設定」分頁的預填值、提示、數字框範圍都從那裡讀，改預設值只需要改 `AppConfig`（以及本表與 `.env.example` 的說明）。

請求內容整個放在記憶體，最壞情況約用掉 `SERVER_THREAD_POOL_SIZE × REQUEST_MAX_MULTIPART_SIZE`，調大時請一併考慮主機記憶體；WAF 也有自己的大小上限。

`API_CATEGORIES` 規則（違反任何一條都拒絕啟動，訊息會指出是哪個值）：必填；每個值只能是小寫英數字；不可重複；每個分類在 `Routes.java` 中至少要有一條路由。

連線規則：

- 連線名稱只能用大寫英數字，至少要有 `DEFAULT`。新增一組 `DB_ERP_SECTION/USERNAME/PASSWORD` 就多一條名為 `ERP` 的連線。
- 段落名稱不一定等於 SID（例如 `[TEST12C1]` 的 SID 是 `TESTTYN1`），`.env` 填的是**段落名稱**。
- JDBC URL 組成 `jdbc:oracle:thin:@IP:PORT:SID`。
- 每次啟動 Server 都會重新讀 `.env` 與 Config.ini；讀不到或缺欄位就拒絕啟動，並說明是哪個檔案、段落或欄位的問題。
- 值的前後空白會被去掉，不支援引號或跳脫；Windows 路徑照原樣填寫。

### 密碼加密

名稱以 `_PASSWORD` 結尾的值，用 AES-256-GCM 加密後存成 `ENC(...)`。金鑰寫在程式裡（`core/config/SecretCipher.java`），原因與限制見 [ADR 0006](docs/adr/0006-env-password-encryption.md)。

- **只能透過 GUI 加密**：在「設定」分頁輸入密碼後按「存檔」，就會自動加密。沒改過的密碼會保留原本的密文，不會每次存檔都變。
- **舊的明文密碼仍可啟動**：但每次啟動都會在 server.log 寫一筆 WARN，「設定」分頁也會用紅字提醒。打開設定分頁按一次「存檔」，就會全部加密。
- **解不開時拒絕啟動**：密文被改過，或程式換了金鑰，Server 都會拒絕啟動，「設定」分頁也會標示該列。請重新輸入密碼後存檔。
- **換金鑰的代價**：程式裡的金鑰一旦更換，所有機器上的 `.env` 都要在 GUI 重新輸入一次密碼。

## 新增一支 API

每支 API 只有**一個 Handler 檔案**，再加 `Routes.java` 一行。Handler 裡依序放三段：回應資料的 record、HTTP 處理、SQL（設計見 [ADR 0010](docs/adr/0010-one-file-per-endpoint.md)）。範本：

| 情境 | 範本 |
|---|---|
| 單表 CRUD | `api/kuanmao/v1/ContainerHandler.java` |
| 複合主鍵 | `api/weixingquan/v1/LocationHandler.java` |
| 多層巢狀 JSON（每張表各查一次） | `api/kuanmao/v1/ManifestHandler.java` |
| 多層巢狀 JSON（一句 LEFT JOIN） | `api/kuanmao/v2/ManifestHandler.java` |
| 唯讀查詢、依欄位值分組 | `api/eitcweb/v1/FinancialHandler.java` |

路徑格式是 `/api/{分類}/v{版本}/{服務}`，例如 `/api/kuanmao/v1/container`。Handler 放在 `com.eitc.apiserver.api.<分類>.v<版本>`，檔名 `XxxHandler.java`。

**1. 回應資料**：在 Handler 裡寫一個 `public record`。欄位名稱就是 JSON 的欄位名稱。

```java
public final class OrderHandler implements ApiHandler {

    public record Order(String no, String status, LocalDate orderDate, BigDecimal amount,
            LocalDateTime createdAt, LocalDateTime updatedAt) {
    }
    ...
```

**2. HTTP 處理**：
- 實作 `ApiHandler`，在 `methods()` 宣告允許的 method。
- `handle()` 回傳 `ApiResult.success(...)` 或 `ApiResult.error(...)`。
- 不必自己組 JSON，框架會序列化。
- 建構子接收 `ConnectionProvider`。

```java
    private static final Logger LOG = LoggerFactory.getLogger(OrderHandler.class);
    private final ConnectionProvider connections;

    public OrderHandler(ConnectionProvider connections) {
        this.connections = connections;
    }

    @Override
    public Set<String> methods() {
        return Set.of("GET");
    }

    @Override
    public ApiResult<?> handle(ApiRequest request) throws SQLException {
        String no = request.requireText("no");              // 缺參數或空白 → 自動 400
        LOG.info("query order {}", no);                      // 寫進這條路由的 log 檔
        return ApiResult.found(find(no));                    // 查無資料 → 404
    }
```

**3. SQL**：寫成同一個 Handler 裡的 private 方法。
- SQL 以 text block 直接寫在方法內，一律用 `PreparedStatement` 與 try-with-resources。
- 每個操作開一條連線。
- 查詢結果在 SQL 方法內轉成 record，HTTP 處理的部分不接觸 `ResultSet`；多個查詢共用同一種轉換時抽成 `toXxx(ResultSet)`。
- 公司的日期欄位是 `VARCHAR2`，一律透過 `DbDates` 轉換（見下表）。
- `*_UPDATED_AT` 在 UPDATE 時填 `DbDates.now()`；`*_CREATED_AT` 由 DB 預設值填入。
- 寫入的方法命名為 `insertRow`、`updateRow`、`deleteRow`，避免和 HTTP 的 `delete(request)` 混淆。

```java
    private Optional<Order> find(String no) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(
                        """
                        SELECT ORDR_NO,
                               ORDR_STATUS,
                               ORDR_DATE,
                               ORDR_AMOUNT,
                               ORDR_CREATED_AT,
                               ORDR_UPDATED_AT
                          FROM WPWB_ORDR
                         WHERE ORDR_NO = ?
                        """)) {
            statement.setString(1, no);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? Optional.of(toOrder(rs)) : Optional.empty();
            }
        }
    }

    private static Order toOrder(ResultSet rs) throws SQLException {
        return new Order(
                rs.getString("ORDR_NO"),
                rs.getString("ORDR_STATUS"),
                DbDates.date(rs, "ORDR_DATE"),
                rs.getBigDecimal("ORDR_AMOUNT"),
                DbDates.dateTime(rs, "ORDR_CREATED_AT"),
                DbDates.dateTime(rs, "ORDR_UPDATED_AT"));
    }
}
```

欄位型別的對應方式：

| Oracle | record 欄位型別 | 讀取 | 寫入 |
|---|---|---|---|
| `VARCHAR2` / `CHAR` / `NVARCHAR2` | `String` | `rs.getString` | `setString` |
| `NUMBER`（含小數） | `BigDecimal` | `rs.getBigDecimal` | `setBigDecimal`（可傳 `null`） |
| `NUMBER`（整數，可能為 NULL） | `Integer` | `rs.getBigDecimal` 再轉；`getInt` 遇到 NULL 會回 0 | `setObject(i, v, Types.INTEGER)` |
| `VARCHAR2(8)` 存 `YYYYMMDD` | `LocalDate` | `DbDates.date(rs, "X")`，輸出 `"2026-12-01"` | `setString(i, DbDates.toDb(v))` |
| `VARCHAR2(19)` 存 `YYYY/MM/DD HH24:MI:SS` | `LocalDateTime` | `DbDates.dateTime(rs, "X")`，輸出 `"2026-12-01T08:30:00"` | `setString(i, DbDates.toDb(v))` |

- 日期欄位是空字串或全空白時讀成 `null`。格式錯誤（例如 `'20261399'`）時丟例外，回 500，log 會寫出欄位名稱與值，讓髒資料被發現。
- 不要用 `java.sql.Date`、`java.sql.Timestamp`、`java.util.Date`：Gson 輸出這些型別的格式會隨系統語系改變。

**4. 註冊路由**（`api/Routes.java`）：

```java
routes.add("/api/kuanmao/v1/order", db -> new OrderHandler(db.getDefault()));
```

規則：

- 路徑必須是 `/api/{分類}/v{版本}/{服務}`：分類與服務只能用小寫英數字，版本是 `v` 加上不以 0 開頭的正整數。格式不符或重複註冊，Server 會拒絕啟動。
- `db -> ...` 只有在該分類列在 `API_CATEGORIES` 時才會執行，所以程序只會用到自己開放的分類需要的連線。
- 用預設連線就寫 `db.getDefault()`；用其他連線就寫 `db.get("名稱")`。名稱要先在 `.env` 設定，否則 Server 會拒絕啟動。
- 新分類要對應一個 WAF 入口，並在部署時新增一個資料夾（見[多入口部署](#多入口部署)）。

## 版本政策

- 只有**破壞性變更**才升版：移除欄位、改變欄位意義或格式、改變必填參數。
- 新增欄位或新增 API **不**升版。客戶端必須忽略不認得的欄位。
- 升版時新舊版本並存：新增 `api.<分類>.v2.XxxHandler`，在 `Routes.java` 加一行 `/api/<分類>/v2/xxx`，`v1` 保持不動，直到客戶完成移轉後再移除。
- 版本跟著分類各自演進，關貿升到 `v2` 不影響衛星犬。設計見 [ADR 0009](docs/adr/0009-versioned-routes.md)。
- `v2` 是獨立的 Handler 檔案：從 `v1` 複製 record 與 SQL 後再修改，`v1` 不動。兩個版本各有一份 SQL，之後資料表變更時兩個檔案都要檢查（見 [ADR 0010](docs/adr/0010-one-file-per-endpoint.md)）。

## 框架統一處理的事

Handler 只寫業務邏輯，以下都由框架處理：

**參數**：GET、DELETE 等讀 query string；POST、PUT、PATCH 讀 body，接受三種 Content-Type（設計見 [ADR 0011](docs/adr/0011-request-body-form-json-multipart.md)）：

| Content-Type | 扁平參數來自 | 額外能力 |
|---|---|---|
| `application/x-www-form-urlencoded` | 每個 key=value | — |
| `application/json` | 最外層物件的字串、數字、布林（`null`、物件、陣列不算） | `body(Xxx.class)` 把整份 body 轉成 record |
| `multipart/form-data` | 沒有 `filename` 的文字欄位 | `file(name)`、`requireFile(name)`、`files(name)` 取得上傳的檔案 |

其他 Content-Type 回 415，超過 `REQUEST_MAX_*_SIZE` 回 413。空的或重複的參數名稱回 400。不論客戶送哪一種格式，下面這些方法都讀得到扁平參數：

| 選填 | 必填 | 型別 |
|---|---|---|
| `text(name)` | `requireText(name)` | `String`（去掉前後空白） |
| `date(name)` | `requireDate(name)` | `LocalDate`，格式 `yyyy-MM-dd` |
| `dateTime(name)` | `requireDateTime(name)` | `LocalDateTime`，格式 `yyyy-MM-ddTHH:mm:ss` |
| `decimal(name)` | `requireDecimal(name)` | `BigDecimal` |
| `integer(name)` | `requireInteger(name)` | `Integer` / `int` |

只有一條規則：**選填的沒帶就回 `null`；必填的沒帶就回 400「缺少參數：xxx」**。空白字串視為沒帶。格式錯誤一律回 400，例如「日期格式錯誤：mfgDate，應為 yyyy-MM-dd」。

- 選填的結果可以直接放進 record，不用另外處理 `null`。
- Handler 沒讀的參數一律忽略，不會回錯誤。所以客戶把參數名稱打錯時（例如 `?No=` ），會被當成沒帶。
- 請求資訊：`method()`、`path()`、`category()`、`version()`、`service()`、`header(name)`。

**巢狀 JSON**：`request.body(Manifest.class)` 用回應那套 Gson 把 body 轉成 record（日期同樣是 ISO 格式），不是 JSON 時回 400。缺少的欄位會是 `null`，所以 body 用的 record 請用 `Integer`、`BigDecimal` 等包裝型別（`int` 缺欄位時會變成 0），再用 `Validate` 檢查必填，訊息會帶完整路徑：

```java
Manifest manifest = request.body(Manifest.class);
Validate.require(manifest.no(), "no");                         // 缺少 → 400「缺少欄位：no」
Validate.requireNonEmpty(manifest.bills(), "bills");           // null 或空陣列 → 400
Validate.each(manifest.bills(), "bills", (bill, path) -> {     // path = "bills[0]"、"bills[1]"…
    Validate.require(bill.no(), path + ".no");                 // → 400「缺少欄位：bills[1].no」
});
```

**上傳檔案**：`requireFile("doc")` 回傳 `UploadedFile`（`fileName()`、`contentType()`、`content()`、`size()`），內容在記憶體。
- 同一個欄位名稱可以傳多個檔案，用 `files(name)` 取得全部。
- `fileName` 已去掉客戶端的目錄；`contentType` 是客戶自己填的，不可信。
- 框架不存檔，也不檢查檔案類型：存進 DB 或磁碟、檢查副檔名與大小都由 Handler 處理。

**回應**：所有回應（包括框架產生的錯誤）都是同一個格式，Content-Type 一律為 `application/json; charset=UTF-8`：

```json
{"code":0,"message":"操作成功","data":{"no":"A001","status":"OPEN","orderDate":"2026-12-01","amount":1200.50}}
{"code":1,"message":"查無此訂單","data":null}
```

- `code`：只有兩個值，`0` 表示成功、`1` 表示失敗。要區分失敗原因，請看 HTTP 狀態碼和 `message`。
- `data`：成功時放 record、`List<record>` 或其他物件；失敗時一律是 `null`。
- 值為 `null` 的欄位一律輸出為 `null`，不會省略，所以前端拿到的欄位永遠固定。

| 寫法 | HTTP | 回應 |
|---|---|---|
| `ApiResult.success()` | 200 | `code 0`、`"操作成功"`、`data null` |
| `ApiResult.success(data)` | 200 | `code 0`、`"操作成功"`、`data` |
| `ApiResult.success("新增成功", data)` | 200 | `code 0`、自訂訊息、`data`（可傳 `null`） |
| `ApiResult.found(optional)` | 200 或 404 | 有值就是 `success(值)`；沒有就是 404「查無資料」 |
| `ApiResult.error("訊息")` | 400 | `code 1`、訊息、`data null` |
| `ApiResult.error(404, "訊息")` | 指定（400–599） | `code 1`、訊息、`data null` |

> ⚠️ `ApiResult.success("新增成功")` 會被當成 `success(data)`，結果是 `data:"新增成功"`，訊息仍是「操作成功」。只要訊息、不帶資料時，請寫成 `success("新增成功", null)`。

成功一律回 200，POST 新增也是 200。列表直接把 `List` 放進 `data`，不另外附筆數；需要分頁或筆數時，自己定義一個 record（例如 `record OrderPage(List<Order> items, int total)`）放進 `data`。

**HTTP 狀態碼**：請求依序檢查：路由是否存在（含分類是否開放）→ method → 解析 body（415、413、400）→ 交給 Handler。

| 狀態碼 | 情境 | message |
|---|---|---|
| 200 | `ApiResult.success(...)` | 預設「操作成功」或自訂 |
| 400 | Handler 丟出 `IllegalArgumentException`，或回傳 `error(msg)`；參數、JSON 或 multipart 格式錯誤；`Validate` 檢查失敗 | 例外訊息會回給呼叫端，請寫成給呼叫端看的句子 |
| 400 | 資料違反 table 的限制：必填欄位為 NULL（ORA-01400/01407）、CHECK（ORA-02290）、關聯資料不存在（ORA-02291）、長度或數值超過上限（ORA-12899/01438） | 「缺少必填欄位」「欄位值不符合規則」「關聯的資料不存在」「欄位長度或數值超過上限」 |
| 404 | 路徑未註冊、分類不在本程序的 `API_CATEGORIES`，或 Handler 回傳 `error(404, msg)` | 「API 不存在」或自訂 |
| 405 | Method 不在 `methods()` 內，附 `Allow` header | 「不支援此 HTTP 方法，可用：…」 |
| 413 | body 超過 `REQUEST_MAX_FORM_SIZE` / `REQUEST_MAX_JSON_SIZE` / `REQUEST_MAX_MULTIPART_SIZE` | 「請求內容過大（上限由 … 設定）」 |
| 415 | POST/PUT/PATCH 的 Content-Type 不是 form、JSON、multipart | 「不支援的 Content-Type：…，可用：…」 |
| 409 | Oracle unique constraint 違反（ORA-00001）；需要自訂訊息時 Handler 可以自行 catch | 「資料已存在」 |
| 500 | 其他所有例外，包括序列化失敗、DB 裡的日期格式錯誤 | 只回「伺服器錯誤」；細節（SQL、stack trace）只寫進 log |

因為長度、允許值都交給 table 的限制檢查，Handler 通常只需要檢查必填與型別。

## Log

`LOG_*` 設定在 `.env`，每次啟動 Server 時套用。

```text
logs/
├── server/server.log                    ← 啟動/停止與啟動時的警告、404/405，以及所有 ERROR
└── api/<分類>/<版本>/<服務>.log          ← 該路由的每筆請求，以及處理期間 Handler 寫的 log
                                            例：logs/api/kuanmao/v1/container.log
```

- 啟動成功時 server.log 會列出 Port、開放的分類、實際註冊的路由，以及因不在 `API_CATEGORIES` 中而未開放的分類。
- 每筆請求一行：狀態碼、method、URI、耗時、客戶 IP（`client`）與實際連線來源（`via`，正式環境就是 WAF）、request body（`password`/`token`/`secret` 欄位遮罩，JSON 任何深度都遮；上傳的檔案只記檔名、大小、類型）、response body（超過 2000 字截斷）。
- 客戶 IP 取 `X-Forwarded-For` **最右邊**的位址（WAF 實際看到的來源）；沒有這個 header 時就是連線來源。若有人繞過 WAF 直接連線，這個值可以偽造，這也是主機防火牆必做的原因之一。
- 500 的 stack trace 同時寫進該路由檔與 server.log。
- 每天輪轉，同一天超過 `LOG_MAX_FILE_SIZE` 時再切檔（`container.2026-12-01.0.log`、`.1.log`…），超過 `LOG_MAX_HISTORY_DAYS` 天自動刪除。`LOG_TOTAL_SIZE_CAP` 是每條路由各自的上限，不同版本算不同路由：20 條路由各 200MB，最壞會用到 4GB。
- 在 Handler 寫 log：`private static final Logger LOG = LoggerFactory.getLogger(XxxHandler.class);`，自動寫進當下路由的檔案。處理請求期間寫的每一行 log，執行緒名稱後面都會帶上 `[客戶IP]`。
- GUI「Server」分頁與 CLI console 會同步即時顯示請求紀錄（GUI 最多保留 100,000 字）。

## 專案結構

```text
ApiServer/
├── .env.example                 ← 設定範本
├── lib/                         ← ojdbc8、slf4j-api、logback-core、logback-classic、gson、commons-fileupload2-core、commons-io
├── src/
│   ├── logback-apiserver.xml    ← log 設定（值來自 .env，不需修改）
│   └── com/eitc/apiserver/
│       ├── ApiServer.java       ← CLI 入口
│       ├── gui/                 ← Swing：SwingApplication 入口、ServerFrame、SettingsPanel
│       ├── core/                ← 框架：HTTP Server、路由、參數與 body 解析、Validate、錯誤對應、JSON
│       │   ├── config/          ← .env（含密碼加解密）與 Config.ini
│       │   ├── db/              ← 具名連線、VARCHAR2 日期轉換（DbDates）
│       │   └── logging/         ← Logback 設定與依路由拆檔
│       └── api/                 ← ★ API 維護者只改這裡
│           ├── Routes.java      ← 所有端點清單
│           ├── kuanmao/v1/      ← 關貿：每支 API 一個 Handler（record + HTTP + SQL）
│           ├── weixingquan/v1/  ← 衛星犬：同上
│           └── eitcweb/v1/      ← eitcweb：同上
├── docs/
│   ├── adr/                     ← 設計決定
│   └── sql/                     ← 各分類資料表的 DDL 與 mock 資料
└── GLOSSARY.md                  ← 用語
```

`core` 與 `gui` 是框架，新增 API 不需要修改。

## 現有 API 與資料表

11 支 API 都使用 `DEFAULT` 連線。kuanmao、weixingquan 的資料表建在該帳號下，DDL 與 mock 資料見 [docs/sql/kuanmao.sql](docs/sql/kuanmao.sql)、[docs/sql/weixingquan.sql](docs/sql/weixingquan.sql)；eitcweb 讀的是公司既有的資料表。

| 路由 | 資料表 | 主鍵參數 |
|---|---|---|
| `/api/kuanmao/v1/container` | `WPWB_KMCT` 貨櫃 | `no` |
| `/api/kuanmao/v1/declaration` | `WPWB_KMDC` 報單 | `no` |
| `/api/kuanmao/v1/manifest` | `WPWB_KMMF` 艙單 → `WPWB_KMBL` 提單 → `WPWB_KMIT` 貨物明細 | `no` |
| `/api/kuanmao/v2/manifest` | 同 v1；介面與回應相同，只有讀取方式不同 | `no` |
| `/api/kuanmao/v1/voyage` | `WPWB_KMVY` 船舶航次 | `no` |
| `/api/kuanmao/v1/invoice` | `WPWB_KMIV` 發票 | `no` |
| `/api/weixingquan/v1/device` | `WPWB_WXDV` 裝置 | `id` |
| `/api/weixingquan/v1/location` | `WPWB_WXLC` 定位紀錄 | `deviceId` + `recordedAt` |
| `/api/weixingquan/v1/alert` | `WPWB_WXAL` 警報 | `no` |
| `/api/eitcweb/v1/communication` | `WPWBFILE` + `WPWBTABL`（公司既有資料表，唯讀） | — |
| `/api/eitcweb/v1/financial` | `WPWBFILE` + `WPWBTABL`（公司既有資料表，唯讀） | — |

`/api/eitcweb/v1/communication` 只接受 `GET ?lang=...`（必填，沒帶回 400），`data` 是 `{AUDIT_ARRAY, DIRECTOR_ARRAY}`，每筆為 `{FILE_DESC, FILE_NAME, FILE_FOLDER_NAME}`，依 `FILE_SQNO` 由新到舊；欄位名稱沿用舊 API 的大寫。

`/api/eitcweb/v1/financial` 只接受 `GET ?lang=...`（必填，沒帶回 400），`data` 是以年度（`FILE_TITLE`）為 key 的物件，年度由新到舊，例如 `{"2025":[…],"2024":[…]}`；每筆為 `{FILE_DESC, FILE_NAME, FILE_FOLDER_NAME}`，同年度內依 `FILE_PRINT_SEQ` 排序。

其餘 API 的 CRUD 方式相同（各欄位見 Handler 的 Javadoc）：

| Method | 參數 | 功能 |
|---|---|---|
| GET | 無 | 查詢全部，`data` 是陣列 |
| GET | `?no=...` | 查詢一筆，`data` 是物件；查無資料回 404 |
| POST | body（form、JSON 或 multipart），全部欄位 | 新增；主鍵重複回 409。回傳新增後的資料（含 `createdAt`） |
| PUT | body（form、JSON 或 multipart），全部欄位 | 依主鍵整筆取代：沒帶的選填欄位會被清成 `null`；查無資料回 404 |
| DELETE | `?no=...` | 刪除；查無資料回 404 |

- 日期參數用 ISO 格式：日期 `2026-12-02`、日期時間 `2026-12-02T14:30:00`。`createdAt`、`updatedAt` 由程式與 DB 填入，不接受參數。
- `location` 的 GET 可以只帶 `deviceId`，查該裝置的全部紀錄。PUT 與 DELETE 都要同時帶 `deviceId` 和 `recordedAt`。
- `location`、`alert` 的 `deviceId` 必須是已存在的裝置，否則回 400「關聯的資料不存在」。刪除裝置時，它的定位紀錄與警報會一併刪除。

### 多層巢狀：`/api/kuanmao/v1/manifest`、`/api/kuanmao/v2/manifest`

回應的結構是艙單 → 提單（`bills`）→ 貨物明細（`items`），共三層。POST/PUT 只處理艙單這一層，提單與明細目前以 SQL 維護；DELETE 艙單時，提單與明細一併刪除（`ON DELETE CASCADE`）。

撰寫巢狀回應的重點：

- 一個 JSON 物件對應一個 record。只有這支 API 用到的部分，寫成 nested record（例如 `Manifest.Bill`）。
- `List<...>` 欄位輸出為 JSON 陣列，資料來自子表。沒有子資料時輸出 `[]`，不要給 `null`。

兩個版本示範兩種組裝方式：

- **v1：每張表各查一次**（同一條連線）。子表依父鍵分組成 `Map`，再由下往上建立明細 → 提單 → 艙單。每句 SQL 都很單純，但要查三次。
- **v2：一句 `LEFT JOIN`**。每列是一筆明細，父表欄位在每列重複；由上往下組裝，用 `Map` 找出已建立的艙單與提單，record 帶可變的 `ArrayList` 再逐列加入。要用 outer join，否則沒有提單的艙單、沒有明細的提單會消失。

## 開發環境

- 用 Eclipse / STS 開啟。`.classpath` 已列出 `lib/` 的所有 jar；新增第三方 jar 時要放進 `lib/` **並**加進 Build Path。
- 編譯目標 Java 17（Eclipse 專案設定）；原始碼為 UTF-8。
- 從 git 拉下專案時沒有 `.env`。第一次執行 GUI 會跳出提醒並切到「設定」分頁，請填入自己的連線資訊、勾選要開放的分類（本機開發可以全部勾選）後存檔。
- 沒有自動化測試。改動後請在 Eclipse 執行 GUI，或用 CLI 啟動後打 `/api/kuanmao/v1/container` 確認。用 Git Bash 的 curl 送中文參數時，請先做 URL 編碼（例如 `owner=%E6%B8%AC%E8%A9%A6`），否則會被終端機的編碼弄亂。
