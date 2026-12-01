# API Server

純 JDK 的輕量 API Server：HTTP 用 JDK 內建的 `com.sun.net.httpserver.HttpServer`，Oracle 透過 `ojdbc8` 存取，log 用 SLF4J + Logback。不使用 Spring、Maven 或 JSON 套件（原因見 [ADR 0004](docs/adr/0004-plain-jdk-no-build-tool.md)）。編譯目標 Java 17。

主要透過 Swing GUI 操作，也可用 CLI 啟動。用語定義見 [GLOSSARY.md](GLOSSARY.md)，重大設計決定見 [docs/adr/](docs/adr/)。

## 目錄

- [部署與啟動](#部署與啟動)
- [設定（.env）](#設定env)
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
3. `lib/` 裡的 jar（ojdbc8、slf4j、logback）和 `src/logback-apiserver.xml` 都會一起打包進去。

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
| `DB_<名稱>_USERNAME` / `DB_<名稱>_PASSWORD` | 該連線的帳號密碼 | 必填 |
| `SERVER_PORT` | GUI 的 Port 預設值；CLI 沒帶參數時使用 | `8080` |
| `LOG_DIR` | log 根目錄 | `logs` |
| `LOG_LEVEL` | `TRACE` / `DEBUG` / `INFO` / `WARN` / `ERROR` | `INFO` |
| `LOG_MAX_FILE_SIZE` | 單檔超過此大小就在同一天切新檔 | `10MB` |
| `LOG_MAX_HISTORY_DAYS` | 保留天數 | `30` |
| `LOG_TOTAL_SIZE_CAP` | **每條路由各自**的總容量上限 | `200MB` |

連線規則：

- 連線名稱只能用大寫英數字，至少要有 `DEFAULT`。新增一組 `DB_ERP_SECTION/USERNAME/PASSWORD` 就多一條名為 `ERP` 的連線。
- 段落名稱不一定等於 SID（例如 `[TEST12C1]` 的 SID 是 `TESTTYN1`），`.env` 填的是**段落名稱**。
- JDBC URL 組成 `jdbc:oracle:thin:@IP:PORT:SID`。
- 每次啟動 Server 都會重新讀 `.env` 與 Config.ini；讀不到或缺欄位就拒絕啟動，並說明是哪個檔案、段落或欄位的問題。
- 值的前後空白會被去掉，不支援引號或跳脫；Windows 路徑照原樣填寫。

## 新增一支 API

只會動到 `com.eitc.apiserver.api` 底下：一個 Repository、一個 Handler、`Routes.java` 一行。範本見 `api/demo/`。

**1. Repository**（`api/<分類>/XxxRepository.java`）：所有 SQL 放這裡，一律用 `PreparedStatement` 與 try-with-resources，每個操作開一條連線。

```java
public final class OrderRepository {
    private static final String SELECT_BY_ID = "SELECT NO, STATUS FROM ERP.ORDERS WHERE NO = ?";
    private final ConnectionProvider connections;

    public OrderRepository(ConnectionProvider connections) {
        this.connections = connections;
    }

    public Optional<String> findStatus(String no) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(SELECT_BY_ID)) {
            statement.setString(1, no);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? Optional.of(rs.getString("STATUS")) : Optional.empty();
            }
        }
    }
}
```

**2. Handler**（`api/<分類>/XxxHandler.java`）：實作 `ApiHandler`，`methods()` 宣告允許的 method，`handle()` 回傳 `ApiResult`。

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
    public ApiResult handle(ApiRequest request) throws SQLException {
        request.ensureOnlyParams("no");
        String no = request.requireParam("no");          // 缺參數 → 自動 400
        LOG.info("query order {}", no);                    // 寫進這條路由的 log 檔
        return repository.findStatus(no)
                .map(status -> ApiResult.ok("{\"status\":" + JsonUtil.quote(status) + "}"))
                .orElseGet(() -> ApiResult.notFound("Order Not Found"));
    }
}
```

**3. 註冊路由**（`api/Routes.java`）：

```java
routes.add("/api/erp/order", new OrderHandler(new OrderRepository(databases.get("ERP"))));
```

規則：

- 路徑必須是 `/api/{分類}/{服務}`，兩段都只能用小寫英數字。格式不符或重複註冊，Server 會拒絕啟動。
- 用預設連線就寫 `databases.getDefault()`；用其他連線寫 `databases.get("名稱")`，名稱要先在 `.env` 設定，否則 Server 會拒絕啟動。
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

**回應**：`ApiResult.ok(json)`、`created(json)`、`notFound(msg)`、`badRequest(msg)`、`conflict(msg)`、`error(status, msg)`、`of(status, json)`。JSON 以字串手動組合，動態值一律經過 `JsonUtil.quote()`。回應一律是 `application/json; charset=UTF-8`。

**HTTP 狀態碼**：

| 狀態碼 | 情境 |
|---|---|
| 200 / 201 | Handler 回傳的成功結果 |
| 400 | Handler 丟出 `IllegalArgumentException`，訊息會回給呼叫端（請寫成給呼叫端看的句子）；或參數格式錯誤 |
| 404 | 路徑未註冊（`{"error":"API Not Found"}`），或 Handler 回 `notFound` |
| 405 | Method 不在 `methods()` 內，附 `Allow` header |
| 409 | Oracle unique constraint 違反（ORA-00001），`{"error":"Data already exists"}`；需要自訂訊息時 Handler 可自行 catch |
| 500 | 其他所有例外。回應只有 `{"error":"Internal Server Error"}`，細節（SQL、stack trace）只寫進 log |

## Log

`LOG_*` 設定在 `.env`，每次啟動 Server 時套用。

```text
logs/
├── server/server.log            ← 啟動/停止、404/405、所有 ERROR
└── api/<分類>/<服務>.log         ← 該路由的每筆請求，以及處理期間 Handler/Repository 寫的 log
```

- 每筆請求一行：狀態碼、method、URI、耗時、來源、request body（`password`/`token`/`secret` 欄位遮罩）、response body（超過 2000 字截斷）。
- 500 的 stack trace 同時寫進該路由檔與 server.log。
- 每天輪轉，同一天超過 `LOG_MAX_FILE_SIZE` 時再切檔（`service1.2026-12-01.0.log`、`.1.log`…），超過 `LOG_MAX_HISTORY_DAYS` 天自動刪除。`LOG_TOTAL_SIZE_CAP` 是每條路由各自的上限：20 條路由各 200MB，最壞會用到 4GB。
- 在 Handler 或 Repository 寫 log：`private static final Logger LOG = LoggerFactory.getLogger(XxxHandler.class);`，自動寫進當下路由的檔案。
- GUI「Server」分頁與 CLI console 會同步即時顯示請求紀錄（GUI 最多保留 100,000 字）。

## 專案結構

```text
ApiServer/
├── .env.example                 ← 設定範本
├── lib/                         ← ojdbc8、slf4j-api、logback-core、logback-classic
├── src/
│   ├── logback-apiserver.xml    ← log 設定（值來自 .env，不需修改）
│   └── com/eitc/apiserver/
│       ├── ApiServer.java       ← CLI 入口
│       ├── gui/                 ← Swing：SwingApplication 入口、ServerFrame、SettingsPanel
│       ├── core/                ← 框架：HTTP Server、路由、參數、錯誤對應
│       │   ├── config/          ← .env 與 Config.ini
│       │   ├── db/              ← 具名連線
│       │   └── logging/         ← Logback 設定與依路由拆檔
│       └── api/                 ← ★ API 維護者只改這裡
│           ├── Routes.java      ← 所有端點清單
│           └── demo/            ← 範本：/api/demo/test
├── docs/adr/                    ← 設計決定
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

NAME 以資料庫字元集的**位元組數**檢查（中文可能一字 2–3 bytes），超過 10 bytes 回 400。

## 開發環境

- 用 Eclipse / STS 開啟。`.classpath` 已列出 `lib/` 的所有 jar；新增第三方 jar 時要放進 `lib/` **並**加進 Build Path。
- 編譯目標 Java 17（Eclipse 專案設定）；原始碼為 UTF-8。
- 沒有自動化測試。改動後請在 Eclipse 執行 GUI，或用 CLI 啟動後打 `/api/demo/test` 確認。
