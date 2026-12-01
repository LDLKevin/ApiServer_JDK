# API Server

純 JDK 的輕量 API Server：HTTP 用 JDK 內建的 `com.sun.net.httpserver.HttpServer`，Oracle 透過 `ojdbc8` 存取，log 用 SLF4J + Logback，回應用 Gson 序列化成 JSON。不使用 Spring 或 Maven（原因見 [ADR 0004](docs/adr/0004-plain-jdk-no-build-tool.md)、[ADR 0005](docs/adr/0005-api-result-envelope-with-gson.md)）。編譯目標 Java 17。

主要透過 Swing GUI 操作，也可用 CLI 啟動。用語定義見 [GLOSSARY.md](GLOSSARY.md)，重大設計決定見 [docs/adr/](docs/adr/)。

## 目錄

- [部署與啟動](#部署與啟動)
- [設定（.env）](#設定env)
- [權限控制](#權限控制)
- [新增一支 API](#新增一支-api)
- [框架統一處理的事](#框架統一處理的事)
- [Log](#log)
- [專案結構](#專案結構)
- [開發環境](#開發環境)

## 部署與啟動

### 匯出 runnable jar（Eclipse）

1. 在 `SwingApplication` 上執行一次 **Run As → Java Application**，建立 launch configuration。
2. **File → Export → Java → Runnable JAR file**：
   - Launch configuration：`SwingApplication - ApiServer`
   - Library handling：**Package required libraries into generated JAR**
3. `lib/` 裡的 jar（ojdbc8、slf4j、logback、gson）和 `src/logback-apiserver.xml` 都會一起打包進去。

### 部署資料夾

```text
某資料夾/
├── ApiServer.jar
├── .env        ← 第一次可由 GUI 的「設定」分頁產生
└── logs/       ← 第一次啟動時自動建立（位置由 LOG_DIR 決定）
```

`.env` 和相對路徑的 `logs/` 都以**工作目錄**為準。雙擊 jar 時工作目錄通常就是 jar 所在的資料夾；用捷徑或排程啟動時請確認「開始位置」。GUI「設定」分頁上方會顯示目前實際讀取的 `.env` 路徑。

### 啟動

- **GUI**：雙擊 `ApiServer.jar`。在「Server」分頁選 Port 後按「啟動 Server」。
- **CLI**：`java -cp ApiServer.jar com.eitc.apiserver.ApiServer [port]`。沒帶 port 時使用 `.env` 的 `SERVER_PORT`。

Server 監聽所有網路介面（`0.0.0.0`），GUI 會列出本機可連線的 IPv4。執行環境需要 Java 17 以上。

## 設定（.env）

`.env` 含密碼，不進 git。欄位說明寫在 [`.env.example`](.env.example) 的註解裡；**修改後要重新啟動 Server 才會生效**。

- **GUI**：在「設定」分頁填寫後按「存檔」。存檔時只更新值，保留註解與其他自訂 key，並用與啟動時相同的規則先驗證。可按「讀取 Config.ini」取得段落清單，選一列連線按「測試連線」確認帳密。找不到 `.env` 時 GUI 會自動切到此分頁，並擋下啟動。
- **CLI**：複製 `.env.example` 為 `.env` 後手動填寫。

| Key | 說明 | 預設 |
|---|---|---|
| `DB_CONFIG_INI_PATH` | DBA 維護的 Config.ini 路徑，提供各段落的 IP / PORT / SID | 必填 |
| `DB_<名稱>_SECTION` | 該連線使用 Config.ini 的哪個段落 | 必填 |
| `DB_<名稱>_USERNAME` / `DB_<名稱>_PASSWORD` | 該連線的帳號密碼；密碼由 GUI 加密成 `ENC(...)` | 必填 |
| `SERVER_PORT` | GUI 的 Port 預設值；CLI 沒帶參數時使用 | `8080` |
| `LOG_DIR` | log 根目錄 | `logs` |
| `LOG_LEVEL` | `TRACE` / `DEBUG` / `INFO` / `WARN` / `ERROR` | `INFO` |
| `LOG_MAX_FILE_SIZE` | 單檔超過此大小就在同一天切新檔 | `10MB` |
| `LOG_MAX_HISTORY_DAYS` | 保留天數 | `30` |
| `LOG_TOTAL_SIZE_CAP` | **每條路由各自**的總容量上限 | `200MB` |
| `AUTH_ENABLED` | 是否檢查客戶權限；`false` 只限本機開發 | `true` |
| `AUTH_TRUSTED_PROXIES` | WAF 的 IP（逗號分隔，只能填 IP） | `AUTH_ENABLED=true` 時必填 |
| `AUTH_CONNECTION` | 權限表 `WPWB_APIC` 所在的連線名稱 | `DEFAULT` |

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

## 權限控制

正式環境的請求會先經過 WAF，由 WAF 驗證 API key，再轉發到本 Server，並用 `X-Forwarded-For` 帶上客戶的真實 IP。本 Server 依客戶 IP，查資料表 `WPWB_APIC` 決定該客戶能呼叫哪些路由（設計見 [ADR 0007](docs/adr/0007-client-ip-authorization.md)，DDL 見 [docs/sql/WPWB_APIC.sql](docs/sql/WPWB_APIC.sql)）。

框架會依下列順序檢查每個請求，Handler 不需要處理權限：

| 順序 | 條件 | 結果 |
|---|---|---|
| 1 | 連線不是來自 `AUTH_TRUSTED_PROXIES`，或沒有 `X-Forwarded-For` | 401「未授權」 |
| 2 | 路由不存在 | 404 |
| 3 | 客戶 IP 在 `WPWB_APIC` 中沒有任何啟用中、且涵蓋這條路由的 scope | 403「無權限存取此 API」 |
| 4 | Method 不允許 | 405 |

- **客戶 IP**：取 `X-Forwarded-For` **最右邊**的位址，也就是 WAF 實際看到的來源。左邊的位址是客戶端自己帶的，可以偽造，所以不採用。
- **scope 格式**：
  - `/api/hr/`（結尾有斜線）：授權整個 `hr` 分類。
  - `/api/hr/department`：只授權這一條路由。
  - 只能用小寫，DDL 的 CHECK 限制會擋掉其他格式。
- **一個 IP 可以有多列**：以 `APIC_SEQ` 區分，每列一個 scope。`APIC_STATUS` 是以列為單位的：設成 `D` 只停用那一列；要停用整個 IP，就把它的每一列都設成 `D`。
- **即時生效**：每個請求都會查一次 `WPWB_APIC`，改完資料表馬上生效，不用重啟 Server。代價是權限表所在的 DB 連不上時，所有請求都會回 500。
- **本機開發**：在本機 `.env` 設 `AUTH_ENABLED=false` 就不檢查權限。此時 log 會寫 WARN，GUI 的 Server 分頁也會用紅字顯示「權限檢查：已關閉」。正式機絕對不可以關閉。
- **在本機模擬 WAF**：設 `AUTH_TRUSTED_PROXIES=127.0.0.1`，然後執行 `curl -H "X-Forwarded-For: 192.0.2.20" http://127.0.0.1:8080/api/...`。請用 `127.0.0.1`，不要用 `localhost`，否則可能會走 IPv6 的 `::1`，結果回 401。

## 新增一支 API

只會動到 `com.eitc.apiserver.api` 底下：一個 record（回應資料）、一個 Repository、一個 Handler，再加 `Routes.java` 一行。單層 CRUD 的範本見 `api/demo/`，多層巢狀 JSON 的範本見 `api/hr/`。

**1. 回應資料**（`api/<分類>/Xxx.java`）：依 API 規格寫一個 `record`。欄位名稱就是 JSON 的欄位名稱。

```java
public record Order(String no, String status, LocalDate orderDate, BigDecimal amount) {
}
```

**2. Repository**（`api/<分類>/XxxRepository.java`）：
- 所有 SQL 都放在這裡，一律用 `PreparedStatement` 與 try-with-resources。
- 每個操作開一條連線。
- 把查詢結果轉成 record 再回傳，Handler 不接觸 `ResultSet`。

```java
public final class OrderRepository {
    private static final String SELECT_BY_NO =
            "SELECT NO, STATUS, ORDER_DATE, AMOUNT FROM ERP.ORDERS WHERE NO = ?";
    private final ConnectionProvider connections;

    public OrderRepository(ConnectionProvider connections) {
        this.connections = connections;
    }

    public Optional<Order> findByNo(String no) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(SELECT_BY_NO)) {
            statement.setString(1, no);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? Optional.of(toOrder(rs)) : Optional.empty();
            }
        }
    }

    private static Order toOrder(ResultSet rs) throws SQLException {
        return new Order(
                rs.getString("NO"),
                rs.getString("STATUS"),
                rs.getObject("ORDER_DATE", LocalDate.class),
                rs.getBigDecimal("AMOUNT"));
    }
}
```

欄位型別的對應方式：

| Oracle | record 欄位型別 | 讀取方式 |
|---|---|---|
| `VARCHAR2` / `CHAR` | `String` | `rs.getString` |
| `NUMBER`（含小數） | `BigDecimal` | `rs.getBigDecimal` |
| `NUMBER`（整數，可能為 NULL） | `Integer` / `Long` | `rs.getObject("X", Integer.class)`。`getInt` 遇到 NULL 會回 0 |
| `DATE` 只要日期 | `LocalDate` | `rs.getObject("X", LocalDate.class)`，輸出 `"2026-12-01"` |
| `DATE` / `TIMESTAMP` 要時間 | `LocalDateTime` | `rs.getObject("X", LocalDateTime.class)`，輸出 `"2026-12-01T08:30:00"` |

不要用 `java.sql.Date`、`java.sql.Timestamp`、`java.util.Date`：Gson 輸出這些型別的格式會隨系統語系改變。

**3. Handler**（`api/<分類>/XxxHandler.java`）：
- 實作 `ApiHandler`，在 `methods()` 宣告允許的 method。
- `handle()` 回傳 `ApiResult.success(...)` 或 `ApiResult.error(...)`。
- 不必自己組 JSON，框架會序列化。

```java
public final class OrderHandler implements ApiHandler {
    private static final Logger LOG = LoggerFactory.getLogger(OrderHandler.class);
    private final OrderRepository repository;

    public OrderHandler(OrderRepository repository) {
        this.repository = repository;
    }

    @Override
    public Set<String> methods() {
        return Set.of("GET");
    }

    @Override
    public ApiResult<?> handle(ApiRequest request) throws SQLException {
        request.ensureOnlyParams("no");
        String no = request.requireParam("no");            // 缺參數 → 自動 400
        LOG.info("query order {}", no);                      // 寫進這條路由的 log 檔
        Optional<Order> order = repository.findByNo(no);
        if (order.isEmpty()) {
            return ApiResult.error(404, "查無此訂單");
        }
        return ApiResult.success(order.get());
    }
}
```

**4. 註冊路由**（`api/Routes.java`）：

```java
routes.add("/api/erp/order", new OrderHandler(new OrderRepository(databases.get("ERP"))));
```

規則：

- 路徑必須是 `/api/{分類}/{服務}`，兩段都只能用小寫英數字。格式不符或重複註冊，Server 會拒絕啟動。
- 用預設連線就寫 `databases.getDefault()`；用其他連線就寫 `databases.get("名稱")`。名稱要先在 `.env` 設定，否則 Server 會拒絕啟動。
- 檔案放在 `com.eitc.apiserver.api.<分類>`，和 URL 一一對應。

## 框架統一處理的事

Handler 只寫業務邏輯，以下都由框架處理：

**參數**：POST、PUT、PATCH 讀 `application/x-www-form-urlencoded` body（上限 8 KiB，其他 Content-Type 回 400）；其他 method 讀 query string。空的或重複的參數名稱回 400。`ApiRequest` 提供：

| 方法 | 用途 |
|---|---|
| `requireParam(name)` | 取值；沒帶就 400（可能是空字串，需要時自行檢查） |
| `optionalParam(name)` | 取得 `Optional<String>` |
| `ensureOnlyParams(names...)` | 帶了清單以外的參數就 400 |
| `method()` / `path()` / `category()` / `service()` / `header(name)` | 請求資訊 |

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
| `ApiResult.error("訊息")` | 400 | `code 1`、訊息、`data null` |
| `ApiResult.error(404, "訊息")` | 指定（400–599） | `code 1`、訊息、`data null` |

> ⚠️ `ApiResult.success("新增成功")` 會被當成 `success(data)`，結果是 `data:"新增成功"`，訊息仍是「操作成功」。只要訊息、不帶資料時，請寫成 `success("新增成功", null)`。

成功一律回 200，POST 新增也是 200。列表直接把 `List` 放進 `data`，不另外附筆數；需要分頁或筆數時，自己定義一個 record（例如 `record OrderPage(List<Order> items, int total)`）放進 `data`。

**HTTP 狀態碼**：

| 狀態碼 | 情境 | message |
|---|---|---|
| 200 | `ApiResult.success(...)` | 預設「操作成功」或自訂 |
| 400 | Handler 丟出 `IllegalArgumentException`，或回傳 `error(msg)`；參數格式錯誤 | 例外訊息會回給呼叫端，請寫成給呼叫端看的句子 |
| 401 | 不是從 WAF 連進來，或沒有 `X-Forwarded-For`（見[權限控制](#權限控制)） | 「未授權」 |
| 403 | 客戶 IP 沒有這條路由的權限 | 「無權限存取此 API」 |
| 404 | 路徑未註冊，或 Handler 回傳 `error(404, msg)` | 「API 不存在」或自訂 |
| 405 | Method 不在 `methods()` 內，附 `Allow` header | 「不支援此 HTTP 方法，可用：…」 |
| 409 | Oracle unique constraint 違反（ORA-00001）；需要自訂訊息時 Handler 可以自行 catch | 「資料已存在」 |
| 500 | 其他所有例外，包括序列化失敗 | 只回「伺服器錯誤」；細節（SQL、stack trace）只寫進 log |

## Log

`LOG_*` 設定在 `.env`，每次啟動 Server 時套用。

```text
logs/
├── server/server.log            ← 啟動/停止與啟動時的警告、401、404，以及所有 ERROR
└── api/<分類>/<服務>.log         ← 該路由的每筆請求（含 403、405），以及處理期間 Handler/Repository 寫的 log
```

- 每筆請求一行：狀態碼、method、URI、耗時、客戶 IP（`client`）與實際連線來源（`via`，正式環境就是 WAF）、request body（`password`/`token`/`secret` 欄位遮罩）、response body（超過 2000 字截斷）。
- 500 的 stack trace 同時寫進該路由檔與 server.log。
- 每天輪轉，同一天超過 `LOG_MAX_FILE_SIZE` 時再切檔（`service1.2026-12-01.0.log`、`.1.log`…），超過 `LOG_MAX_HISTORY_DAYS` 天自動刪除。`LOG_TOTAL_SIZE_CAP` 是每條路由各自的上限：20 條路由各 200MB，最壞會用到 4GB。
- 在 Handler 或 Repository 寫 log：`private static final Logger LOG = LoggerFactory.getLogger(XxxHandler.class);`，自動寫進當下路由的檔案。處理請求期間寫的每一行 log，執行緒名稱後面都會帶上 `[客戶IP]`。
- GUI「Server」分頁與 CLI console 會同步即時顯示請求紀錄（GUI 最多保留 100,000 字）。

## 專案結構

```text
ApiServer/
├── .env.example                 ← 設定範本
├── lib/                         ← ojdbc8、slf4j-api、logback-core、logback-classic、gson
├── src/
│   ├── logback-apiserver.xml    ← log 設定（值來自 .env，不需修改）
│   └── com/eitc/apiserver/
│       ├── ApiServer.java       ← CLI 入口
│       ├── gui/                 ← Swing：SwingApplication 入口、ServerFrame、SettingsPanel
│       ├── core/                ← 框架：HTTP Server、路由、參數、錯誤對應、JSON 序列化
│       │   ├── auth/            ← 客戶 IP 權限檢查（WPWB_APIC）
│       │   ├── config/          ← .env（含密碼加解密）與 Config.ini
│       │   ├── db/              ← 具名連線
│       │   └── logging/         ← Logback 設定與依路由拆檔
│       └── api/                 ← ★ API 維護者只改這裡
│           ├── Routes.java      ← 所有端點清單
│           ├── demo/            ← 範本：/api/demo/test（CRUD）
│           └── hr/              ← 範本：/api/hr/department（多層巢狀 JSON）
├── docs/adr/                    ← 設計決定
├── docs/sql/                    ← 框架用到的資料表 DDL（WPWB_APIC）
└── GLOSSARY.md                  ← 用語
```

`core` 與 `gui` 是框架，新增 API 不需要修改。

### 範本 API：`/api/demo/test`

對 `WPS1.API_TEST`（`NAME VARCHAR2(10 BYTE)`，視為唯一鍵）做 CRUD，使用 `DEFAULT` 連線：

| Method | 參數 | 功能 |
|---|---|---|
| GET | 無 | 查詢全部 |
| GET | `?name=BEN` | 依 NAME 查詢 |
| POST | body `name=BEN` | 新增（重複 → 409） |
| PUT | body `oldName=BEN&newName=TOM` | 修改 |
| DELETE | `?name=TOM` | 刪除 |

回應範例：GET 全部回 `{"code":0,"message":"操作成功","data":[{"name":"BEN"}]}`；POST 回 `{"code":0,"message":"新增成功","data":{"name":"BEN"}}`；查無資料回 404 `{"code":1,"message":"查無資料","data":null}`。

NAME 以資料庫字元集的**位元組數**檢查（中文可能一字 2–3 bytes），超過 10 bytes 回 400。

### 範本 API：`/api/hr/department`

唯讀，使用 `HR` 連線，資料來自 `DEMO_DEPT`、`DEMO_EMP`、`DEMO_EMP_SKILL`、`DEMO_EMP_CERT` 四張表。回應的結構是部門 → 員工 → 技能／證照，共三層巢狀。

| Method | 參數 | 功能 |
|---|---|---|
| GET | 無 | 全部部門，`data` 是陣列 |
| GET | `?deptNo=D01` | 單一部門，`data` 是物件；查無資料回 404 |

撰寫巢狀回應的重點（見 `api/hr/Department.java` 與 `DepartmentRepository.java`）：

- 一個 JSON 物件對應一個 record。只有這支 API 用到的部分，寫成 nested record（例如 `Department.Employee`）。
- `List<...>` 欄位輸出為 JSON 陣列，資料來自子表。record 欄位輸出為 JSON 物件，可以來自同一列（`location`、`contact`）或 JOIN（`manager`）。
- record 建立後不能修改，所以要由下往上組裝：
  1. 每張表各查一次，全部在同一條連線內完成。
  2. 子表的資料依父鍵分組成 `Map`。
  3. 先建立技能和證照，再建立員工，最後建立部門。
- 不要用一句 JOIN 把四張表接在一起，技能和證照會交叉相乘，產生重複列。
- 沒有子資料時用 `List.of()`，輸出為 `[]`，不要給 `null`。

## 開發環境

- 用 Eclipse / STS 開啟。`.classpath` 已列出 `lib/` 的所有 jar；新增第三方 jar 時要放進 `lib/` **並**加進 Build Path。
- 編譯目標 Java 17（Eclipse 專案設定）；原始碼為 UTF-8。
- 從 GitLab 拉下專案時沒有 `.env`。第一次執行 GUI 會跳出提醒並切到「設定」分頁，請填入自己的連線資訊，並**取消勾選權限檢查**（本機沒有 WAF）後存檔。
- 沒有自動化測試。改動後請在 Eclipse 執行 GUI，或用 CLI 啟動後打 `/api/demo/test` 確認。
