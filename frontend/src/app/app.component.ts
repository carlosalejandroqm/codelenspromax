import { Component } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { TopProgressComponent } from './shared/top-progress.component';

@Component({
  selector: 'app-root',
  standalone: true,
  imports: [RouterOutlet, TopProgressComponent],
  template: '<cl-top-progress /><router-outlet />',
})
export class AppComponent {}
