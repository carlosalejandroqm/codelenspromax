import { ChangeDetectionStrategy, Component, ElementRef, computed, inject, input, signal } from '@angular/core';

/** Una serie del grafico (p. ej. una severidad). El color es un token CSS. */
export interface VizSeries {
  key: string;
  label: string;
  color: string;
}

/** Una fila: una barra horizontal partida por series. */
export interface VizRow {
  key: string;
  label: string;
  /** Texto secundario bajo la etiqueta (p. ej. la carpeta de un archivo). */
  sublabel?: string;
  values: Record<string, number>;
}

interface PreparedRow {
  row: VizRow;
  total: number;
  ratio: number;
  segments: { series: VizSeries; value: number }[];
}

/**
 * Barras horizontales apiladas: una fila por categoria (o archivo), segmentos
 * por serie (p. ej. severidad) y el total al final de la barra.
 *
 * Sigue las reglas de marcas del sistema: barras de 14 px (<= 24), extremo de
 * datos redondeado y base recta, 2 px de superficie entre segmentos, total
 * etiquetado en la punta y sin numeros dentro de los segmentos (los da el
 * tooltip y la tabla). Con una sola serie no hay leyenda: el titulo la nombra.
 */
@Component({
  selector: 'cl-stacked-bars',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="viz" (pointerleave)="hide()">
      @if (prepared().length === 0) {
        <p class="viz-empty">{{ emptyText() }}</p>
      } @else {
        @if (series().length > 1) {
          <ul class="viz-legend" [attr.aria-label]="'Leyenda: ' + caption()">
            @for (s of series(); track s.key) {
              <li class="viz-legend__item"><span class="viz-legend__swatch" [style.background]="s.color"></span>{{ s.label }}</li>
            }
          </ul>
        }

        <div class="sb" role="list" [attr.aria-label]="caption()">
          @for (p of prepared(); track p.row.key; let i = $index) {
            <div
              class="sb__row"
              role="listitem"
              tabindex="0"
              [class.sb__row--active]="hover()?.index === i"
              [style.--label-width]="labelWidth()"
              [attr.aria-label]="describe(p)"
              (pointermove)="showAt(i, $event)"
              (focus)="showFocus(i, $event)"
              (blur)="hide()"
            >
              <span class="sb__label">
                <span class="sb__name" [title]="p.row.label">{{ p.row.label }}</span>
                @if (p.row.sublabel) { <span class="sb__sub" [title]="p.row.sublabel">{{ p.row.sublabel }}</span> }
              </span>
              <span class="sb__plot">
                <span class="sb__bar" [style.width]="'calc((100% - 3.2rem) * ' + p.ratio + ')'">
                  @for (seg of p.segments; track seg.series.key) {
                    <span class="sb__seg" [style.flex-grow]="seg.value" [style.background]="seg.series.color"></span>
                  }
                </span>
                <span class="sb__total">{{ p.total }}</span>
              </span>
            </div>
          }
        </div>

        @if (hover(); as h) {
          @if (prepared()[h.index]; as p) {
            <div class="viz-tip" [class.viz-tip--left]="h.left" [style.left.px]="h.x" [style.top.px]="h.y" aria-hidden="true">
              <p class="viz-tip__title">{{ p.row.label }}</p>
              @for (seg of p.segments; track seg.series.key) {
                <div class="viz-tip__row">
                  <span class="viz-tip__key" [style.background]="seg.series.color"></span>
                  <span class="viz-tip__value">{{ seg.value }}</span>
                  <span class="viz-tip__label">{{ seg.series.label }}</span>
                </div>
              }
              @if (series().length > 1) {
                <div class="viz-tip__row viz-tip__row--total">
                  <span class="viz-tip__value">{{ p.total }}</span>
                  <span class="viz-tip__label">{{ unit() }} en total</span>
                </div>
              }
            </div>
          }
        }

        <details class="viz-table">
          <summary>Ver como tabla</summary>
          <table>
            <caption class="visually-hidden">{{ caption() }}</caption>
            <thead>
              <tr>
                <th scope="col">{{ rowHeader() }}</th>
                @for (s of series(); track s.key) { <th scope="col">{{ s.label }}</th> }
                @if (series().length > 1) { <th scope="col">Total</th> }
              </tr>
            </thead>
            <tbody>
              @for (p of prepared(); track p.row.key) {
                <tr>
                  <td>{{ p.row.sublabel ? p.row.sublabel + '/' : '' }}{{ p.row.label }}</td>
                  @for (s of series(); track s.key) { <td>{{ p.row.values[s.key] || 0 }}</td> }
                  @if (series().length > 1) { <td>{{ p.total }}</td> }
                </tr>
              }
            </tbody>
          </table>
        </details>
      }
    </div>
  `,
  styles: `
    :host { display: block; }
    .sb { display: flex; flex-direction: column; gap: 0.15rem; }
    .sb__row {
      display: grid;
      grid-template-columns: var(--label-width, 9rem) 1fr;
      align-items: center;
      gap: 0.75rem;
      padding: 0.3rem 0.4rem;
      margin: 0 -0.4rem;
      border-radius: var(--radius-sm);
      outline: none;
    }
    .sb__row--active, .sb__row:focus-visible { background: var(--surface-2); }
    .sb__row:focus-visible { box-shadow: 0 0 0 2px var(--accent); }
    .sb__label { display: flex; flex-direction: column; min-width: 0; line-height: 1.25; }
    .sb__name, .sb__sub { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
    .sb__name { font-size: 0.85rem; color: var(--text-primary); }
    .sb__sub { font-size: 0.72rem; color: var(--text-muted); font-family: var(--font-mono); }
    .sb__plot { display: flex; align-items: center; gap: 0.5rem; min-width: 0; }
    .sb__bar {
      display: flex;
      gap: 2px;
      height: 14px;
      min-width: 4px;
      border-radius: 0 4px 4px 0;
      overflow: hidden;
    }
    .sb__seg { flex-basis: 0; min-width: 3px; }
    .sb__row--active .sb__seg { filter: brightness(1.08); }
    .sb__total {
      font-size: 0.8rem;
      font-weight: 600;
      color: var(--text-secondary);
      font-variant-numeric: tabular-nums;
    }
  `,
})
export class StackedBarsComponent {
  private readonly host = inject(ElementRef<HTMLElement>);

  readonly series = input.required<VizSeries[]>();
  readonly rows = input.required<VizRow[]>();
  /** Nombre del grafico para lectores de pantalla y la tabla. */
  readonly caption = input.required<string>();
  readonly rowHeader = input('Elemento');
  readonly unit = input('hallazgos');
  readonly labelWidth = input('9rem');
  readonly emptyText = input('Sin datos para mostrar.');

  readonly hover = signal<{ index: number; x: number; y: number; left: boolean } | null>(null);

  readonly prepared = computed<PreparedRow[]>(() => {
    const series = this.series();
    const rows = this.rows()
      .map((row) => {
        const segments = series
          .map((s) => ({ series: s, value: row.values[s.key] ?? 0 }))
          .filter((seg) => seg.value > 0);
        return { row, segments, total: segments.reduce((sum, seg) => sum + seg.value, 0) };
      })
      .filter((r) => r.total > 0);
    const peak = Math.max(1, ...rows.map((r) => r.total));
    return rows.map((r) => ({ ...r, ratio: r.total / peak }));
  });

  describe(p: PreparedRow): string {
    const parts = p.segments.map((seg) => `${seg.value} ${seg.series.label.toLowerCase()}`).join(', ');
    return `${p.row.label}: ${p.total} ${this.unit()}${parts ? ' (' + parts + ')' : ''}`;
  }

  showAt(index: number, event: PointerEvent): void {
    const box = (this.host.nativeElement as HTMLElement).getBoundingClientRect();
    this.place(index, event.clientX - box.left, event.clientY - box.top, box.width);
  }

  showFocus(index: number, event: FocusEvent): void {
    const box = (this.host.nativeElement as HTMLElement).getBoundingClientRect();
    const row = (event.target as HTMLElement).getBoundingClientRect();
    this.place(index, row.left - box.left + row.width * 0.6, row.top - box.top + row.height / 2, box.width);
  }

  hide(): void {
    this.hover.set(null);
  }

  /** En la mitad derecha el tooltip se abre hacia la izquierda para no salirse. */
  private place(index: number, x: number, y: number, width: number): void {
    this.hover.set({ index, x, y, left: x > width / 2 });
  }
}
