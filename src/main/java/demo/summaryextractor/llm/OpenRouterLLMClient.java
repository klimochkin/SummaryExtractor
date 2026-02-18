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
        log.info("LLM-запрос: endpoint={}, model={}, длина текста={} символов",
                properties.getEndpoint(), properties.getModel(), documentText.length());

        Map<String, Object> requestBody = Map.of(
                "model", properties.getModel(),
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
                        throw new LLMException(
                                "LLM API returned status: " + res.getStatusCode().value());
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
}