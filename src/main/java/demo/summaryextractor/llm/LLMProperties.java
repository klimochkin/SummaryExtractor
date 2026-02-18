package demo.summaryextractor.llm;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "llm.api")
public class LLMProperties {

    private String endpoint;
    private String authorization;
    private String model;
    private String systemMsg;
    private boolean supportsFiles;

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
}