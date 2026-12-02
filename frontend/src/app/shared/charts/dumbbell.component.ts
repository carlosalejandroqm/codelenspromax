import { ChangeDetectionStrategy, Component, ElementRef, computed, inject, input, signal } from '@angular/core';

/** Un elemento medido dos veces (antes y despues). */
export interface DumbbellRow {
  key: string;
  label: string;
  before: number;
  after: number;
}

/**
 * Dumbbell antes -> despues sobre una escala 0..max. Un solo tono en dos
 * pasos: el claro marca "antes" y el oscuro "despues", unidos por una linea.
 * Los puntos llevan un anillo de 2 px del color de la superficie y el valor
 * de cada fila se lee en texto a la derecha (antes -> despues y la diferencia),
 * asi que el color nunca es el unico canal.
 */
@Component({
  selector: 'cl-dumbbell',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="viz" (pointerleave)="hover.set(null)">
      <ul class="viz-legend">
        <li class="viz-legend__item"><span class="viz-legend__dot" style="background: var(--sev-low)"></span>{{ beforeLabel() }}</li>
        <li class="viz-legend__item"><span class="viz-legend__dot" style="background: var(--sev-high)"></span>{{ afterLabel() }}</li>
      </ul>

      <div class="db" role="list" [attr.aria-label]="caption()">
        @for (r of prepared(); track r.key; let i = $index) {
          <div
            class="db__row"
            role="listitem"
            tabindex="0"
            [class.db__row--active]="hover()?.index === i"
            [attr.aria-label]="r.label + ': ' + r.before.toFixed(1) + ' ' + beforeLabel().toLowerCase() + ', ' + r.after.toFixed(1) + ' ' + afterLabel().toLowerCase()"
            (pointermove)="showAt(i, $event)"
            (focus)="showFocus(i, $event)"
            (blur)="hover.set(null)"
          >
            <span class="db__label">{{ r.label }}</span>
            <span class="db__plot">
              @for (t of ticks; track t) { <span class="db__grid" [style.left.%]="t"></span> }
              <span class="db__line" [style.left.%]="r.lo" [style.width.%]="r.hi - r.lo"></span>
              <span class="db__dot db__dot--before" [style.left.%]="r.beforePct"></span>
              <span class="db__dot db__dot--after" [style.left.%]="r.afterPct"></span>
            </span>
            <span class="db__values">
              {{ r.before.toFixed(1) }} → <strong>{{ r.after.toFixed(1) }}</strong>
              <span class="db__delta">{{ r.deltaText }}</span>
            </span>
          </div>
        }
        <div class="db__row db__row--axis" aria-hidden="true">
          <span></span>
          <span class="db__plot db__plot--axis">
            @for (t of ticks; track t) { <span class="db__tick" [style.left.%]="t">{{ (t / 100) * max() }}</span> }
          </span>
          <span></span>
        </div>
      </div>

      @if (hover(); as h) {
        @if (prepared()[h.index]; as r) {
          <div class="viz-tip" [class.viz-tip--left]="h.left" [style.left.px]="h.x" [style.top.px]="h.y" aria-hidden="true">
            <p class="viz-tip__title">{{ r.label }}</p>
            <div class="viz-tip__row"><span class="viz-tip__key" style="background: var(--sev-high)"></span><span class="viz-tip__value">{{ r.after.toFixed(1) }}</span><span class="viz-tip__label">{{ afterLabel() }}</span></div>
            <div class="viz-tip__row"><span class="viz-tip__key" style="background: var(--sev-low)"></span><span class="viz-tip__value">{{ r.before.toFixed(1) }}</span><span class="viz-tip__label">{{ beforeLabel() }}</span></div>
            <div class="viz-tip__row viz-tip__row--total"><span class="viz-tip__value">{{ r.deltaText }}</span><span class="viz-tip__label">diferencia</span></div>
          </div>
        }
      }

      <details class="viz-table">
        <summary>Ver como tabla</summary>
        <table>
          <caption class="visually-hidden">{{ caption() }}</caption>
          <thead><tr><th scope="col">Puntaje</th><th scope="col">{{ beforeLabel() }}</th><th scope="col">{{ afterLabel() }}</th><th scope="col">Diferencia</th></tr></thead>
          <tbody>
            @for (r of prepared(); track r.key) {
              <tr><td>{{ r.label }}</td><td>{{ r.before.toFixed(1) }}</td><td>{{ r.after.toFixed(1) }}</td><td>{{ r.deltaText }}</td></tr>
            }
          </tbody>
        </table>
      </details>
    </div>
  `,
  styles: `
    :host { display: block; }
    .db { display: flex; flex-direction: column; }
    .db__row {
      display: grid;
      grid-template-columns: 6.5rem 1fr 8.5rem;
      align-items: center;
      gap: 0.75rem;
      padding: 0.35rem 0.4rem;
      margin: 0 -0.4rem;
      border-radius: var(--radius-sm);
      outline: none;
    }
    .db__row--active, .db__row:focus-visible { background: var(--surface-2); }
    .db__row:focus-visible { box-shadow: 0 0 0 2px var(--accent); }
    .db__row--axis { padding-top: 0; padding-bottom: 0; }
    .db__label { font-size: 0.85rem; }
    .db__plot { position: relative; height: 22px; }
    .db__plot--axis { height: 1.1rem; }
    .db__grid { position: absolute; top: 0; bottom: 0; width: 1px; background: var(--grid); }
    .db__tick {
      position: absolute;
      transform: translateX(-50%);
      font-size: 0.7rem;
      color: var(--text-muted);
      font-variant-numeric: tabular-nums;
    }
    .db__line {
      position: absolute;
      top: 50%;
      height: 2px;
      margin-top: -1px;
      background: var(--axis);
      border-radius: 2px;
    }
    .db__dot {
      position: absolute;
      top: 50%;
      width: 12px;
      height: 12px;
      margin: -6px 0 0 -6px;
      border-radius: 50%;
      box-shadow: 0 0 0 2px var(--surface-1);
    }
    .db__dot--before { background: var(--sev-low); }
    .db__dot--after { background: var(--sev-high); }
    .db__values {
      font-size: 0.8rem;
      color: var(--text-secondary);
      font-variant-numeric: tabular-nums;
      white-space: nowrap;
    }
    .db__values strong { color: var(--text-primary); }
    .db__delta { margin-left: 0.3rem; color: var(--text-muted); }
  `,
})
export class DumbbellComponent {
  private readonly host = inject(ElementRef<HTMLElement>);

  readonly rows = input.required<DumbbellRow[]>();
  readonly caption = input.required<string>();
  readonly beforeLabel = input('Antes');
  readonly afterLabel = input('Despues');
  readonly max = input(100);

  readonly ticks = [0, 25, 50, 75, 100];
  readonly hover = signal<{ index: number; x: number; y: number; left: boolean } | null>(null);

  readonly prepared = computed(() => {
    const max = this.max() || 1;
    const pct = (v: number) => Math.max(0, Math.min(100, (v / max) * 100));
    return this.rows().map((r) => {
      const beforePct = pct(r.before);
      const afterPct = pct(r.after);
      const delta = r.after - r.before;
      return {
        ...r,
        beforePct,
        afterPct,
        lo: Math.min(beforePct, afterPct),
        hi: Math.max(beforePct, afterPct),
        deltaText: Math.abs(delta) < 0.05 ? 'sin cambio' : `${delta > 0 ? '+' : '−'}${Math.abs(delta).toFixed(1)}`,
      };
    });
  });

  showAt(index: number, event: PointerEvent): void {
    const box = (this.host.nativeElement as HTMLElement).getBoundingClientRect();
    const x = event.clientX - box.left;
    this.hover.set({ index, x, y: event.clientY - box.top, left: x > box.width / 2 });
  }

  showFocus(index: number, event: FocusEvent): void {
    const box = (this.host.nativeElement as HTMLElement).getBoundingClientRect();
    const row = (event.target as HTMLElement).getBoundingClientRect();
    const x = row.left - box.left + row.width * 0.5;
    this.hover.set({ index, x, y: row.top - box.top + row.height / 2, left: x > box.width / 2 });
  }
}
