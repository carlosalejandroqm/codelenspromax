package com.codelens.analysis.engine.spi;

import com.codelens.analysis.engine.AnalysisCollector;
import com.codelens.analysis.engine.model.ProjectContext;

/**
 * Etapa de revision que corre despues de todos los analizadores y antes de
 * calcular las notas. A diferencia de un {@link ProjectAnalyzer}, ve los
 * hallazgos ya producidos y puede corregirlos (confirmar, descartar) ademas de
 * anadir nuevos. La revision con IA es la implementacion principal.
 */
public interface FindingReviewer {

    String id();

    void review(ProjectContext context, AnalysisCollector collector);
}
