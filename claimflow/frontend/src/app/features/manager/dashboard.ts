import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { forkJoin, switchMap, timer } from 'rxjs';
import { CurrencyExposure, Exposure, ExposureService, TeamWorkload, WorkloadService } from '../../api/generated';
import { formatMoney, LabelPipe } from '../../shared/format';

/**
 * Manager view over the eventually consistent read models. Refreshes every 15 s and shows "as of"
 * so a lag of a second or two after an action is visible rather than surprising.
 */
@Component({
  selector: 'app-manager-dashboard',
  imports: [DatePipe, DecimalPipe, RouterLink, LabelPipe],
  template: `
    <div class="page-head">
      <div>
        <h1>Claims dashboard — {{ exposure()?.scope }}</h1>
        <div class="muted small">Read model as of {{ exposure()?.asOf | date: 'medium' }} · refreshes every 15 s</div>
      </div>
      <a class="btn" routerLink="/staff">Open claims queue</a>
    </div>

    <h2>Outstanding liability exposure</h2>
    <p class="muted small">Sum of case reserves on open claims (submitted, under review, awaiting information, approved but unsettled). Reported per currency — currencies are never added together.</p>
    <div class="exposure-grid">
      @for (cur of exposure()?.currencies ?? []; track cur.currency) {
        <section class="card">
          <div class="kpi big"><span>{{ cur.currency }} · {{ cur.openClaims }} open claims</span><strong>{{ money(cur.outstanding, cur.currency) }}</strong></div>
          @for (line of cur.breakdown; track line.market + line.type) {
            <div class="bar-row">
              <span>{{ line.market }} {{ line.type | label }}</span>
              <div class="bar"><div [style.width.%]="share(cur, line.outstanding)"></div></div>
              <span class="num">{{ money(line.outstanding, cur.currency) }}</span>
            </div>
          }
        </section>
      } @empty {
        <p class="muted">No open exposure.</p>
      }
    </div>

    @if (team(); as t) {
      <h2>Team workload and performance</h2>
      <section class="card">
        <p class="muted small">{{ t.unassigned }} claims waiting to be picked up · SLA: decision within {{ t.slaDays }} days of report</p>
        <table>
          <thead><tr><th>Handler</th><th>Market</th><th class="num">Open</th><th class="num">Awaiting info</th><th class="num">Decided (30d)</th><th class="num">Avg days to decision</th><th class="num">SLA breaches</th></tr></thead>
          <tbody>
            @for (h of t.handlers; track h.handlerId) {
              <tr>
                <td>{{ h.name }}</td><td>{{ h.market }}</td>
                <td class="num">{{ h.open }}</td><td class="num">{{ h.awaitingInformation }}</td>
                <td class="num">{{ h.decidedLast30Days }}</td>
                <td class="num">{{ h.averageDaysToDecision === undefined ? '—' : (h.averageDaysToDecision | number: '1.1-1') }}</td>
                <td class="num" [class.warn-text]="h.slaBreaches > 0">{{ h.slaBreaches }}</td>
              </tr>
            }
          </tbody>
        </table>
      </section>
    }
  `,
})
export class ManagerDashboard {
  protected readonly exposure = signal<Exposure | null>(null);
  protected readonly team = signal<TeamWorkload | null>(null);

  constructor() {
    const exposureApi = inject(ExposureService);
    const workloadApi = inject(WorkloadService);
    timer(0, 15_000)
      .pipe(
        switchMap(() => forkJoin([exposureApi.getExposure(), workloadApi.getTeamWorkload()])),
        takeUntilDestroyed(inject(DestroyRef)),
      )
      .subscribe(([exposure, team]) => {
        this.exposure.set(exposure);
        this.team.set(team);
      });
  }

  protected money(amount: number, currency: string): string {
    return formatMoney(amount, currency);
  }

  protected share(currency: CurrencyExposure, amount: number): number {
    return currency.outstanding > 0 ? Math.max(2, (amount / currency.outstanding) * 100) : 0;
  }
}
