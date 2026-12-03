# 純 JDK，不用建置工具

本專案刻意只用 JDK 內建的 HTTP Server，第三方 jar 手動放進 `lib/`（目前有 ojdbc8、slf4j-api、logback-core、logback-classic、gson、commons-fileupload2-core、commons-io），在 Eclipse 匯出成單一 runnable jar 部署。這樣部署只需要一個 jar 加上 `.env`，接手的人也不必學 Maven、Gradle 或 Spring。

## Consequences

- 新增第三方 jar 時要從 Maven Central 下載（核對 SHA-1）放進 `lib/`，**並**加進 Eclipse 的 `.classpath`，否則匯出的 jar 不會包含它。
- 第三方套件只在自己寫的成本明顯高於多一個依賴時才引入。目前的例外有三個：Logback（依路由拆檔、輪轉和自動清理）、Gson（回應改為 record 序列化，見 [ADR 0005](0005-api-result-envelope-with-gson.md)），以及 Commons FileUpload 2 與它依賴的 Commons IO（解析 multipart/form-data，見 [ADR 0011](0011-request-body-form-json-multipart.md)）。
