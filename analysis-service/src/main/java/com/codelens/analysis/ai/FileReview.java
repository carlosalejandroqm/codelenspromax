package com.codelens.analysis.ai;

import com.codelens.analysis.engine.model.FindingCategory;
import com.codelens.analysis.engine.model.Severity;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;

import java.util.List;

/**
 * Respuesta de Claude para un archivo. El SDK deriva de estos records el JSON
 * Schema que se manda como salida estructurada, asi que la API garantiza que la
 * respuesta tiene exactamente esta forma y no hay que parsear texto libre.
 */
public record FileReview(
        @JsonPropertyDescription("Errores reales que el analisis estatico NO reporto. Lista vacia si no hay ninguno.")
        List<Issue> issues,
        @JsonPropertyDescription("Un veredicto por cada hallazgo estatico recibido, identificado por su id (S1, S2...).")
        List<Verdict> verdicts
) {

    public FileReview {
        issues = issues == null ? List.of() : issues;
        verdicts = verdicts == null ? List.of() : verdicts;
    }

    public record Issue(
            @JsonPropertyDescription("Numero de linea (1-based) donde se manifiesta el problema.")
            int line,
            IssueKind kind,
            @JsonPropertyDescription("Titulo corto en espanol (maximo 90 caracteres).")
            String title,
            @JsonPropertyDescription("Por que es un problema y en que situacion falla, en espanol, 1 a 3 frases.")
            String explanation,
            IssueSeverity severity,
            @JsonPropertyDescription("Confianza entre 0 y 1 de que el problema es real.")
            double confidence,
            @JsonPropertyDescription("Identificador CWE en formato CWE-123, o cadena vacia si no aplica.")
            String cwe,
            @JsonPropertyDescription("Que cambiar para corregirlo, en espanol, concreto.")
            String fix
    ) {
    }

    public record Verdict(
            @JsonPropertyDescription("Id del hallazgo estatico (S1, S2...).")
            String id,
            VerdictKind verdict,
            @JsonPropertyDescription("Justificacion breve en espanol.")
            String reason
    ) {
    }

    /** Tipo de problema. Cada uno se convierte en una regla AI-* con su categoria. */
    public enum IssueKind {
        INJECTION(FindingCategory.SECURITY),
        BROKEN_ACCESS_CONTROL(FindingCategory.SECURITY),
        MISSING_INPUT_VALIDATION(FindingCategory.SECURITY),
        INSECURE_CRYPTO(FindingCategory.SECURITY),
        SENSITIVE_DATA_EXPOSURE(FindingCategory.SECURITY),
        INSECURE_CONFIGURATION(FindingCategory.CONFIGURATION),
        LOGIC_ERROR(FindingCategory.MAINTAINABILITY),
        NULL_DEREFERENCE(FindingCategory.MAINTAINABILITY),
        RESOURCE_LEAK(FindingCategory.MAINTAINABILITY),
        CONCURRENCY(FindingCategory.MAINTAINABILITY),
        ERROR_HANDLING(FindingCategory.MAINTAINABILITY),
        PERFORMANCE(FindingCategory.MAINTAINABILITY),
        OTHER(FindingCategory.MAINTAINABILITY);

        private final FindingCategory category;

        IssueKind(FindingCategory category) {
            this.category = category;
        }

        public FindingCategory category() {
            return category;
        }

        /** Id de regla estable: AI-NULL-DEREFERENCE, AI-INJECTION... */
        public String ruleId() {
            return "AI-" + name().replace('_', '-');
        }
    }

    public enum IssueSeverity {
        CRITICAL(Severity.CRITICAL),
        HIGH(Severity.HIGH),
        MEDIUM(Severity.MEDIUM),
        LOW(Severity.LOW);

        private final Severity severity;

        IssueSeverity(Severity severity) {
            this.severity = severity;
        }

        public Severity severity() {
            return severity;
        }
    }

    public enum VerdictKind {
        /** El problema es real en este contexto. */
        CONFIRMED,
        /** No es un problema (literal constante, codigo de ejemplo, ya validado...). */
        FALSE_POSITIVE,
        /** El archivo solo no basta para decidir. */
        UNSURE
    }
}
