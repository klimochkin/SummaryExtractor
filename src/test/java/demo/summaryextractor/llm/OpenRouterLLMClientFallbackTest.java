package demo.summaryextractor.llm;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import demo.summaryextractor.common.LLMException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = {
        "spring.autoconfigure.exclude=" +
                "org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration," +
                "org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration," +
                "org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration",
        "llm.api.models[0]=model-1",
        "llm.api.models[1]=model-2",
        "llm.api.authorization=test-key",
        "llm.api.system-msg=You are a test assistant.",
        "llm.api.supports-files=false",
        "llm.api.primary-max-attempts=3",
        "llm.api.primary-retry-delay-ms=0"
})
class OpenRouterLLMClientFallbackTest {

    @RegisterExtension
    static WireMockExtension wireMock = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort())
            .build();

    @DynamicPropertySource
    static void overrideEndpoint(DynamicPropertyRegistry registry) {
        registry.add("llm.api.endpoint", () -> wireMock.baseUrl() + "/v1/chat/completions");
    }

    @Autowired
    private OpenRouterLLMClient client;

    private static final String SUCCESS_BODY = """
            {
              "choices": [
                {
                  "message": {
                    "content": "Успешное саммари."
                  }
                }
              ]
            }
            """;

    @Test
    void shouldFallbackToSecondModelAfterAllRetriesExhaustedOn401() {
        wireMock.stubFor(post(urlEqualTo("/v1/chat/completions"))
                .withRequestBody(containing("\"model-1\""))
                .willReturn(aResponse().withStatus(401).withHeader("Content-Type", "application/json")
                        .withBody("{\"error\": \"Unauthorized\"}")));

        wireMock.stubFor(post(urlEqualTo("/v1/chat/completions"))
                .withRequestBody(containing("\"model-2\""))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withBody(SUCCESS_BODY)));

        String summary = client.generateSummary("Some document text.");

        assertThat(summary).isEqualTo("Успешное саммари.");
        // первая модель должна быть вызвана 3 раза (primaryMaxAttempts=3)
        wireMock.verify(3, postRequestedFor(urlEqualTo("/v1/chat/completions"))
                .withRequestBody(containing("\"model-1\"")));
        wireMock.verify(1, postRequestedFor(urlEqualTo("/v1/chat/completions"))
                .withRequestBody(containing("\"model-2\"")));
    }

    @Test
    void shouldFallbackToSecondModelAfterAllRetriesExhaustedOn503() {
        wireMock.stubFor(post(urlEqualTo("/v1/chat/completions"))
                .withRequestBody(containing("\"model-1\""))
                .willReturn(aResponse().withStatus(503).withHeader("Content-Type", "application/json")
                        .withBody("{\"error\": \"Service Unavailable\"}")));

        wireMock.stubFor(post(urlEqualTo("/v1/chat/completions"))
                .withRequestBody(containing("\"model-2\""))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withBody(SUCCESS_BODY)));

        String summary = client.generateSummary("Some document text.");

        assertThat(summary).isEqualTo("Успешное саммари.");
        wireMock.verify(3, postRequestedFor(urlEqualTo("/v1/chat/completions"))
                .withRequestBody(containing("\"model-1\"")));
        wireMock.verify(1, postRequestedFor(urlEqualTo("/v1/chat/completions"))
                .withRequestBody(containing("\"model-2\"")));
    }

    @Test
    void shouldNotRetryOrFallbackOn400() {
        wireMock.stubFor(post(urlEqualTo("/v1/chat/completions"))
                .withRequestBody(containing("\"model-1\""))
                .willReturn(aResponse().withStatus(400).withHeader("Content-Type", "application/json")
                        .withBody("{\"error\": \"Bad Request\"}")));

        assertThatThrownBy(() -> client.generateSummary("Some document text."))
                .isInstanceOf(LLMException.class)
                .hasMessageContaining("400");

        // при 400 ни повторов, ни переключения не должно быть
        wireMock.verify(1, postRequestedFor(urlEqualTo("/v1/chat/completions"))
                .withRequestBody(containing("\"model-1\"")));
        wireMock.verify(0, postRequestedFor(urlEqualTo("/v1/chat/completions"))
                .withRequestBody(containing("\"model-2\"")));
    }

    @Test
    void shouldThrowAfterAllModelsAndRetriesFail() {
        wireMock.stubFor(post(urlEqualTo("/v1/chat/completions"))
                .withRequestBody(containing("\"model-1\""))
                .willReturn(aResponse().withStatus(503).withHeader("Content-Type", "application/json")
                        .withBody("{\"error\": \"Service Unavailable\"}")));

        wireMock.stubFor(post(urlEqualTo("/v1/chat/completions"))
                .withRequestBody(containing("\"model-2\""))
                .willReturn(aResponse().withStatus(503).withHeader("Content-Type", "application/json")
                        .withBody("{\"error\": \"Service Unavailable\"}")));

        assertThatThrownBy(() -> client.generateSummary("Some document text."))
                .isInstanceOf(LLMException.class)
                .hasMessageContaining("503");

        // первая модель — 3 попытки, вторая — 1 попытка
        wireMock.verify(3, postRequestedFor(urlEqualTo("/v1/chat/completions"))
                .withRequestBody(containing("\"model-1\"")));
        wireMock.verify(1, postRequestedFor(urlEqualTo("/v1/chat/completions"))
                .withRequestBody(containing("\"model-2\"")));
    }

    @Test
    void shouldSucceedOnRetryOfPrimaryModel() {
        wireMock.stubFor(post(urlEqualTo("/v1/chat/completions"))
                .withRequestBody(containing("\"model-1\""))
                .inScenario("retry-success")
                .whenScenarioStateIs(Scenario.STARTED)
                .willReturn(aResponse().withStatus(503).withHeader("Content-Type", "application/json")
                        .withBody("{\"error\": \"Service Unavailable\"}"))
                .willSetStateTo("attempt2"));

        wireMock.stubFor(post(urlEqualTo("/v1/chat/completions"))
                .withRequestBody(containing("\"model-1\""))
                .inScenario("retry-success")
                .whenScenarioStateIs("attempt2")
                .willReturn(aResponse().withStatus(503).withHeader("Content-Type", "application/json")
                        .withBody("{\"error\": \"Service Unavailable\"}"))
                .willSetStateTo("attempt3"));

        wireMock.stubFor(post(urlEqualTo("/v1/chat/completions"))
                .withRequestBody(containing("\"model-1\""))
                .inScenario("retry-success")
                .whenScenarioStateIs("attempt3")
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withBody(SUCCESS_BODY)));

        String summary = client.generateSummary("Some document text.");

        assertThat(summary).isEqualTo("Успешное саммари.");
        // модель-1 вызвана 3 раза, до модели-2 не доходим
        wireMock.verify(3, postRequestedFor(urlEqualTo("/v1/chat/completions"))
                .withRequestBody(containing("\"model-1\"")));
        wireMock.verify(0, postRequestedFor(urlEqualTo("/v1/chat/completions"))
                .withRequestBody(containing("\"model-2\"")));
    }
}