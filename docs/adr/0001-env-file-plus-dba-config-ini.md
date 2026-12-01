# 連線資訊拆成 DBA 的 Config.ini 與本專案的 .env

資料庫的 IP、PORT、SID 由 DBA 維護在共用的 `\\eitc-exe1\pgm\JREPORT\Common\Config.ini`，多個系統共用。本專案的 `.env` 只記錄要用哪個**段落**，以及該連線的帳號密碼。DBA 搬移或調整資料庫時，只要更新 Config.ini，本專案下次啟動就會跟著改，不需要逐一修改各系統的設定。

## Considered Options

- **環境變數（原做法）**：雙擊 jar 的 GUI 使用者難以設定，也無法在 GUI 裡檢視或修改，因此放棄。
- **在 `.env` 直接寫完整 JDBC URL**：DBA 異動時要逐台修改，和其他系統的資訊也會不一致，因此放棄。

## Consequences

- 每次啟動 Server 都會重新讀 Config.ini；讀不到（例如網路磁碟斷線）就**拒絕啟動**。刻意不做本機快取備援，以免 DBA 換了 IP 卻悄悄連到舊的資料庫。
- `.env` 填的是段落名稱，不是 SID：兩者不一定相同（例如 `[TEST12C1]` 的 SID 是 `TESTTYN1`）。
- 連線一開始就設計成具名的多組（`DB_<名稱>_*`），讓日後連第二個資料庫時不必改動框架。
- 密碼原本以明文存在 `.env`，後來改為加密，見 [ADR 0006](0006-env-password-encryption.md)。
