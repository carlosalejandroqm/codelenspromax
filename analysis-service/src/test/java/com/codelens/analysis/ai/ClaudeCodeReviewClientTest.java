package com.codelens.analysis.ai;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.codelens.analysis.config.AiReviewProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Cliente real del SDK contra un servidor HTTP local que imita la API de
 * Anthropic: comprueba la forma de la peticion y el parseo de la respuesta
 * estructurada sin gastar tokens.
 */
class ClaudeCodeReviewClientTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private HttpServer server;
    private final AtomicReference<JsonNode> requestBody = new AtomicReference<>();
    private final AtomicReference<String> betaHeader = new AtomicReference<>();
    private volatile String cannedResponse;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/messages", exchange -> {
            requestBody.set(JSON.readTree(exchange.getRequestBody()));
            betaHeader.set(exchange.getRequestHeaders().getFirst("anthropic-beta"));
            byte[] bytes = cannedResponse.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void sendsStructuredRequestAndParsesTheReview() throws Exception {
        String review = """
                {"issues":[{"line":7,"kind":"NULL_DEREFERENCE","title":"u puede ser null","explanation":"db.query devuelve null si no existe","severity":"HIGH","confidence":0.85,"cwe":"CWE-476","fix":"Comprueba null antes de usar u"}],
                 "verdicts":[{"id":"S1","verdict":"CONFIRMED","reason":"id sin validar"}]}""";
        cannedResponse = message("end_turn", review);

        ReviewResult reviewResult = client("claude-opus-5-5").review("Archivo: src/A.java");
        assertThat(reviewResult.model()).isEqualTo("claude-opus-5-5");
        assertThat(reviewResult.inputTokens()).isEqualTo(120);
        assertThat(reviewResult.outputTokens()).isEqualTo(80);
        FileReview result = reviewResult.review();

        assertThat(result.issues()).singleElement().satisfies(issue -> {
            assertThat(issue.kind()).isEqualTo(FileReview.IssueKind.NULL_DEREFERENCE);
            assertThat(issue.line()).isEqualTo(7);
            assertThat(issue.severity()).isEqualTo(FileReview.IssueSeverity.HIGH);
        });
        assertThat(result.verdicts()).singleElement()
                .extracting(FileReview.Verdict::verdict).isEqualTo(FileReview.VerdictKind.CONFIRMED);

        JsonNode body = requestBody.get();
        assertThat(body.path("model").asText()).isEqualTo("claude-opus-5-5");
        assertThat(body.path("system").toString()).contains("revisor de codigo senior");
        assertThat(body.path("output_config").path("effort").asText()).isEqualTo("high");
        assertThat(body.path("output_config").path("format").path("type").asText()).isEqualTo("json_schema");
        assertThat(body.path("output_config").path("format").path("schema").toString())
                .contains("issues", "verdicts", "NULL_DEREFERENCE", "FALSE_POSITIVE");
        assertThat(body.has("thinking")).as("el razonamiento adaptativo es el valor por defecto").isFalse();
        assertThat(body.path("fallbacks").asText()).isEqualTo("default");
        assertThat(betaHeader.get()).contains("server-side-fallback-2026-07-01");
    }

    @Test
    void doesNotAskForFallbackOnModelsThatDoNotSupportIt() {
        cannedResponse = message("end_turn", "{\"issues\":[],\"verdicts\":[]}");

        client("claude-haiku-5-5").review("x");

        assertThat(requestBody.get().has("fallbacks")).isFalse();
        assertThat(betaHeader.get()).isNull();
    }

    @Test
    void aRefusalIsReportedInsteadOfParsed() {
        cannedResponse = message("refusal", "");

        assertThatThrownBy(() -> client("claude-opus-5-5").review("x"))
                .isInstanceOf(AiReviewException.class)
                .hasMessageContaining("rechazo");
    }

    @Test
    void aTruncatedAnswerIsReportedInsteadOfParsed() {
        cannedResponse = message("max_tokens", "{\"issues\":[");

        assertThatThrownBy(() -> client("claude-opus-5-5").review("x"))
                .isInstanceOf(AiReviewException.class)
                .hasMessageContaining("max-tokens");
    }

    private ClaudeCodeReviewClient client(String model) {
        AiReviewProperties props = new AiReviewProperties();
        props.setModel(model);
        props.setApiKey("test-key");
        AnthropicClient sdk = AnthropicOkHttpClient.builder()
                .apiKey("test-key")
                .baseUrl("http://127.0.0.1:" + server.getAddress().getPort())
                .maxRetries(0)
                .build();
        return new ClaudeCodeReviewClient(sdk, props);
    }

    private static String message(String stopReason, String text) {
        try {
            String content = text.isEmpty() ? "[]"
                    : "[{\"type\":\"text\",\"text\":" + JSON.writeValueAsString(text) + "}]";
            return """
                    {"id":"msg_test","type":"message","role":"assistant","model":"claude-opus-5-5",
                     "content":%s,"stop_reason":"%s","stop_sequence":null,
                     "usage":{"input_tokens":120,"output_tokens":80}}""".formatted(content, stopReason);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
