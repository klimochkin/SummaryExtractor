package demo.summaryextractor.llm;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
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
        "llm.api.model=test-model",
        "llm.api.authorization=test-key",
        "llm.api.system-msg=You are a test assistant.",
        "llm.api.supports-files=false"
})
class OpenRouterLLMClientTest {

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

    @Test
    void shouldReturnSummaryFromLLMResponse() {
        wireMock.stubFor(post(urlEqualTo("/v1/chat/completions"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("""
                                {
                                  "choices": [
                                    {
                                      "message": {
                                        "content": "Это краткое содержание документа."
                                      }
                                    }
                                  ]
                                }
                                """)));

        String summary = client.generateSummary("Some long document text here.");

        assertThat(summary).isEqualTo("Это краткое содержание документа.");
    }

    @Test
    void shouldThrowLLMExceptionOn401() {
        wireMock.stubFor(post(urlEqualTo("/v1/chat/completions"))
                .willReturn(aResponse()
                        .withStatus(401)
                        .withHeader("Content-Type", "application/json")
                        .withBody("""
                                {"error": "Unauthorized"}
                                """)));

        assertThatThrownBy(() -> client.generateSummary("Some text"))
                .isInstanceOf(LLMException.class)
                .hasMessageContaining("401");
    }

    @Test
    void shouldSendCorrectAuthorizationHeader() {
        wireMock.stubFor(post(urlEqualTo("/v1/chat/completions"))
                .withHeader("Authorization", equalTo("Bearer test-key"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("""
                                {
                                  "choices": [
                                    {
                                      "message": {
                                        "content": "Summary result."
                                      }
                                    }
                                  ]
                                }
                                """)));

        String summary = client.generateSummary("Document content");

        assertThat(summary).isEqualTo("Summary result.");
        wireMock.verify(postRequestedFor(urlEqualTo("/v1/chat/completions"))
                .withHeader("Authorization", equalTo("Bearer test-key")));
    }
}