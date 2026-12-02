import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { LoadingService } from '../core/loading/loading.service';

/**
 * Barra de progreso fina en el borde superior mientras hay peticiones o
 * navegaciones pendientes. Aparece con un pequeno retraso para no parpadear en
 * las respuestas instantaneas.
 */
@Component({
  selector: 'cl-top-progress',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="progress" [class.progress--on]="loading.busy()" role="progressbar" aria-label="Cargando" [attr.aria-hidden]="!loading.busy()">
      <div class="progress__bar"></div>
    </div>
  `,
  styles: `
    .progress {
      position: fixed;
      inset: 0 0 auto 0;
      height: 3px;
      z-index: 1000;
      overflow: hidden;
      opacity: 0;
      pointer-events: none;
      transition: opacity 0.2s ease;
    }
    .progress--on {
      opacity: 1;
      transition-delay: 0.15s;
    }
    .progress__bar {
      position: absolute;
      inset: 0 auto 0 0;
      width: 35%;
      border-radius: 0 3px 3px 0;
      background: var(--accent);
      animation: slide 1.2s ease-in-out infinite;
    }
    @keyframes slide {
      0% { transform: translateX(-100%); }
      100% { transform: translateX(300%); }
    }
    @media (prefers-reduced-motion: reduce) {
      .progress__bar { animation: none; width: 100%; opacity: 0.6; }
    }
  `,
})
export class TopProgressComponent {
  protected readonly loading = inject(LoadingService);
}
