import { Component, input } from '@angular/core';
import { ClaimStatus } from '../api/generated';
import { LabelPipe } from './format';

@Component({
  selector: 'app-status',
  imports: [LabelPipe],
  template: `<span class="badge" [class]="'badge s-' + status().toLowerCase()">{{ status() | label }}</span>`,
})
export class StatusBadge {
  readonly status = input.required<ClaimStatus>();
}
