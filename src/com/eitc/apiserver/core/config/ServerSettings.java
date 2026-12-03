package com.eitc.apiserver.core.config;

/**
 * Validated request-handling settings from {@code .env}.
 *
 * @param threadPoolSize    request threads ({@code SERVER_THREAD_POOL_SIZE})
 * @param maxFormBytes      form body limit ({@code REQUEST_MAX_FORM_SIZE})
 * @param maxJsonBytes      JSON body limit ({@code REQUEST_MAX_JSON_SIZE})
 * @param maxMultipartBytes whole multipart request limit ({@code REQUEST_MAX_MULTIPART_SIZE})
 */
public record ServerSettings(int threadPoolSize, int maxFormBytes, int maxJsonBytes,
        int maxMultipartBytes) {
}
