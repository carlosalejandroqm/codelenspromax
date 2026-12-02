import { ChangeDetectionStrategy, Component, input } from '@angular/core';

/**
 * Loader de CodeLens: la lupa del logo con una linea que "escanea" el codigo.
 * Se usa en las pantallas que esperan datos (reporte, historial) y durante el
 * analisis. Con movimiento reducido queda estatico.
 */
@Component({
  selector: 'cl-loader',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="loader" [class.loader--compact]="compact()" role="status" aria-live="polite">
      <div class="loader__lens" aria-hidden="true">
        <svg viewBox="0 0 64 64" width="100%" height="100%">
          <defs>
            <clipPath id="cl-lens-clip"><circle cx="27" cy="27" r="16" /></clipPath>
          </defs>
          <g clip-path="url(#cl-lens-clip)">
            <rect class="loader__code" x="15" y="18" width="18" height="3" rx="1.5" />
            <rect class="loader__code" x="15" y="25" width="24" height="3" rx="1.5" />
            <rect class="loader__code" x="19" y="32" width="14" height="3" rx="1.5" />
            <rect class="loader__scan" x="8" y="10" width="38" height="3" rx="1.5" />
          </g>
          <circle class="loader__ring" cx="27" cy="27" r="18" />
          <path class="loader__handle" d="M40.5 40.5 54 54" />
        </svg>
      </div>
      @if (message()) { <p class="loader__message">{{ message() }}</p> }
      @if (hint()) { <p class="loader__hint">{{ hint() }}</p> }
    </div>
  `,
  styles: `
    .loader {
      display: flex;
      flex-direction: column;
      align-items: center;
      justify-content: center;
      gap: 0.6rem;
      padding: 3rem 1rem;
      text-align: center;
    }
    .loader--compact { padding: 1rem; gap: 0.4rem; }
    .loader__lens { width: 64px; height: 64px; color: var(--accent); }
    .loader--compact .loader__lens { width: 40px; height: 40px; }
    .loader__ring, .loader__handle {
      fill: none;
      stroke: currentColor;
      stroke-width: 4;
      stroke-linecap: round;
    }
    .loader__code { fill: var(--grid); }
    .loader__scan {
      fill: currentColor;
      opacity: 0.85;
      animation: scan 1.6s ease-in-out infinite;
    }
    .loader__lens svg { animation: bob 3.2s ease-in-out infinite; transform-origin: 42% 42%; }
    .loader__message { margin: 0; font-weight: 600; color: var(--text-primary); }
    .loader__hint { margin: 0; max-width: 34rem; font-size: 0.85rem; color: var(--text-secondary); }
    @keyframes scan {
      0%, 100% { transform: translateY(0); }
      50% { transform: translateY(32px); }
    }
    @keyframes bob {
      0%, 100% { transform: rotate(-6deg); }
      50% { transform: rotate(6deg); }
    }
    @media (prefers-reduced-motion: reduce) {
      .loader__scan, .loader__lens svg { animation: none; }
    }
  `,
})
export class LoaderComponent {
  readonly message = input('');
  readonly hint = input('');
  readonly compact = input(false);
}
