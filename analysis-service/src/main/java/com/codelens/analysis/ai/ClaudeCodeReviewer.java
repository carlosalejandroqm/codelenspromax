package com.codelens.analysis.ai;

import com.codelens.analysis.config.AiReviewProperties;
import com.codelens.analysis.engine.AnalysisCollector;
import com.codelens.analysis.engine.model.AiVerdict;
import com.codelens.analysis.engine.model.AnalysisUnit;
import com.codelens.analysis.engine.model.FindingCategory;
import com.codelens.analysis.engine.model.ProjectContext;
import com.codelens.analysis.engine.model.RawFinding;
import com.codelens.analysis.engine.model.ReviewSummary;
import com.codelens.analysis.engine.model.Severity;
import com.codelens.analysis.engine.spi.FindingReviewer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Revision de codigo con Claude, como etapa posterior al analisis estatico.
 *
 * <ol>
 *   <li>Elige los archivos mas relevantes: primero los que acumulan hallazgos
 *       graves, luego los mas grandes; las pruebas y los archivos de datos al final.</li>
 *   <li>Envia cada archivo numerado junto con sus hallazgos estaticos, en
 *       paralelo y con un presupuesto de tiempo total.</li>
 *   <li>Fusiona la respuesta: los hallazgos confirmados ganan confianza, los
 *       falsos positivos bajan a INFO con confianza minima (asi dejan de restar
 *       nota y de aparecer en el plan de accion) y los errores nuevos entran
 *       como reglas AI-*.</li>
 * </ol>
 *
 * Las lineas donde el analisis estatico vio un posible secreto se omiten antes
 * de enviar el archivo, para no mandar credenciales a un servicio externo.
 */
public class ClaudeCodeReviewer implements FindingReviewer {

    private static final Logger log = LoggerFactory.getLogger(ClaudeCodeReviewer.class);

    public static final String RULE_PREFIX = "AI-";
    public static final String GAUGE_FILES_REVIEWED = "ai.files.reviewed";
    public static final String GAUGE_ISSUES_ADDED = "ai.issues.added";
    public static final String GAUGE_CONFIRMED = "ai.findings.confirmed";
    public static final String GAUGE_DISMISSED = "ai.findings.dismissed";

    /** Por debajo de esto un error de la IA es especulacion y no se reporta. */
    static final double MIN_ISSUE_CONFIDENCE = 0.3;
    static final double CONFIRMED_CONFIDENCE = 0.9;
    static final double DISMISSED_CONFIDENCE = 0.15;

    /** Solo se juzgan hallazgos de reglas por patron, que son las que producen falsos positivos. */
    private static final Set<FindingCategory> JUDGED = EnumSet.of(
            FindingCategory.SECURITY, FindingCategory.CONFIGURATION, FindingCategory.TECHNICAL_DEBT);
    private static final Pattern CWE = Pattern.compile("CWE-\\d{1,5}");

    private final CodeReviewClient client;
    private final AiReviewProperties properties;

    public ClaudeCodeReviewer(CodeReviewClient client, AiReviewProperties properties) {
        this.client = client;
        this.properties = properties;
    }

    @Override
    public String id() {
        return "claude-code-review";
    }

    @Override
    public ReviewSummary review(ProjectContext context, AnalysisCollector collector) {
        long startedAt = System.currentTimeMillis();
        Map<String, List<RawFinding>> byFile = collector.findings().stream()
                .filter(f -> f.filePath() != null)
                .collect(Collectors.groupingBy(RawFinding::filePath));

        List<Job> jobs = select(context.units(), byFile).stream()
                .map(unit -> prepare(context.projectName(), unit, byFile.getOrDefault(unit.path(), List.of())))
                .toList();
        if (jobs.isEmpty()) {
            log.info("Revision IA: ningun archivo apto en '{}'", context.projectName());
            return new ReviewSummary(id(), client.model(), 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
                    System.currentTimeMillis() - startedAt, List.of(),
                    "Ningun archivo era apto para la revision (solo datos, documentacion o archivos demasiado grandes).");
        }

        Stats stats = new Stats();
        for (Outcome outcome : runAll(jobs, stats)) {
            ReviewResult result = outcome.result();
            stats.inputTokens += result.inputTokens();
            stats.outputTokens += result.outputTokens();
            if (result.model() != null && !result.model().isBlank()) {
                stats.models.add(result.model());
            }
            stats.reviewedFiles.add(outcome.job().unit().path());
            stats.judged += outcome.job().staticFindings().size();
            merge(outcome.job(), result.review(), collector, stats);
        }

        collector.putGauge(GAUGE_FILES_REVIEWED, stats.reviewed);
        collector.putGauge(GAUGE_ISSUES_ADDED, stats.added);
        collector.putGauge(GAUGE_CONFIRMED, stats.confirmed);
        collector.putGauge(GAUGE_DISMISSED, stats.dismissed);

        log.info("Revision IA de '{}' con {}: {}/{} archivos revisados ({} fallidos, {} sin tiempo), "
                        + "{} errores nuevos, {} confirmados, {} descartados, en {} ms",
                context.projectName(), client.model(), stats.reviewed, jobs.size(), stats.failed,
                stats.timedOut, stats.added, stats.confirmed, stats.dismissed,
                System.currentTimeMillis() - startedAt);

        String model = stats.models.isEmpty() ? client.model() : String.join(", ", stats.models);
        return new ReviewSummary(id(), model, jobs.size(), stats.reviewed, stats.failed, stats.timedOut,
                stats.judged, stats.confirmed, stats.dismissed, stats.unsure, stats.added,
                stats.inputTokens, stats.outputTokens, System.currentTimeMillis() - startedAt,
                List.copyOf(stats.reviewedFiles), note(stats));
    }

    /** Aviso legible para el reporte cuando parte de la revision no se pudo hacer. */
    private String note(Stats stats) {
        List<String> parts = new ArrayList<>();
        if (stats.failed > 0) {
            parts.add(stats.failed + " archivo(s) no se pudieron revisar: " + String.join("; ", stats.failureReasons));
        }
        if (stats.timedOut > 0) {
            parts.add(stats.timedOut + " archivo(s) no terminaron dentro del limite de "
                    + properties.getTimeBudgetSeconds() + " s");
        }
        return parts.isEmpty() ? null : String.join(". ", parts) + ".";
    }

    // ------------------------------------------------------------------ seleccion

    List<AnalysisUnit> select(List<AnalysisUnit> units, Map<String, List<RawFinding>> byFile) {
        Set<String> skip = properties.getSkipLanguages().stream()
                .map(s -> s.toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());

        List<AnalysisUnit> candidates = new ArrayList<>();
        int tooLarge = 0;
        for (AnalysisUnit unit : units) {
            if (unit.rawLines().isEmpty() || skip.contains(unit.profile().id().toLowerCase(Locale.ROOT))) {
                continue;
            }
            if (charCount(unit) > properties.getMaxFileChars()) {
                tooLarge++;
                continue;
            }
            candidates.add(unit);
        }
        if (tooLarge > 0) {
            log.info("Revision IA: {} archivo(s) superan {} caracteres y no se envian",
                    tooLarge, properties.getMaxFileChars());
        }

        Comparator<AnalysisUnit> relevance = Comparator
                .comparing(AnalysisUnit::testFile)                                   // produccion primero
                .thenComparing(Comparator.comparingInt(
                        (AnalysisUnit u) -> weight(byFile.get(u.path()))).reversed()) // mas hallazgos graves
                .thenComparing(Comparator.comparingInt(AnalysisUnit::lineCount).reversed())
                .thenComparing(AnalysisUnit::path);

        return candidates.stream().sorted(relevance).limit(properties.getMaxFiles()).toList();
    }

    private static int weight(List<RawFinding> findings) {
        if (findings == null) {
            return 0;
        }
        return findings.stream()
                .filter(f -> f.category() != FindingCategory.SECRET)
                .mapToInt(f -> f.severity().getRank())
                .sum();
    }

    private static long charCount(AnalysisUnit unit) {
        long total = 0;
        for (String line : unit.rawLines()) {
            total += line.length() + 1;
        }
        return total;
    }

    // ------------------------------------------------------------------ preparacion

    Job prepare(String projectName, AnalysisUnit unit, List<RawFinding> fileFindings) {
        Set<Integer> redacted = fileFindings.stream()
                .filter(f -> f.category() == FindingCategory.SECRET && f.lineNumber() > 0)
                .map(RawFinding::lineNumber)
                .collect(Collectors.toSet());

        // Los mas graves si hay que recortar, pero numerados en orden de linea para que se lean bien.
        List<RawFinding> judged = fileFindings.stream()
                .filter(f -> JUDGED.contains(f.category()))
                .sorted(Comparator.comparingInt((RawFinding f) -> f.severity().getRank()).reversed()
                        .thenComparingInt(RawFinding::lineNumber))
                .limit(properties.getMaxStaticFindingsPerFile())
                .sorted(Comparator.comparingInt(RawFinding::lineNumber))
                .toList();

        Map<String, RawFinding> byId = new LinkedHashMap<>();
        for (int i = 0; i < judged.size(); i++) {
            byId.put("S" + (i + 1), judged.get(i));
        }

        String message = ReviewPrompts.userMessage(projectName, unit, byId, redacted);
        return new Job(unit, byId, fileFindings, redacted, message);
    }

    // ------------------------------------------------------------------ ejecucion

    private List<Outcome> runAll(List<Job> jobs, Stats stats) {
        int threads = Math.max(1, Math.min(properties.getConcurrency(), jobs.size()));
        AtomicInteger counter = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(threads, runnable -> {
            Thread thread = new Thread(runnable, "ai-review-" + counter.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        });

        List<Callable<Outcome>> tasks = jobs.stream()
                .map(job -> (Callable<Outcome>) () -> new Outcome(job, client.review(job.message())))
                .toList();

        List<Outcome> outcomes = new ArrayList<>();
        try {
            // invokeAll cancela lo que no termine dentro del presupuesto.
            List<Future<Outcome>> futures = pool.invokeAll(tasks, properties.getTimeBudgetSeconds(), TimeUnit.SECONDS);
            for (int i = 0; i < futures.size(); i++) {
                Future<Outcome> future = futures.get(i);
                if (future.isCancelled()) {
                    stats.timedOut++;
                    continue;
                }
                try {
                    outcomes.add(future.get());
                    stats.reviewed++;
                } catch (ExecutionException e) {
                    stats.failed++;
                    String reason = describe(e.getCause());
                    if (stats.failureReasons.size() < 3) {
                        stats.failureReasons.add(reason);
                    }
                    log.warn("Revision IA fallo en {}: {}", jobs.get(i).unit().path(), reason);
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("Revision IA interrumpida; se conservan {} archivos revisados", outcomes.size());
        } finally {
            pool.shutdownNow();
        }
        if (stats.timedOut > 0) {
            log.warn("Revision IA: {} archivo(s) no terminaron en {} s y se descartaron "
                    + "(ajusta codelens.analysis.ai.time-budget-seconds o max-files)",
                    stats.timedOut, properties.getTimeBudgetSeconds());
        }
        return outcomes;
    }

    private static String describe(Throwable cause) {
        if (cause == null) {
            return "error desconocido";
        }
        String name = cause.getClass().getSimpleName();
        if (name.equals("UnauthorizedException") || name.equals("PermissionDeniedException")) {
            return "credenciales rechazadas, revisa ANTHROPIC_API_KEY (" + cause.getMessage() + ")";
        }
        return name + ": " + cause.getMessage();
    }

    // ------------------------------------------------------------------ fusion

    void merge(Job job, FileReview review, AnalysisCollector collector, Stats stats) {
        for (FileReview.Verdict verdict : review.verdicts()) {
            if (verdict == null || verdict.id() == null || verdict.verdict() == null) {
                continue;
            }
            RawFinding original = job.staticFindings().get(verdict.id().trim().toUpperCase(Locale.ROOT));
            if (original == null) {
                continue;
            }
            switch (verdict.verdict()) {
                case CONFIRMED -> {
                    if (collector.revise(original, confirmed(original, verdict.reason()))) {
                        stats.confirmed++;
                    }
                }
                case FALSE_POSITIVE -> {
                    if (collector.revise(original, dismissed(original, verdict.reason()))) {
                        stats.dismissed++;
                    }
                }
                case UNSURE -> stats.unsure++;
            }
        }

        for (FileReview.Issue issue : review.issues()) {
            RawFinding finding = toFinding(issue, job);
            if (finding == null || duplicatesStatic(finding, job.allFindings())) {
                continue;
            }
            if (collector.add(finding)) {
                stats.added++;
            }
        }
    }

    private RawFinding toFinding(FileReview.Issue issue, Job job) {
        if (issue == null || issue.kind() == null || issue.severity() == null
                || issue.title() == null || issue.title().isBlank()) {
            return null;
        }
        AnalysisUnit unit = job.unit();
        // Una linea fuera del archivo indica que el modelo se invento la ubicacion.
        if (issue.line() > unit.lineCount()) {
            return null;
        }
        double confidence = clamp(issue.confidence(), 0.0, 0.95);
        if (confidence < MIN_ISSUE_CONFIDENCE) {
            return null;
        }
        int line = Math.max(0, issue.line());
        String evidence = line > 0 && !job.redactedLines().contains(line) ? unit.evidenceAt(line) : "";
        String cwe = issue.cwe() != null && CWE.matcher(issue.cwe().trim()).matches() ? issue.cwe().trim() : null;

        return RawFinding.builder(issue.kind().ruleId())
                .aiVerdict(AiVerdict.ADDED)
                .title(issue.title().trim())
                .description(Objects.requireNonNullElse(issue.explanation(), "").trim())
                .category(issue.kind().category())
                .severity(issue.severity().severity())
                .confidence(confidence)
                .cwe(cwe)
                .filePath(unit.path())
                .lineNumber(line)
                .evidence(evidence)
                .language(unit.languageName())
                .remediation(blankToNull(issue.fix()))
                .build();
    }

    /** Misma categoria a una linea de distancia de un hallazgo estatico: ya estaba reportado. */
    private static boolean duplicatesStatic(RawFinding candidate, List<RawFinding> existing) {
        if (candidate.lineNumber() <= 0) {
            return false;
        }
        return existing.stream().anyMatch(f -> f.category() == candidate.category()
                && Math.abs(f.lineNumber() - candidate.lineNumber()) <= 1);
    }

    private static RawFinding confirmed(RawFinding original, String reason) {
        return original.toBuilder()
                .confidence(Math.max(original.confidence(), CONFIRMED_CONFIDENCE))
                .aiVerdict(AiVerdict.CONFIRMED)
                .aiNote(blankToNull(reason))
                .build();
    }

    /**
     * Baja a INFO con confianza minima: deja de restar nota y de entrar al plan de
     * accion, pero sigue visible con el motivo y su severidad original.
     */
    private static RawFinding dismissed(RawFinding original, String reason) {
        return original.toBuilder()
                .title("(Descartado por IA) " + original.title())
                .severity(Severity.INFO)
                .confidence(Math.min(original.confidence(), DISMISSED_CONFIDENCE))
                .aiVerdict(AiVerdict.DISMISSED)
                .aiNote(blankToNull(reason))
                .originalSeverity(original.severity())
                .build();
    }

    private static double clamp(double value, double min, double max) {
        return Double.isNaN(value) ? min : Math.max(min, Math.min(max, value));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    // ------------------------------------------------------------------ tipos internos

    /** Un archivo listo para enviar. */
    record Job(AnalysisUnit unit, Map<String, RawFinding> staticFindings, List<RawFinding> allFindings,
               Set<Integer> redactedLines, String message) {
    }

    record Outcome(Job job, ReviewResult result) {
    }

    static final class Stats {
        int reviewed;
        int timedOut;
        int failed;
        int added;
        int confirmed;
        int dismissed;
        int unsure;
        int judged;
        long inputTokens;
        long outputTokens;
        final Set<String> models = new LinkedHashSet<>();
        final List<String> reviewedFiles = new ArrayList<>();
        final List<String> failureReasons = new ArrayList<>();
    }
}
