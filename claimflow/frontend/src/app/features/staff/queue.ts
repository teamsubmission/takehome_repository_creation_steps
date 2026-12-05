import { DatePipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import {
  ClaimStatus, ClaimSummaryPage, ClaimType, HandlingService, Market, MyWorkload, Role, WorkloadService,
} from '../../api/generated';
import { AuthService } from '../../core/auth.service';
import { LabelPipe, MoneyPipe } from '../../shared/format';
import { StatusBadge } from '../../shared/status-badge';

interface Filters {
  status: ClaimStatus | '';
  type: ClaimType | '';
  market: Market | '';
  assignee: '' | 'me' | 'unassigned';
  q: string;
}

/** Staff work queue: filter, sort, page. A handler also sees their own workload at a glance. */
@Component({
  selector: 'app-queue',
  imports: [FormsModule, RouterLink, DatePipe, MoneyPipe, LabelPipe, StatusBadge],
  template: `
    <div class="page-head"><h1>Claims queue</h1></div>

    @if (workload(); as w) {
      <div class="kpis">
        <div class="kpi"><span>My open claims</span><strong>{{ w.totalOpen }}</strong></div>
        <div class="kpi"><span>Under review</span><strong>{{ w.underReview }}</strong></div>
        <div class="kpi"><span>Awaiting information</span><strong>{{ w.awaitingInformation }}</strong></div>
        <div class="kpi"><span>Approved, to settle</span><strong>{{ w.approvedPendingSettlement }}</strong></div>
        <div class="kpi" [class.warn]="w.slaBreaches > 0"><span>Past {{ w.slaDays }}-day SLA</span><strong>{{ w.slaBreaches }}</strong></div>
        <div class="kpi"><span>Unassigned in {{ auth.user()?.market }}</span><strong>{{ w.unassignedInMarket }}</strong></div>
      </div>
      <p class="muted small">Ageing of my open claims: {{ w.ageing.days0To7 }} under a week · {{ w.ageing.days8To14 }} one–two weeks · {{ w.ageing.over14Days }} over two weeks. As of {{ w.asOf | date: 'mediumTime' }}.</p>
    }

    <section class="card">
      <div class="filters">
        <input placeholder="Search claim no., policy no., claimant" [(ngModel)]="filters.q" (keyup.enter)="load(0)" />
        <select [(ngModel)]="filters.status" (change)="load(0)">
          <option value="">All statuses</option>
          @for (s of statuses; track s) { <option [value]="s">{{ s | label }}</option> }
        </select>
        <select [(ngModel)]="filters.type" (change)="load(0)">
          <option value="">All types</option>
          @for (t of types; track t) { <option [value]="t">{{ t | label }}</option> }
        </select>
        <select [(ngModel)]="filters.assignee" (change)="load(0)">
          <option value="">Anyone</option>
          <option value="me">Assigned to me</option>
          <option value="unassigned">Unassigned</option>
        </select>
        @if (auth.isRegional()) {
          <select [(ngModel)]="filters.market" (change)="load(0)">
            <option value="">All markets</option>
            @for (m of markets; track m) { <option [value]="m">{{ m }}</option> }
          </select>
        }
        <button class="btn" (click)="load(0)">Search</button>
      </div>

      @if (page(); as p) {
        <table>
          <thead>
            <tr>
              <th><button class="sort" (click)="sortBy('claimNumber')">Claim {{ arrow('claimNumber') }}</button></th>
              <th>Claimant</th>
              <th>Type</th>
              <th><button class="sort" (click)="sortBy('status')">Status {{ arrow('status') }}</button></th>
              <th><button class="sort" (click)="sortBy('reportedAt')">Reported {{ arrow('reportedAt') }}</button></th>
              <th class="num">Age</th>
              <th class="num"><button class="sort" (click)="sortBy('reserve')">Reserve {{ arrow('reserve') }}</button></th>
              <th>Handler</th>
            </tr>
          </thead>
          <tbody>
            @for (c of p.content; track c.id) {
              <tr>
                <td><a [routerLink]="['/staff/claims', c.id]">{{ c.claimNumber }}</a><div class="muted small">{{ c.policyNumber }}</div></td>
                <td>{{ c.claimantName }}</td>
                <td>{{ c.type | label }}</td>
                <td><app-status [status]="c.status" /></td>
                <td>{{ c.reportedAt | date: 'mediumDate' }}</td>
                <td class="num" [class.warn-text]="c.ageDays > 14 && isAwaitingDecision(c.status)">{{ c.ageDays }}d</td>
                <td class="num">{{ c.reserve | money }}</td>
                <td>{{ c.assignedHandlerId === auth.user()?.id ? 'Me' : c.assignedHandlerId ? 'Assigned' : '—' }}</td>
              </tr>
            } @empty {
              <tr><td colspan="8" class="muted">No claims match these filters.</td></tr>
            }
          </tbody>
        </table>
        <div class="pager">
          <button class="btn" [disabled]="p.page === 0" (click)="load(p.page - 1)">Previous</button>
          <span class="muted">Page {{ p.page + 1 }} of {{ p.totalPages || 1 }} · {{ p.totalElements }} claims</span>
          <button class="btn" [disabled]="p.page + 1 >= p.totalPages" (click)="load(p.page + 1)">Next</button>
        </div>
      }
    </section>
  `,
})
export class ClaimsQueue {
  protected readonly auth = inject(AuthService);
  private readonly handling = inject(HandlingService);
  private readonly workloadApi = inject(WorkloadService);

  protected readonly statuses = Object.values(ClaimStatus);
  protected readonly types = Object.values(ClaimType);
  protected readonly markets = Object.values(Market);
  protected readonly page = signal<ClaimSummaryPage | null>(null);
  protected readonly workload = signal<MyWorkload | null>(null);
  private readonly sort = signal({ field: 'reportedAt', dir: 'desc' });
  private readonly isHandler = computed(() => this.auth.role() === Role.HANDLER);

  protected filters: Filters = { status: '', type: '', market: '', assignee: '', q: '' };

  constructor() {
    this.load(0);
    if (this.isHandler()) {
      this.workloadApi.getMyWorkload().subscribe((w) => this.workload.set(w));
    }
  }

  protected load(page: number): void {
    const f = this.filters;
    const s = this.sort();
    this.handling
      .searchClaims(f.status || undefined, f.type || undefined, f.market || undefined, f.assignee || undefined,
        undefined, undefined, f.q.trim() || undefined, page, 20, `${s.field},${s.dir}`)
      .subscribe((p) => this.page.set(p));
  }

  protected sortBy(field: string): void {
    const current = this.sort();
    this.sort.set({ field, dir: current.field === field && current.dir === 'desc' ? 'asc' : 'desc' });
    this.load(0);
  }

  protected arrow(field: string): string {
    const s = this.sort();
    return s.field !== field ? '' : s.dir === 'desc' ? '↓' : '↑';
  }

  protected isAwaitingDecision(status: ClaimStatus): boolean {
    return status === ClaimStatus.SUBMITTED || status === ClaimStatus.UNDER_REVIEW
      || status === ClaimStatus.AWAITING_INFORMATION;
  }
}
