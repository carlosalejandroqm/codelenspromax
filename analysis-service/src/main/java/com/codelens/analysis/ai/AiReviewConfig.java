package com.codelens.analysis.ai;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.codelens.analysis.config.AiReviewProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.context.annotation.*;
import org.springframework.core.type.AnnotatedTypeMetadata;

import java.time.Duration;

/**
 * Registra la revision con Claude solo cuando hay clave de API. Sin ella no se
 * crea ningun bean y el motor sigue funcionando unicamente con reglas.
 */
@Configuration
@EnableConfigurationProperties(AiReviewProperties.class)
public class AiReviewConfig {

    private static final Logger log = LoggerFactory.getLogger(AiReviewConfig.class);

    public AiReviewConfig(AiReviewProperties properties) {
        if (properties.isActive()) {
            log.info("Revision de codigo con IA activa: modelo {}, esfuerzo {}, hasta {} archivos por analisis",
                    properties.getModel(), properties.getEffort(), properties.getMaxFiles());
        } else {
            log.info("Revision de codigo con IA desactivada (define ANTHROPIC_API_KEY para activarla)");
        }
    }

    @Bean
    @Conditional(Active.class)
    AnthropicClient anthropicClient(AiReviewProperties properties) {
        AnthropicOkHttpClient.Builder builder = AnthropicOkHttpClient.builder()
                .apiKey(properties.getApiKey())
                // Ninguna peticion puede durar mas que el presupuesto de la revision completa.
                .timeout(Duration.ofSeconds(properties.getTimeBudgetSeconds()))
                .maxRetries(2);
        if (properties.getBaseUrl() != null && !properties.getBaseUrl().isBlank()) {
            log.info("Revision IA usando la URL base {}", properties.getBaseUrl());
            builder.baseUrl(properties.getBaseUrl());
        }
        return builder.build();
    }

    @Bean
    @Conditional(Active.class)
    CodeReviewClient codeReviewClient(AnthropicClient client, AiReviewProperties properties) {
        return new ClaudeCodeReviewClient(client, properties);
    }

    @Bean
    @Conditional(Active.class)
    ClaudeCodeReviewer claudeCodeReviewer(CodeReviewClient client, AiReviewProperties properties) {
        return new ClaudeCodeReviewer(client, properties);
    }

    /** Activa cuando enabled=true y la clave no esta vacia (la misma regla que {@link AiReviewProperties#isActive()}). */
    static class Active implements Condition {
        @Override
        public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
            return Binder.get(context.getEnvironment())
                    .bind("codelens.analysis.ai", AiReviewProperties.class)
                    .map(AiReviewProperties::isActive)
                    .orElse(false);
        }
    }
}
