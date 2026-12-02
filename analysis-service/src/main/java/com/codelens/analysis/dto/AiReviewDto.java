package com.codelens.analysis.dto;

import com.codelens.analysis.model.AiReview;

import java.util.List;

/**
 * Como intervino la IA en un analisis. Es null en el {@link AnalysisDto} cuando
 * el analisis se hizo solo con reglas.
 *
 * @param scoreBefore notas que habria tenido el analisis solo con reglas
 */
public record AiReviewDto(
        String model,
        int filesSelected,
        int filesReviewed,
        int filesFailed,
        int filesTimedOut,
        int judged,
        int confirmed,
        int dismissed,
        int unsure,
        int added,
        long inputTokens,
        long outputTokens,
        long durationMillis,
        List<String> reviewedFiles,
        String note,
        ScoreBefore scoreBefore
) {

    public record ScoreBefore(Double overallScore, Double securityScore, Double healthScore, String grade) {
    }

    public static AiReviewDto from(AiReview r) {
        if (r == null || r.getModel() == null) {
            return null;
        }
        ScoreBefore before = r.getStaticOverallScore() == null ? null
                : new ScoreBefore(r.getStaticOverallScore(), r.getStaticSecurityScore(),
                r.getStaticHealthScore(), r.getStaticGrade());
        return new AiReviewDto(r.getModel(), r.getFilesSelected(), r.getFilesReviewed(), r.getFilesFailed(),
                r.getFilesTimedOut(), r.getJudged(), r.getConfirmed(), r.getDismissed(), r.getUnsure(),
                r.getAdded(), r.getInputTokens(), r.getOutputTokens(), r.getDurationMillis(),
                r.reviewedFileList(), r.getNote(), before);
    }
}
