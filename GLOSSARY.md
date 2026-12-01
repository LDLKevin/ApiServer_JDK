# API Server

提供內部系統呼叫的 HTTP API，背後連線 Oracle。框架負責共通行為，API 維護者只撰寫各端點的業務邏輯。

## 端點

**路由**：
一個對外的 API 位址，固定為 `/api/{分類}/{服務}`，對應一個 Handler。
_Avoid_: 端點路徑、URL、API 名稱

**分類**：
路由的第一段，代表業務領域（例如 `ca`、`erp`），也決定程式所在的套件與 log 子目錄。
_Avoid_: 模組、群組、系統

**服務**：
路由的第二段，代表分類下的一項功能（例如 `service1`）。
_Avoid_: 功能、動作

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

## 權限

**客戶**：
呼叫本專案 API 的外部系統，以它經過 WAF 時的來源 IP 識別。
_Avoid_: Client、使用者、呼叫端帳號

**WAF**：
位於客戶與本 Server 之間的公司防火牆兼反向代理，負責驗證 API key，並轉發客戶的真實 IP。
_Avoid_: Proxy、閘道

**授權範圍**：
客戶可以呼叫的路由，可以是整個分類，也可以是單一路由。
_Avoid_: 權限、Scope、角色

## Log

**路由 log**：
單一路由專屬的 log 檔，記錄該路由的每筆請求與處理期間的訊息。
_Avoid_: API log、存取紀錄

**Server log**：
不屬於任何路由的 log 檔，記錄啟動、停止、找不到的路由與所有錯誤。
_Avoid_: 系統 log、主 log
