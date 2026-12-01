# 依 X-Forwarded-For 的客戶 IP 授權，權限表每個請求即時查詢

外部請求都會先經過公司的 WAF。WAF 驗證 API key 後，反向代理到本 Server，並用 `X-Forwarded-For` 帶上客戶的真實 IP。本 Server 依客戶 IP 查資料表 `WPWB_APIC`，決定該客戶能呼叫哪些路由。這項檢查由框架統一處理，Handler 完全不知道權限的存在。

識別客戶的方式，以及表結構（單表、一個 IP 用多列表示多個 scope），都由使用者決定。

## 安全前提

`X-Forwarded-For` 是一般的 header，任何人都能自己帶。所以必須同時做到兩件事：

1. **只服務 WAF 連進來的請求**：比對 TCP 連線的來源，是否在 `AUTH_TRUSTED_PROXIES` 清單內。正式機的防火牆也應該只開放 WAF 連入。
2. **取最右邊的位址**：WAF 不論是覆寫還是附加 `X-Forwarded-For`，最右邊的位址都是 WAF 實際看到的來源。左邊的位址是客戶端自己帶的，不能信任。這個做法的前提是 WAF 前面沒有其他 proxy。

## Considered Options

- **WAF 注入 `X-Client-Id` header，應用層依 client id 授權**：使用者確認過，WAF 只會帶 `X-Forwarded-For`，所以不採用。
- **啟動時載入權限表，之後定期重新讀取**：比較快，而且 DB 暫時斷線也不影響。但使用者選擇每個請求都即時查詢，讓權限修改立刻生效。
- **scope 逗號分隔在同一欄 / 拆兩張表**：使用者選擇單表，用 `(APIC_IP, APIC_SEQ)` 當主鍵，每列一個 scope。

## Consequences

- 每個請求都會多開一條 DB 連線、多執行一次查詢。權限表所在的 DB 掛了，所有 API 都回 500。
- scope 只有兩種格式：`/api/<分類>/`（結尾有斜線，代表整個分類）與 `/api/<分類>/<服務>`（單一路由），由 DDL 的 CHECK 限制把關。這樣 `/api/hr` 就不會誤中 `/api/hr2/...`。
- 檢查順序：401（不是從 WAF 來，或沒有客戶 IP）→ 404 → 403 → 405。不是從 WAF 來的請求，連哪些路由存在都探測不到。
- 本機開發沒有 WAF，用 `AUTH_ENABLED=false` 關閉檢查。關閉時 log 會寫 WARN，GUI 也會顯示紅字，避免正式機誤關。
- 授權的依據是 IP，所以同一個 IP 背後的所有使用者（例如經過 NAT 的整間公司），權限都相同。
