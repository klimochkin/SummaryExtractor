package demo.summaryextractor.llm;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;

@Component
@ConfigurationProperties(prefix = "llm.api")
public class LLMProperties {

    private String endpoint;
    private String authorization;
    private String model;
    private List<String> models;
    private String systemMsg;
    private boolean supportsFiles;
    private int primaryMaxAttempts = 3;
    private long primaryRetryDelayMs = 3000;

    public String getEndpoint() {
        return endpoint;
    }

    public void setEndpoint(String endpoint) {
        this.endpoint = endpoint;
    }

    public String getAuthorization() {
        return authorization;
    }

    public void setAuthorization(String authorization) {
        this.authorization = authorization;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public List<String> getModels() {
        return models;
    }

    public void setModels(List<String> models) {
        this.models = models;
    }

    /**
     * Возвращает эффективный список моделей в порядке приоритета.
     * Если задан llm.api.models — использует его; иначе fallback на одиночный llm.api.model.
     */
    public List<String> getEffectiveModels() {
        if (models != null && !models.isEmpty()) {
            return Collections.unmodifiableList(models);
        }
        return model != null ? List.of(model) : List.of();
    }

    public String getSystemMsg() {
        return systemMsg;
    }

    public void setSystemMsg(String systemMsg) {
        this.systemMsg = systemMsg;
    }

    public boolean isSupportsFiles() {
        return supportsFiles;
    }

    public void setSupportsFiles(boolean supportsFiles) {
        this.supportsFiles = supportsFiles;
    }

    public int getPrimaryMaxAttempts() {
        return primaryMaxAttempts;
    }

    public void setPrimaryMaxAttempts(int primaryMaxAttempts) {
        this.primaryMaxAttempts = primaryMaxAttempts;
    }

    public long getPrimaryRetryDelayMs() {
        return primaryRetryDelayMs;
    }

    public void setPrimaryRetryDelayMs(long primaryRetryDelayMs) {
        this.primaryRetryDelayMs = primaryRetryDelayMs;
    }
}