package com.eitc.apiserver.core.logging;

import java.net.URL;

import org.slf4j.LoggerFactory;

import com.eitc.apiserver.core.config.LogSettings;

import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.joran.JoranConfigurator;
import ch.qos.logback.core.joran.spi.JoranException;
import ch.qos.logback.core.status.Status;
import ch.qos.logback.core.status.StatusUtil;

/**
 * (Re)configures Logback from {@code .env} settings using the bundled
 * {@code logback-apiserver.xml}. Called on every server start.
 */
public final class LogConfigurator {

    private static final String CONFIG_RESOURCE = "/logback-apiserver.xml";

    private LogConfigurator() {
    }

    public static synchronized void apply(LogSettings settings) {
        URL config = LogConfigurator.class.getResource(CONFIG_RESOURCE);
        if (config == null) {
            throw new IllegalStateException("找不到 log 設定檔 " + CONFIG_RESOURCE
                    + "（應打包在 jar 內）");
        }

        LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
        context.reset();
        // Forward slashes: Logback treats '\' in file-name patterns as an escape.
        context.putProperty("LOG_DIR", settings.directory().toString().replace('\\', '/'));
        context.putProperty("LOG_LEVEL", settings.level());
        context.putProperty("LOG_MAX_FILE_SIZE", settings.maxFileSize());
        context.putProperty("LOG_MAX_HISTORY_DAYS", String.valueOf(settings.maxHistoryDays()));
        context.putProperty("LOG_TOTAL_SIZE_CAP", settings.totalSizeCap());

        long configuredAt = System.currentTimeMillis();
        JoranConfigurator configurator = new JoranConfigurator();
        configurator.setContext(context);
        try {
            configurator.doConfigure(config);
        } catch (JoranException exception) {
            throw new IllegalStateException("無法套用 log 設定：" + exception.getMessage(), exception);
        }

        StatusUtil status = new StatusUtil(context);
        if (status.getHighestLevel(configuredAt) >= Status.ERROR) {
            throw new IllegalStateException("無法套用 log 設定，請檢查 .env 的 LOG_* 設定與 "
                    + settings.directory() + " 是否可寫入");
        }
    }
}
