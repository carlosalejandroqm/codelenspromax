package com.codelens.analysis.ai;

import com.codelens.analysis.config.AiReviewProperties;
import com.codelens.analysis.engine.AnalysisCollector;
import com.codelens.analysis.engine.model.*;
import com.codelens.analysis.ai.FileReview.*;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/** Seleccion y fusion de la revision con IA, con un cliente simulado (sin red). */
class ClaudeCodeReviewerTest {

    private static final String PATH = "src/UserRepository.java";
    private static final List<String> SOURCE = List.of(
            "class UserRepository {",                                        // 1
            "  // repositorio de usuarios",                                   // 2
            "  String key = \"VALOR-FALSO-solo-para-pruebas-0000\";",          // 3
            "  User find(String id) {",                                       // 4
            "    String sql = \"SELECT * FROM users WHERE id = \" + id;",     // 5
            "    User u = db.query(sql);",                                    // 6
            "    return u.normalize();",                                      // 7
            "    // TODO cachear",                                            // 8
            "  }",                                                            // 9
            "}");                                                             // 10

    @Test
    void confirmsDismissesAndAddsOnlyCredibleIssues() {
        AnalysisUnit unit = unit(PATH, "java", SOURCE, false);
        AnalysisCollector collector = new AnalysisCollector(20);
        collector.add(finding("SECRET-STRIPE", FindingCategory.SECRET, Severity.CRITICAL, 3));
        collector.add(finding("SQLI-CONCAT", FindingCategory.SECURITY, Severity.HIGH, 5));
        collector.add(finding("DEBT-TODO", FindingCategory.TECHNICAL_DEBT, Severity.LOW, 8));

        AtomicReference<String> sent = new AtomicReference<>();
        FileReview answer = new FileReview(
                List.of(
                        issue(7, IssueKind.NULL_DEREFERENCE, Severity.HIGH, 0.85),   // valido
                        issue(99, IssueKind.LOGIC_ERROR, Severity.HIGH, 0.9),        // linea inventada
                        issue(4, IssueKind.LOGIC_ERROR, Severity.MEDIUM, 0.1),       // especulativo
                        issue(5, IssueKind.INJECTION, Severity.HIGH, 0.9)),          // repite el estatico
                List.of(
                        new Verdict("S1", VerdictKind.CONFIRMED, "id llega del controlador sin validar"),
                        new Verdict("s2", VerdictKind.FALSE_POSITIVE, "es una nota, no un defecto"),
                        new Verdict("S9", VerdictKind.CONFIRMED, "id inexistente")));

        ReviewSummary summary = reviewer(message -> { sent.set(message); return answer; }, 15)
                .review(new ProjectContext("demo", List.of(unit)), collector);

        // El secreto no sale del servicio y los hallazgos juzgables van numerados por linea.
        assertThat(sent.get())
                .doesNotContain("VALOR-FALSO")
                .contains(ReviewPrompts.REDACTED_LINE)
                .contains("[S1] linea 5 | SQLI-CONCAT")
                .contains("[S2] linea 8 | DEBT-TODO")
                .doesNotContain("SECRET-STRIPE")
                .contains(" 7 |     return u.normalize();");

        List<RawFinding> findings = collector.findings();
        assertThat(findings).hasSize(4);

        RawFinding sqli = byRule(findings, "SQLI-CONCAT");
        assertThat(sqli.confidence()).isEqualTo(ClaudeCodeReviewer.CONFIRMED_CONFIDENCE);
        assertThat(sqli.aiVerdict()).isEqualTo(AiVerdict.CONFIRMED);
        assertThat(sqli.aiNote()).isEqualTo("id llega del controlador sin validar");

        RawFinding todo = byRule(findings, "DEBT-TODO");
        assertThat(todo.severity()).isEqualTo(Severity.INFO);
        assertThat(todo.confidence()).isEqualTo(ClaudeCodeReviewer.DISMISSED_CONFIDENCE);
        assertThat(todo.title()).startsWith("(Descartado por IA)");
        assertThat(todo.aiVerdict()).isEqualTo(AiVerdict.DISMISSED);
        assertThat(todo.originalSeverity()).isEqualTo(Severity.LOW);
        assertThat(todo.aiNote()).isEqualTo("es una nota, no un defecto");

        RawFinding bug = byRule(findings, "AI-NULL-DEREFERENCE");
        assertThat(bug.category()).isEqualTo(FindingCategory.MAINTAINABILITY);
        assertThat(bug.severity()).isEqualTo(Severity.HIGH);
        assertThat(bug.lineNumber()).isEqualTo(7);
        assertThat(bug.evidence()).isEqualTo("return u.normalize();");
        assertThat(bug.cwe()).isEqualTo("CWE-476");
        assertThat(bug.filePath()).isEqualTo(PATH);
        assertThat(bug.aiVerdict()).isEqualTo(AiVerdict.ADDED);
        assertThat(byRule(findings, "SECRET-STRIPE").aiVerdict()).isNull();

        // El resumen alimenta la seccion "Como intervino la IA" del reporte.
        assertThat(summary.filesSelected()).isEqualTo(1);
        assertThat(summary.filesReviewed()).isEqualTo(1);
        assertThat(summary.judged()).isEqualTo(2);
        assertThat(summary.confirmed()).isEqualTo(1);
        assertThat(summary.dismissed()).isEqualTo(1);
        assertThat(summary.unsure()).isZero();
        assertThat(summary.added()).isEqualTo(1);
        assertThat(summary.inputTokens()).isEqualTo(100);
        assertThat(summary.outputTokens()).isEqualTo(50);
        assertThat(summary.model()).isEqualTo("stub-model");
        assertThat(summary.reviewedFiles()).containsExactly(PATH);
        assertThat(summary.note()).isNull();

        assertThat(collector.gauges())
                .containsEntry(ClaudeCodeReviewer.GAUGE_FILES_REVIEWED, 1.0)
                .containsEntry(ClaudeCodeReviewer.GAUGE_ISSUES_ADDED, 1.0)
                .containsEntry(ClaudeCodeReviewer.GAUGE_CONFIRMED, 1.0)
                .containsEntry(ClaudeCodeReviewer.GAUGE_DISMISSED, 1.0);
    }

    @Test
    void aFailingCallKeepsTheStaticFindingsUntouched() {
        AnalysisCollector collector = new AnalysisCollector(20);
        RawFinding sqli = finding("SQLI-CONCAT", FindingCategory.SECURITY, Severity.HIGH, 5);
        collector.add(sqli);

        ReviewSummary summary = reviewer(message -> { throw new AiReviewException("rechazado"); }, 15)
                .review(new ProjectContext("demo", List.of(unit(PATH, "java", SOURCE, false))), collector);

        assertThat(collector.findings()).containsExactly(sqli);
        assertThat(collector.gauges()).containsEntry(ClaudeCodeReviewer.GAUGE_FILES_REVIEWED, 0.0);
        assertThat(summary.filesReviewed()).isZero();
        assertThat(summary.filesFailed()).isEqualTo(1);
        assertThat(summary.note()).contains("no se pudieron revisar").contains("rechazado");
    }

    @Test
    void selectsProductionCodeWithSevereFindingsFirstAndSkipsDataFiles() {
        AnalysisUnit readme = unit("README.md", "markdown", lines(400), false);
        AnalysisUnit risky = unit("src/Risky.java", "java", lines(30), false);
        AnalysisUnit big = unit("src/Big.java", "java", lines(300), false);
        AnalysisUnit small = unit("src/Small.java", "java", lines(10), false);
        AnalysisUnit test = unit("src/RiskyTest.java", "java", lines(500), true);

        Map<String, List<RawFinding>> byFile = Map.of(
                "src/Risky.java", List.of(finding("SQLI-CONCAT", FindingCategory.SECURITY, Severity.CRITICAL, 3)),
                "src/RiskyTest.java", List.of(finding("SQLI-CONCAT", FindingCategory.SECURITY, Severity.CRITICAL, 3)));

        List<AnalysisUnit> selected = reviewer(message -> null, 2)
                .select(List.of(readme, small, test, big, risky), byFile);

        assertThat(selected).extracting(AnalysisUnit::path).containsExactly("src/Risky.java", "src/Big.java");
    }

    // ------------------------------------------------------------------ utilidades

    private static ClaudeCodeReviewer reviewer(java.util.function.Function<String, FileReview> fn, int maxFiles) {
        AiReviewProperties props = new AiReviewProperties();
        props.setMaxFiles(maxFiles);
        props.setTimeBudgetSeconds(10);
        CodeReviewClient client = new CodeReviewClient() {
            @Override public ReviewResult review(String userMessage) {
                return new ReviewResult(fn.apply(userMessage), "stub-model", 100, 50);
            }
            @Override public String model() { return "stub"; }
        };
        return new ClaudeCodeReviewer(client, props);
    }

    private static AnalysisUnit unit(String path, String language, List<String> lines, boolean test) {
        LanguageProfile profile = new LanguageProfile(language, language, Set.of(), Set.of(), null, null,
                null, null, null, null, null, null, false);
        return new AnalysisUnit(path, profile, lines, lines, lines, List.of(), test);
    }

    private static List<String> lines(int count) {
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            lines.add("int x" + i + " = " + i + ";");
        }
        return lines;
    }

    private static RawFinding finding(String rule, FindingCategory category, Severity severity, int line) {
        return RawFinding.builder(rule).title(rule).description("desc").category(category)
                .severity(severity).confidence(0.7).filePath(PATH).lineNumber(line).build();
    }

    private static Issue issue(int line, IssueKind kind, Severity severity, double confidence) {
        return new Issue(line, kind, "titulo " + kind, "explicacion", IssueSeverity.valueOf(severity.name()),
                confidence, kind == IssueKind.NULL_DEREFERENCE ? "CWE-476" : "", "corregir");
    }

    private static RawFinding byRule(List<RawFinding> findings, String rule) {
        return findings.stream().filter(f -> f.ruleId().equals(rule)).findFirst().orElseThrow();
    }
}
