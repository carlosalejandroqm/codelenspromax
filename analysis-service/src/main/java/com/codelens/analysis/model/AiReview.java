package com.codelens.analysis.model;

import com.codelens.analysis.engine.model.QualityScore;
import com.codelens.analysis.engine.model.ReviewSummary;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.util.Arrays;
import java.util.List;

/**
 * Lo que hizo la revision con IA en un analisis. Va embebido en {@link Analysis}
 * con todas las columnas anulables: si el analisis se hizo sin IA, todas quedan
 * en null e Hibernate devuelve el objeto como null.
 *
 * Los tipos son envoltorios (Integer, Long...) para que las columnas nuevas se
 * puedan agregar a una base existente sin valor por defecto.
 */
@Embeddable
public class AiReview {

    @Column(name = "ai_model", length = 128)
    private String model;
    @Column(name = "ai_files_selected")
    private Integer filesSelected;
    @Column(name = "ai_files_reviewed")
    private Integer filesReviewed;
    @Column(name = "ai_files_failed")
    private Integer filesFailed;
    @Column(name = "ai_files_timed_out")
    private Integer filesTimedOut;
    @Column(name = "ai_judged")
    private Integer judged;
    @Column(name = "ai_confirmed")
    private Integer confirmed;
    @Column(name = "ai_dismissed")
    private Integer dismissed;
    @Column(name = "ai_unsure")
    private Integer unsure;
    @Column(name = "ai_added")
    private Integer added;
    @Column(name = "ai_input_tokens")
    private Long inputTokens;
    @Column(name = "ai_output_tokens")
    private Long outputTokens;
    @Column(name = "ai_duration_millis")
    private Long durationMillis;
    /** Rutas revisadas separadas por salto de linea (evita otra coleccion EAGER en Analysis). */
    @Column(name = "ai_reviewed_files", length = 16000)
    private String reviewedFiles;
    @Column(name = "ai_note", length = 1000)
    private String note;
    /** Notas que habria tenido el analisis solo con reglas, para medir el efecto de la IA. */
    @Column(name = "ai_static_overall")
    private Double staticOverallScore;
    @Column(name = "ai_static_security")
    private Double staticSecurityScore;
    @Column(name = "ai_static_health")
    private Double staticHealthScore;
    @Column(name = "ai_static_grade", length = 2)
    private String staticGrade;

    protected AiReview() {
    }

    public static AiReview from(ReviewSummary summary, QualityScore staticScore) {
        AiReview r = new AiReview();
        r.model = truncate(summary.model(), 128);
        r.filesSelected = summary.filesSelected();
        r.filesReviewed = summary.filesReviewed();
        r.filesFailed = summary.filesFailed();
        r.filesTimedOut = summary.filesTimedOut();
        r.judged = summary.judged();
        r.confirmed = summary.confirmed();
        r.dismissed = summary.dismissed();
        r.unsure = summary.unsure();
        r.added = summary.added();
        r.inputTokens = summary.inputTokens();
        r.outputTokens = summary.outputTokens();
        r.durationMillis = summary.durationMillis();
        r.reviewedFiles = truncate(String.join("\n", summary.reviewedFiles()), 16000);
        r.note = truncate(summary.note(), 1000);
        if (staticScore != null) {
            r.staticOverallScore = staticScore.overallScore();
            r.staticSecurityScore = staticScore.securityScore();
            r.staticHealthScore = staticScore.healthScore();
            r.staticGrade = staticScore.grade();
        }
        return r;
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max - 3) + "...";
    }

    public List<String> reviewedFileList() {
        return reviewedFiles == null || reviewedFiles.isBlank() ? List.of() : Arrays.asList(reviewedFiles.split("\n"));
    }

    public String getModel() { return model; }
    public int getFilesSelected() { return orZero(filesSelected); }
    public int getFilesReviewed() { return orZero(filesReviewed); }
    public int getFilesFailed() { return orZero(filesFailed); }
    public int getFilesTimedOut() { return orZero(filesTimedOut); }
    public int getJudged() { return orZero(judged); }
    public int getConfirmed() { return orZero(confirmed); }
    public int getDismissed() { return orZero(dismissed); }
    public int getUnsure() { return orZero(unsure); }
    public int getAdded() { return orZero(added); }
    public long getInputTokens() { return inputTokens == null ? 0 : inputTokens; }
    public long getOutputTokens() { return outputTokens == null ? 0 : outputTokens; }
    public long getDurationMillis() { return durationMillis == null ? 0 : durationMillis; }
    public String getNote() { return note; }
    public Double getStaticOverallScore() { return staticOverallScore; }
    public Double getStaticSecurityScore() { return staticSecurityScore; }
    public Double getStaticHealthScore() { return staticHealthScore; }
    public String getStaticGrade() { return staticGrade; }

    private static int orZero(Integer value) {
        return value == null ? 0 : value;
    }
}
