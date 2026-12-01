-- =====================================================================
-- WPWB_APIC：客戶 IP 授權表（框架用，見 README「權限控制」與 ADR 0007）
-- 建在 AUTH_CONNECTION 指定的連線帳號下（預設 DEFAULT 連線，目前為 EITCWEB）。
-- 以 SQL 直接維護；每個請求即時查詢，改完立即生效。
-- =====================================================================

CREATE TABLE WPWB_APIC (
    APIC_IP         VARCHAR2(50)      NOT NULL,   -- 客戶 IP（WAF 帶的 X-Forwarded-For 最右邊的值）
    APIC_SEQ        NUMBER(3)         NOT NULL,   -- 同一 IP 的第幾筆授權
    APIC_NAME       NVARCHAR2(100)    NOT NULL,
    APIC_SCOPE      VARCHAR2(200)     NOT NULL,   -- /api/hr/（整個分類）或 /api/hr/department（單一路由）
    APIC_STATUS     CHAR(1)           DEFAULT 'A' NOT NULL,  -- A=啟用、D=停用（以列為單位）
    APIC_CREATED_AT VARCHAR2(19 BYTE) DEFAULT TO_CHAR(SYSDATE, 'YYYY/MM/DD HH24:MI:SS'),
    APIC_UPDATED_AT VARCHAR2(19 BYTE),            -- yyyy/mm/dd hh24:mi:ss
    CONSTRAINT PK_WPWB_APIC PRIMARY KEY (APIC_IP, APIC_SEQ),
    CONSTRAINT UK_WPWB_APIC_SCOPE UNIQUE (APIC_IP, APIC_SCOPE),
    CONSTRAINT CK_WPWB_APIC_STATUS CHECK (APIC_STATUS IN ('A','D')),
    CONSTRAINT CK_WPWB_APIC_SCOPE CHECK (
        REGEXP_LIKE(APIC_SCOPE, '^/api/[a-z0-9]+/([a-z0-9]+)?$', 'c'))
);

-- ---------------------------------------------------------------------
-- 範例資料（192.0.2.x 為文件保留 IP，僅供測試；正式環境請改成客戶實際 IP）
-- ---------------------------------------------------------------------
-- 192.0.2.10 ERP：整個 hr 分類 + demo 單一路由
INSERT INTO WPWB_APIC (APIC_IP, APIC_SEQ, APIC_NAME, APIC_SCOPE) VALUES ('192.0.2.10', 1, N'ERP 系統', '/api/hr/');
INSERT INTO WPWB_APIC (APIC_IP, APIC_SEQ, APIC_NAME, APIC_SCOPE) VALUES ('192.0.2.10', 2, N'ERP 系統', '/api/demo/test');
-- 192.0.2.20 簽核系統：只能用 /api/hr/department
INSERT INTO WPWB_APIC (APIC_IP, APIC_SEQ, APIC_NAME, APIC_SCOPE) VALUES ('192.0.2.20', 1, N'簽核系統', '/api/hr/department');
-- 192.0.2.30 報表系統：整個 demo 分類；hr 那列已停用
INSERT INTO WPWB_APIC (APIC_IP, APIC_SEQ, APIC_NAME, APIC_SCOPE) VALUES ('192.0.2.30', 1, N'報表系統', '/api/demo/');
INSERT INTO WPWB_APIC (APIC_IP, APIC_SEQ, APIC_NAME, APIC_SCOPE, APIC_STATUS, APIC_UPDATED_AT)
    VALUES ('192.0.2.30', 2, N'報表系統', '/api/hr/', 'D', '2026/12/01 10:00:00');
-- 192.0.2.40 舊入口網站：整個 IP 已停用
INSERT INTO WPWB_APIC (APIC_IP, APIC_SEQ, APIC_NAME, APIC_SCOPE, APIC_STATUS, APIC_UPDATED_AT)
    VALUES ('192.0.2.40', 1, N'舊入口網站', '/api/hr/', 'D', '2026/11/15 09:30:00');
COMMIT;

-- DROP TABLE WPWB_APIC;
