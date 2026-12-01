# 純 JDK，不用建置工具與 JSON 套件

本專案刻意只用 JDK 內建的 HTTP Server，第三方 jar 手動放進 `lib/`（目前只有 ojdbc8、slf4j-api、logback-core、logback-classic），在 Eclipse 匯出成單一 runnable jar 部署。這樣部署只需要一個 jar 加上 `.env`，接手的人也不必學 Maven、Gradle 或 Spring。

## Consequences

- 新增第三方 jar 時要從 Maven Central 下載（核對 SHA-1）放進 `lib/`，**並**加進 Eclipse 的 `.classpath`，否則匯出的 jar 不會包含它。
- JSON 以字串手動組合，動態值一律經過 `JsonUtil.quote()`。目前的回應都很簡單，引入 JSON 套件的好處不足以抵銷多一個依賴。若日後需要解析 JSON request body 或輸出巢狀結構，可以再重新評估這個決定。
- Logback 是唯一的例外。依路由拆檔、輪轉和自動清理，自己寫的成本遠高於引入套件。
