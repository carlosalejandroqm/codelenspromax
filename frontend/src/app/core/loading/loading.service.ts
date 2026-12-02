import { Injectable, computed, inject, signal } from '@angular/core';
import { NavigationCancel, NavigationEnd, NavigationError, NavigationStart, Router } from '@angular/router';

/**
 * Estado de carga global de la app: peticiones HTTP en vuelo y navegaciones
 * (que pueden bajar un chunk perezoso). Alimenta la barra de progreso superior.
 */
@Injectable({ providedIn: 'root' })
export class LoadingService {
  private readonly requests = signal(0);
  private readonly navigating = signal(false);

  /** true mientras haya trabajo pendiente que el usuario deberia notar. */
  readonly busy = computed(() => this.requests() > 0 || this.navigating());

  constructor() {
    inject(Router).events.subscribe((event) => {
      if (event instanceof NavigationStart) {
        this.navigating.set(true);
      } else if (
        event instanceof NavigationEnd ||
        event instanceof NavigationCancel ||
        event instanceof NavigationError
      ) {
        this.navigating.set(false);
      }
    });
  }

  start(): void {
    this.requests.update((n) => n + 1);
  }

  stop(): void {
    this.requests.update((n) => Math.max(0, n - 1));
  }
}
