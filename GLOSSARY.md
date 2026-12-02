# API Server

提供外部客戶經由 WAF 呼叫的 HTTP API，背後連線 Oracle。框架負責共通行為，API 維護者只撰寫各端點的業務邏輯。

## 端點

**路由**：
一個對外的 API 位址，固定為 `/api/{分類}/v{版本}/{服務}`，對應一個 Handler。
_Avoid_: 端點路徑、URL、API 名稱

**分類**：
路由的第一段，代表一群客戶，對應一個入口（例如 `kuanmao` 是關貿、`weixingquan` 是衛星犬）。一個程序只開放它被指定的分類。不代表業務領域。
_Avoid_: 客戶分類、模組、群組、系統、業務領域

**版本**：
路由的第二段（例如 `v1`），在同一分類內區分不相容的介面。只有破壞性變更才升版，新舊版本可以並存。
_Avoid_: API 版號、revision

**服務**：
路由的最後一段，代表分類下的一項功能（例如 `container`）。
_Avoid_: 功能、動作

**入口**：
WAF 為一群客戶開放的對外位址，有自己的 IP 白名單與 API Key，並轉送到一個專屬的 Port。一個入口對應一個分類、一個程序。
_Avoid_: 通道、閘道、Port

**程序**：
同一份 jar 在一個部署資料夾裡執行的一個實體，讀自己的 .env，只開放它的分類。
_Avoid_: 實例、Instance、節點

**Handler**：
處理單一路由請求的業務邏輯，決定接受哪些 method 並回傳結果。
_Avoid_: Controller、Servlet

**回應**：
Handler 回傳給呼叫端的統一格式，包含業務碼（成功或失敗）、訊息與資料。
_Avoid_: Response body、回傳值、Result

**回應資料**：
回應中業務資料的部分，依 API 規格定義其欄位。
_Avoid_: POJO、DTO、VO

**Repository**：
存放某個 Handler 所需 SQL 的地方，是唯一直接存取資料庫的程式。
_Avoid_: DAO、Mapper

**框架**：
Handler 與 Repository 以外的所有程式（HTTP Server、設定、log、GUI），API 維護者不需要修改。
_Avoid_: 核心、底層、基礎建設

## 設定與連線

**DB 設定檔**：
DBA 維護的 Config.ini，記錄各資料庫的 IP、PORT、SID，本專案只讀不寫。
_Avoid_: Config 檔、連線檔

**段落**：
DB 設定檔中以 `[名稱]` 開頭的一組資料庫資訊；段落名稱不一定等於 SID。
_Avoid_: Section 名稱、DB 名稱、SID

**連線**：
本專案使用的一組資料庫身分：一個段落加上一組帳號密碼，以連線名稱識別。
_Avoid_: Datasource、DB 帳號

**連線名稱**：
連線的識別字（大寫英數字），`DEFAULT` 是每個部署都必須有的預設連線。
_Avoid_: 連線代號、DB 別名

**.env**：
部署資料夾中由系統維護者管理的設定檔，存放連線帳密、Port 與 log 設定。
_Avoid_: 設定檔（易與 DB 設定檔混淆）、環境變數

## 網路

**WAF**：
位於客戶與本 Server 之間的公司防火牆兼反向代理，負責入口的 IP 白名單與 API Key，並以 `X-Forwarded-For` 轉發客戶的真實 IP。
_Avoid_: Proxy、閘道

**客戶 IP**：
WAF 看到的客戶來源位址，只用來記錄在 log，不做授權。
_Avoid_: Client IP、來源 IP（易與 WAF 的位址混淆）

## Log

**路由 log**：
單一路由專屬的 log 檔，記錄該路由的每筆請求與處理期間的訊息。
_Avoid_: API log、存取紀錄

**Server log**：
不屬於任何路由的 log 檔，記錄啟動、停止、找不到的路由與所有錯誤。
_Avoid_: 系統 log、主 log
