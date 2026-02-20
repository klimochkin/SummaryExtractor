package demo.summaryextractor.llm;

import tools.jackson.databind.JsonNode;
import demo.summaryextractor.common.LLMException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

@Component
public class OpenRouterLLMClient implements LLMClient {

    private static final Logger log = LoggerFactory.getLogger(OpenRouterLLMClient.class);

    private final LLMProperties properties;
    private final RestClient restClient;

    public OpenRouterLLMClient(LLMProperties properties) {
        this.properties = properties;
        this.restClient = RestClient.create();
    }

    @Override
    public String generateSummary(String documentText) throws LLMException {
        List<String> models = properties.getEffectiveModels();
        if (models.isEmpty()) {
            throw new LLMException("Нет доступных моделей");
        }
        LLMException lastException = null;

        for (int i = 0; i < models.size(); i++) {
            String model = models.get(i);
            int maxAttempts = (i == 0) ? properties.getPrimaryMaxAttempts() : 1;

            for (int attempt = 1; attempt <= maxAttempts; attempt++) {
                try {
                    log.info("LLM-запрос {}/{}: модель={}, длина текста={} символов",
                            attempt, maxAttempts, model, documentText.length());
                    return callWithModel(model, documentText);
                } catch (LLMException e) {
                    lastException = e;
                    if (!isFallbackEligible(e)) {
                        log.warn("Ошибка не подлежит повтору (модель={}, ошибка={}), прерывание", model, e.getMessage());
                        throw e;
                    }
                    if (attempt < maxAttempts) {
                        log.warn("Попытка {}/{} для модели {} не удалась ({}), повтор через {} мс...",
                                attempt, maxAttempts, model, e.getMessage(), properties.getPrimaryRetryDelayMs());
                        sleep(properties.getPrimaryRetryDelayMs());
                    } else {
                        log.warn("Все {} попыток для модели {} исчерпаны ({}), переключение на следующую...",
                                maxAttempts, model, e.getMessage());
                    }
                }
            }
        }

        throw lastException != null ? lastException : new LLMException("Нет доступных моделей");
    }

    private void sleep(long millis) {
        if (millis <= 0) return;
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("Прерван ожидание между попытками LLM");
        }
    }

    private String callWithModel(String model, String documentText) {
        Map<String, Object> requestBody = Map.of(
                "model", model,
                "messages", List.of(
                        Map.of("role", "system", "content", properties.getSystemMsg()),
                        Map.of("role", "user", "content", documentText)
                ),
                "temperature", 0.7
        );

        JsonNode response;
        try {
            response = restClient.post()
                    .uri(properties.getEndpoint())
                    .header("Authorization", "Bearer " + properties.getAuthorization())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(requestBody)
                    .retrieve()
                    .onStatus(status -> !status.is2xxSuccessful(), (req, res) -> {
                        int code = res.getStatusCode().value();
                        throw new LLMException("LLM API returned status: " + code, code);
                    })
                    .body(JsonNode.class);
        } catch (LLMException e) {
            throw e;
        } catch (Exception e) {
            throw new LLMException("Failed to call LLM API: " + e.getMessage(), e);
        }

        if (response == null) {
            throw new LLMException("Empty response from LLM API");
        }

        log.debug("Сырой ответ от LLM API:\n{}", response.toPrettyString());

        JsonNode content = response.at("/choices/0/message/content");
        if (content.isMissingNode() || content.isNull()) {
            log.error("Неожиданная структура ответа LLM. Полный ответ:\n{}", response.toPrettyString());
            throw new LLMException("Unexpected LLM response structure: " + response);
        }

        String summary = content.asText();
        log.info("LLM вернул саммари: {} символов", summary.length());
        return summary;
    }

    private boolean isFallbackEligible(LLMException e) {
        int code = e.getStatusCode();
        if (code == 400) return false; // Bad Request — ошибка в запросе, переключение бесполезно
        return true;                   // 401, 402, 429, 5xx, таймауты/сетевые ошибки (code=-1), ошибки парсинга
    }
}