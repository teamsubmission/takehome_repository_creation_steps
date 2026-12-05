import { DatePipe } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { ClaimantService, ClaimSummaryPage, Notification, NotificationsService } from '../../api/generated';
import { LabelPipe, MoneyPipe } from '../../shared/format';
import { StatusBadge } from '../../shared/status-badge';

@Component({
  selector: 'app-my-claims',
  imports: [RouterLink, DatePipe, MoneyPipe, LabelPipe, StatusBadge],
  template: `
    <div class="page-head">
      <h1>My claims</h1>
      <a class="btn primary" routerLink="/claimant/report">Report an incident</a>
    </div>
    <div class="two-col">
      <section class="card">
        @if (page(); as p) {
          @if (p.content.length === 0) {
            <p class="muted">You have no claims yet.</p>
          } @else {
            <table>
              <thead><tr><th>Claim</th><th>Type</th><th>Incident</th><th>Status</th><th class="num">Reserve</th></tr></thead>
              <tbody>
                @for (c of p.content; track c.id) {
                  <tr>
                    <td><a [routerLink]="['/claimant/claims', c.id]">{{ c.claimNumber }}</a><div class="muted small">{{ c.policyNumber }}</div></td>
                    <td>{{ c.type | label }}</td>
                    <td>{{ c.incidentDate | date: 'mediumDate' }}</td>
                    <td><app-status [status]="c.status" /></td>
                    <td class="num">{{ c.reserve | money }}</td>
                  </tr>
                }
              </tbody>
            </table>
          }
        } @else {
          <p class="muted">Loading…</p>
        }
      </section>
      <aside class="card">
        <h2>Updates</h2>
        @for (n of notifications(); track n.id) {
          <div class="note">
            <div>{{ n.message }}</div>
            <div class="muted small">{{ n.createdAt | date: 'medium' }}</div>
          </div>
        } @empty {
          <p class="muted">No updates yet.</p>
        }
      </aside>
    </div>
  `,
})
export class MyClaims {
  protected readonly page = signal<ClaimSummaryPage | null>(null);
  protected readonly notifications = signal<Notification[]>([]);

  constructor() {
    inject(ClaimantService).listMyClaims(0, 50).subscribe((p) => this.page.set(p));
    inject(NotificationsService).listMyNotifications().subscribe((n) => this.notifications.set(n));
  }
}
