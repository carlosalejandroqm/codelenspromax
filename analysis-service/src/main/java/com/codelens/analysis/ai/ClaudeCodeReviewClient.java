package com.codelens.analysis.ai;

import com.anthropic.client.AnthropicClient;
import com.anthropic.core.JsonValue;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.StructuredMessage;
import com.anthropic.models.messages.StructuredMessageCreateParams;
import com.anthropic.models.messages.StructuredOutputConfig;
import com.codelens.analysis.config.AiReviewProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Locale;

/**
 * Implementacion de {@link CodeReviewClient} con el SDK oficial de Anthropic.
 *
 * Usa salida estructurada: el esquema de {@link FileReview} viaja en
 * {@code output_config.format}, asi que la respuesta siempre es un JSON valido
 * con esa forma. El razonamiento adaptativo viene activo por defecto en los
 * modelos actuales y se regula con {@code effort}.
 */
public class ClaudeCodeReviewClient implements CodeReviewClient {

    private static final Logger log = LoggerFactory.getLogger(ClaudeCodeReviewClient.class);

    /** Modelos que aceptan el reintento automatico con otro modelo cuando hay un rechazo. */
    private static final List<String> FALLBACK_CAPABLE = List.of(
            "claude-opus-5", "claude-fable-5", "claude-sonnet-5-5");
    private static final String FALLBACK_BETA = "server-side-fallback-2026-07-01";

    private final AnthropicClient client;
    private final AiReviewProperties properties;

    public ClaudeCodeReviewClient(AnthropicClient client, AiReviewProperties properties) {
        this.client = client;
        this.properties = properties;
    }

    @Override
    public ReviewResult review(String userMessage) {
        StructuredMessageCreateParams.Builder<FileReview> builder = MessageCreateParams.builder()
                .model(properties.getModel())
                .maxTokens(properties.getMaxTokens())
                .system(ReviewPrompts.SYSTEM)
                .outputConfig(StructuredOutputConfig.<FileReview>builder()
                        .format(FileReview.class)
                        .effort(OutputConfig.Effort.of(properties.getEffort().toLowerCase(Locale.ROOT)))
                        .build())
                .addUserMessage(userMessage);

        if (properties.isRefusalFallback() && supportsFallback(properties.getModel())) {
            // Revisar codigo con vulnerabilidades puede activar los filtros de ciberseguridad;
            // con "default" la API reintenta en el modelo adecuado en vez de devolver un rechazo.
            builder.putAdditionalHeader("anthropic-beta", FALLBACK_BETA)
                    .putAdditionalBodyProperty("fallbacks", JsonValue.from("default"));
        }

        StructuredMessage<FileReview> response = client.messages().create(builder.build());

        StopReason stop = response.stopReason().orElse(null);
        if (StopReason.REFUSAL.equals(stop)) {
            String category = response.stopDetails()
                    .flatMap(d -> d.category().map(Object::toString))
                    .orElse("sin categoria");
            throw new AiReviewException("Claude rechazo revisar el archivo (" + category + ")");
        }
        if (StopReason.MAX_TOKENS.equals(stop)) {
            throw new AiReviewException("La respuesta se corto al llegar a max-tokens ("
                    + properties.getMaxTokens() + "); sube codelens.analysis.ai.max-tokens");
        }

        log.debug("Revision IA: modelo={} tokens entrada={} salida={}",
                response.model().asString(), response.usage().inputTokens(), response.usage().outputTokens());

        FileReview review = response.content().stream()
                .flatMap(block -> block.text().stream())
                .map(text -> text.text())
                .findFirst()
                .orElseThrow(() -> new AiReviewException("La respuesta no trae contenido"));
        return new ReviewResult(review, response.model().asString(),
                response.usage().inputTokens(), response.usage().outputTokens());
    }

    @Override
    public String model() {
        return properties.getModel();
    }

    private static boolean supportsFallback(String model) {
        return FALLBACK_CAPABLE.stream().anyMatch(model::startsWith);
    }
}
