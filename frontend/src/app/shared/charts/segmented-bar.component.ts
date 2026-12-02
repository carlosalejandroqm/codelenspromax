import {
  AfterViewInit,
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  computed,
  inject,
  input,
  signal,
  viewChild,
} from '@angular/core';

/** Una parte del todo. El color es un token CSS. */
export interface VizPart {
  key: string;
  label: string;
  value: number;
  color: string;
}

/**
 * Barra segmentada alta: un todo partido en pocas partes (<= 6), leido de un
 * vistazo. Cada parte es un bloque de 28 px con su cantidad impresa dentro
 * solo si cabe (se mide el ancho real; si no cabe, la da el tooltip y la
 * tabla). La leyenda lista los nombres en el orden de los bloques.
 *
 * El texto dentro del bloque va en blanco: la paleta lo define asi para los
 * tonos categoricos usados aqui (azul, naranja y el gris de "resto").
 */
@Component({
  selector: 'cl-segmented-bar',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="viz" (pointerleave)="hover.set(null)">
      @if (total() <= 0) {
        <p class="viz-empty">{{ emptyText() }}</p>
      } @else {
        <div #bar class="seg" role="list" [attr.aria-label]="caption()">
          @for (p of visible(); track p.key; let i = $index) {
            <div
              class="seg__part"
              role="listitem"
              tabindex="0"
              [style.flex-grow]="p.value"
              [style.background]="p.color"
              [attr.aria-label]="p.label + ': ' + format(p.value) + ' (' + share(p.value) + '%)'"
              (pointermove)="showAt(i, $event)"
              (focus)="showFocus(i, $event)"
              (blur)="hover.set(null)"
            >
              @if (fits(p)) { <span class="seg__text">{{ format(p.value) }}</span> }
            </div>
          }
        </div>

        <ul class="viz-legend seg__legend">
          @for (p of visible(); track p.key) {
            <li class="viz-legend__item"><span class="viz-legend__swatch" [style.background]="p.color"></span>{{ p.label }}</li>
          }
        </ul>

        @if (hover(); as h) {
          @if (visible()[h.index]; as p) {
            <div class="viz-tip" [class.viz-tip--left]="h.left" [style.left.px]="h.x" [style.top.px]="h.y" aria-hidden="true">
              <div class="viz-tip__row">
                <span class="viz-tip__key" [style.background]="p.color"></span>
                <span class="viz-tip__value">{{ format(p.value) }}</span>
                <span class="viz-tip__label">{{ p.label }} · {{ share(p.value) }}%</span>
              </div>
            </div>
          }
        }

        <details class="viz-table">
          <summary>Ver como tabla</summary>
          <table>
            <caption class="visually-hidden">{{ caption() }}</caption>
            <thead><tr><th scope="col">Parte</th><th scope="col">{{ valueHeader() }}</th><th scope="col">%</th></tr></thead>
            <tbody>
              @for (p of parts(); track p.key) {
                <tr><td>{{ p.label }}</td><td>{{ format(p.value) }}</td><td>{{ share(p.value) }}</td></tr>
              }
            </tbody>
          </table>
        </details>
      }
    </div>
  `,
  styles: `
    :host { display: block; }
    .seg { display: flex; gap: 2px; height: 28px; }
    .seg__part {
      position: relative;
      flex-basis: 0;
      min-width: 4px;
      border-radius: 4px;
      display: flex;
      align-items: center;
      outline: none;
    }
    .seg__part:hover { filter: brightness(1.08); }
    .seg__part:focus-visible { box-shadow: 0 0 0 2px var(--surface-1), 0 0 0 4px var(--accent); }
    .seg__text {
      padding-left: 0.5rem;
      font-size: 0.8rem;
      font-weight: 600;
      color: #ffffff;
      white-space: nowrap;
      font-variant-numeric: tabular-nums;
    }
    .seg__legend { margin: 0.6rem 0 0; }
  `,
})
export class SegmentedBarComponent implements AfterViewInit {
  private readonly host = inject(ElementRef<HTMLElement>);
  private readonly destroyRef = inject(DestroyRef);
  private readonly bar = viewChild<ElementRef<HTMLElement>>('bar');

  readonly parts = input.required<VizPart[]>();
  readonly caption = input.required<string>();
  readonly valueHeader = input('Cantidad');
  /** Decimales al imprimir los valores. */
  readonly decimals = input(0);
  readonly emptyText = input('Sin datos para mostrar.');

  readonly hover = signal<{ index: number; x: number; y: number; left: boolean } | null>(null);
  private readonly width = signal(0);

  readonly visible = computed(() => this.parts().filter((p) => p.value > 0));
  readonly total = computed(() => this.visible().reduce((sum, p) => sum + p.value, 0));

  ngAfterViewInit(): void {
    const observer = new ResizeObserver(() => {
      this.width.set(this.bar()?.nativeElement.clientWidth ?? 0);
    });
    observer.observe(this.host.nativeElement as HTMLElement);
    this.destroyRef.onDestroy(() => observer.disconnect());
  }

  format(value: number): string {
    return value.toFixed(this.decimals());
  }

  share(value: number): string {
    const total = this.total();
    return total > 0 ? ((value / total) * 100).toFixed(0) : '0';
  }

  /** El texto entra si el bloque mide mas que el texto con 8 px de aire por lado. */
  fits(part: VizPart): boolean {
    const gaps = (this.visible().length - 1) * 2;
    const blockWidth = ((this.width() - gaps) * part.value) / (this.total() || 1);
    const textWidth = this.format(part.value).length * 8 + 16;
    return blockWidth >= textWidth;
  }

  showAt(index: number, event: PointerEvent): void {
    const box = (this.host.nativeElement as HTMLElement).getBoundingClientRect();
    const x = event.clientX - box.left;
    this.hover.set({ index, x, y: event.clientY - box.top, left: x > box.width / 2 });
  }

  showFocus(index: number, event: FocusEvent): void {
    const box = (this.host.nativeElement as HTMLElement).getBoundingClientRect();
    const part = (event.target as HTMLElement).getBoundingClientRect();
    const x = part.left - box.left + part.width / 2;
    this.hover.set({ index, x, y: part.top - box.top + part.height / 2, left: x > box.width / 2 });
  }
}
