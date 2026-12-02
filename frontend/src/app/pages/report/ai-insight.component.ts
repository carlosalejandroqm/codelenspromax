import { DecimalPipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { AiReview, AiVerdict, Analysis, Finding } from '../../core/models/analysis.model';
import { AI_KIND_LABEL, compactNumber, displayTitle, locationOf } from '../../shared/ai';
import { DumbbellComponent, DumbbellRow } from '../../shared/charts/dumbbell.component';
import { SegmentedBarComponent, VizPart } from '../../shared/charts/segmented-bar.component';
import { StackedBarsComponent, VizRow, VizSeries } from '../../shared/charts/stacked-bars.component';
import { SeverityBadgeComponent } from '../../shared/severity-badge.component';
import { SEVERITY_META, SEVERITY_SINGULAR } from '../../shared/severity';
import { StatTileComponent } from '../../shared/stat-tile.component';

/**
 * Seccion "Como intervino la IA": explica, con los datos del propio analisis,
 * que hizo Claude despues de las reglas estaticas. Cubre tres casos: analisis
 * sin IA, IA que no pudo revisar nada (y por que) y revision completa.
 */
@Component({
  selector: 'cl-ai-insight',
  standalone: true,
  imports: [DecimalPipe, DumbbellComponent, SegmentedBarComponent, SeverityBadgeComponent, StackedBarsComponent, StatTileComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './ai-insight.component.html',
  styleUrl: './ai-insight.component.scss',
})
export class AiInsightComponent {
  readonly analysis = input.required<Analysis>();
  readonly findings = input.required<Finding[]>();

  /** Pide a la pagina que filtre la tabla de hallazgos por este veredicto. */
  readonly showFindings = output<AiVerdict>();

  readonly ai = computed<AiReview | null>(() => this.analysis().ai);

  readonly added = computed(() => this.byVerdict('ADDED'));
  readonly confirmed = computed(() => this.byVerdict('CONFIRMED'));
  readonly dismissed = computed(() => this.byVerdict('DISMISSED'));

  /** Hallazgos que produjeron las reglas (todo lo que no agrego la IA). */
  readonly staticTotal = computed(() => this.findings().filter((f) => f.aiVerdict !== 'ADDED').length);

  readonly verdictParts = computed<VizPart[]>(() => {
    const confirmed = this.confirmed().length;
    const dismissed = this.dismissed().length;
    return [
      { key: 'confirmed', label: 'Confirmados por la IA', value: confirmed, color: 'var(--cat-1)' },
      { key: 'dismissed', label: 'Descartados (falsos positivos)', value: dismissed, color: 'var(--cat-2)' },
      { key: 'untouched', label: 'Sin cambios', value: Math.max(0, this.staticTotal() - confirmed - dismissed), color: 'var(--cat-other)' },
    ];
  });

  readonly scoreRows = computed<DumbbellRow[]>(() => {
    const a = this.analysis();
    const before = a.ai?.scoreBefore;
    if (!before) {
      return [];
    }
    return [
      { key: 'overall', label: 'Global', before: before.overallScore, after: a.overallScore },
      { key: 'security', label: 'Seguridad', before: before.securityScore, after: a.securityScore },
      { key: 'health', label: 'Salud', before: before.healthScore, after: a.healthScore },
    ];
  });

  readonly kindSeries: VizSeries[] = [{ key: 'count', label: 'Errores', color: 'var(--cat-1)' }];

  readonly kindRows = computed<VizRow[]>(() => {
    const counts = new Map<string, number>();
    for (const f of this.added()) {
      counts.set(f.ruleId, (counts.get(f.ruleId) ?? 0) + 1);
    }
    return [...counts.entries()]
      .sort((a, b) => b[1] - a[1])
      .map(([rule, count]) => ({ key: rule, label: AI_KIND_LABEL[rule] ?? rule, values: { count } }));
  });

  readonly topAdded = computed(() => this.bySeverity(this.added(), (f) => f.severity).slice(0, 6));
  readonly topDismissed = computed(() =>
    this.bySeverity(this.dismissed(), (f) => f.originalSeverity ?? f.severity).slice(0, 6),
  );

  readonly tokens = computed(() => compactNumber((this.ai()?.inputTokens ?? 0) + (this.ai()?.outputTokens ?? 0)));

  /** Resumen en lenguaje natural, armado solo con cifras del analisis. */
  readonly narrative = computed(() => {
    const ai = this.ai();
    if (!ai) {
      return '';
    }
    const parts = [
      `Claude reviso ${ai.filesReviewed} de ${ai.filesSelected} archivo(s), elegidos por concentrar los hallazgos mas graves.`,
    ];
    if (ai.judged > 0) {
      const unsure = ai.unsure > 0 ? ` y dejo ${ai.unsure} sin decidir` : '';
      parts.push(
        `Juzgo ${ai.judged} hallazgo(s) de las reglas: confirmo ${ai.confirmed} y descarto ${ai.dismissed} como falsos positivos${unsure}.`,
      );
    }
    parts.push(
      ai.added > 0
        ? `Ademas encontro ${ai.added} error(es) nuevo(s) que las reglas no pueden ver.`
        : 'No encontro errores adicionales a los de las reglas.',
    );
    const before = ai.scoreBefore;
    if (before) {
      const after = this.analysis().overallScore;
      parts.push(
        Math.abs(after - before.overallScore) < 0.05
          ? `La nota global no cambio (${after.toFixed(1)}).`
          : `Con esto la nota global paso de ${before.overallScore.toFixed(1)} (${before.grade}) a ${after.toFixed(1)} (${this.analysis().grade}).`,
      );
    }
    return parts.join(' ');
  });

  readonly displayTitle = displayTitle;
  readonly locationOf = locationOf;

  severityLabel(finding: Finding): string {
    return SEVERITY_SINGULAR[finding.originalSeverity ?? finding.severity];
  }

  private byVerdict(verdict: AiVerdict): Finding[] {
    return this.findings().filter((f) => f.aiVerdict === verdict);
  }

  private bySeverity(list: Finding[], severityOf: (f: Finding) => Finding['severity']): Finding[] {
    return [...list].sort(
      (a, b) => SEVERITY_META[severityOf(b)].rank - SEVERITY_META[severityOf(a)].rank || b.confidence - a.confidence,
    );
  }
}
