import { DatePipe } from '@angular/common';
import { Component, computed, effect, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { Observable } from 'rxjs';
import {
  ClaimAction, ClaimDetail, ClaimantService, ClaimsService, DecisionOutcome, HandlingService, RejectionReason, Role,
} from '../../api/generated';
import { AuthService } from '../../core/auth.service';
import { ToastService } from '../../core/toast.service';
import { LabelPipe, MoneyPipe } from '../../shared/format';
import { StatusBadge } from '../../shared/status-badge';

/**
 * The claim page (/claimant/claims/:id and /staff/claims/:id): details, timeline, questions and
 * answers, reserve history, and the action panels.
 *
 * How the buttons work: the API response includes `allowedActions`, e.g. ["REQUEST_INFORMATION",
 * "CHANGE_RESERVE", "DECIDE"]. The template shows a panel only `@if (can('DECIDE'))`. So this file
 * contains no "is the user the assigned handler and is the status UNDER_REVIEW?" logic; the server
 * already worked that out.
 *
 * Shared by claimants and staff. Which action panels appear is decided by the server
 * (`allowedActions`), so lifecycle rules live in one place: the Claim aggregate.
 * Every action returns the updated claim, so the screen shows the user's own change immediately.
 */
@Component({
  selector: 'app-claim-detail',
  imports: [DatePipe, FormsModule, RouterLink, MoneyPipe, LabelPipe, StatusBadge],
  template: `
    @if (claim(); as c) {
      <div class="page-head">
        <div>
          <a [routerLink]="backLink()" class="small">← Back</a>
          <h1>{{ c.claimNumber }} <app-status [status]="c.status" /></h1>
          <div class="muted">{{ c.type | label }} · {{ c.market }} · policy {{ c.policyNumber }} · {{ c.claimantName }}</div>
        </div>
      </div>

      <div class="kpis">
        <div class="kpi"><span>Estimated loss</span><strong>{{ c.estimatedLoss | money }}</strong></div>
        <div class="kpi"><span>Case reserve</span><strong>{{ c.reserve | money }}</strong></div>
        <div class="kpi"><span>Approved</span><strong>{{ c.approvedAmount | money }}</strong></div>
        <div class="kpi"><span>Age</span><strong>{{ c.ageDays }} days</strong></div>
      </div>

      <div class="two-col">
        <section class="card">
          <h2>Incident</h2>
          <p>{{ c.description }}</p>
          <p class="muted">{{ c.location }} · {{ c.incidentDate | date: 'mediumDate' }} · reported {{ c.reportedAt | date: 'medium' }}</p>

          @if (c.decision; as d) {
            <h2>Decision</h2>
            <p><strong>{{ d.outcome | label }}</strong>
              @if (d.amount) { for {{ d.amount | money }} }
              @if (d.reasonCode) { — {{ d.reasonCode | label }} }
            </p>
            @if (d.notes) { <p class="muted">{{ d.notes }}</p> }
          }

          <h2>Information requests</h2>
          @for (r of c.informationRequests; track r.id) {
            <div class="note">
              <div><strong>Q:</strong> {{ r.question }}</div>
              @if (r.response) {
                <div><strong>A:</strong> {{ r.response }}</div>
              } @else if (can('RESPOND')) {
                <textarea rows="3" [(ngModel)]="responseText" placeholder="Your answer"></textarea>
                <button class="btn primary" [disabled]="!responseText.trim() || busy()" (click)="respond(r.id)">Send answer</button>
              } @else {
                <div class="muted small">Waiting for the claimant</div>
              }
            </div>
          } @empty {
            <p class="muted">None.</p>
          }

          <h2>Timeline</h2>
          <ol class="timeline">
            @for (t of c.timeline; track $index) {
              <li>
                <strong>{{ t.toStatus | label }}</strong>
                <span class="muted small"> {{ t.occurredAt | date: 'medium' }}</span>
                @if (t.reason) { <div class="muted small">{{ t.reason | label }}</div> }
              </li>
            }
          </ol>
        </section>

        <aside>
          @if (c.allowedActions.length) {
            <section class="card actions-card">
              <h2>Actions</h2>
              @if (can('PICK_UP')) {
                <button class="btn primary wide" [disabled]="busy()" (click)="run(handling.pickUpClaim(c.id), 'Claim assigned to you')">Pick up this claim</button>
              }
              @if (can('WITHDRAW')) {
                <input [(ngModel)]="withdrawReason" placeholder="Reason (optional)" />
                <button class="btn danger wide" [disabled]="busy()" (click)="run(claimant.withdrawClaim(c.id, { reason: withdrawReason || undefined }), 'Claim withdrawn')">Withdraw claim</button>
              }
              @if (can('REQUEST_INFORMATION')) {
                <label>Ask the claimant<textarea rows="2" [(ngModel)]="question"></textarea></label>
                <button class="btn wide" [disabled]="question.trim().length < 5 || busy()" (click)="requestInfo()">Request information</button>
              }
              @if (can('CHANGE_RESERVE')) {
                <label>New reserve ({{ c.reserve.currency }})<input type="number" min="0" [(ngModel)]="reserveAmount" /></label>
                <input [(ngModel)]="reserveReason" placeholder="Reason" />
                <button class="btn wide" [disabled]="reserveAmount === null || reserveReason.trim().length < 3 || busy()"
                  (click)="run(handling.changeReserve(c.id, { amount: reserveAmount!, reason: reserveReason }), 'Reserve updated')">Update reserve</button>
              }
              @if (can('DECIDE')) {
                <div class="segmented">
                  <button [class.on]="outcome() === 'APPROVED'" (click)="outcome.set(DecisionOutcome.APPROVED)">Approve</button>
                  <button [class.on]="outcome() === 'REJECTED'" (click)="outcome.set(DecisionOutcome.REJECTED)">Reject</button>
                </div>
                @if (outcome() === 'APPROVED') {
                  <label>Amount ({{ c.reserve.currency }})<input type="number" min="0.01" [(ngModel)]="approveAmount" /></label>
                } @else {
                  <label>Reason
                    <select [(ngModel)]="rejectReason">
                      @for (r of reasons; track r) { <option [value]="r">{{ r | label }}</option> }
                    </select>
                  </label>
                }
                <input [(ngModel)]="notes" placeholder="Notes" />
                <button class="btn primary wide" [disabled]="busy() || (outcome() === 'APPROVED' && !approveAmount)" (click)="decide()">Record decision</button>
              }
              @if (can('SETTLE')) {
                <input [(ngModel)]="paymentReference" placeholder="Payment reference" />
                <button class="btn primary wide" [disabled]="busy()" (click)="run(handling.settleClaim(c.id, { paymentReference: paymentReference || undefined }), 'Claim settled')">
                  Settle {{ c.approvedAmount | money }}
                </button>
              }
            </section>
          }
          <section class="card">
            <h2>Reserve history</h2>
            <table>
              <tbody>
                @for (m of c.reserveHistory; track $index) {
                  <tr><td>{{ m.occurredAt | date: 'short' }}<div class="muted small">{{ m.reason }}</div></td><td class="num">{{ m.current | money }}</td></tr>
                }
              </tbody>
            </table>
          </section>
        </aside>
      </div>
    } @else {
      <p class="muted">Loading…</p>
    }
  `,
})
export class ClaimDetailPage {
  readonly id = input.required<string>();

  protected readonly handling = inject(HandlingService);
  protected readonly claimant = inject(ClaimantService);
  private readonly claims = inject(ClaimsService);
  private readonly auth = inject(AuthService);
  private readonly toasts = inject(ToastService);

  protected readonly claim = signal<ClaimDetail | null>(null);
  protected readonly busy = signal(false);
  protected readonly outcome = signal<DecisionOutcome>(DecisionOutcome.APPROVED);
  protected readonly DecisionOutcome = DecisionOutcome;
  protected readonly reasons = Object.values(RejectionReason);
  protected readonly backLink = computed(() => (this.auth.role() === Role.CLAIMANT ? '/claimant' : '/staff'));

  protected responseText = '';
  protected withdrawReason = '';
  protected question = '';
  protected reserveAmount: number | null = null;
  protected reserveReason = '';
  protected approveAmount: number | null = null;
  protected rejectReason: RejectionReason = RejectionReason.NOT_COVERED;
  protected notes = '';
  protected paymentReference = '';

  constructor() {
    // effect() re-runs whenever a signal it reads changes. Here: load the claim whenever the :id in the URL changes.
    effect(() => {
      this.claims.getClaim(this.id()).subscribe((c) => this.show(c));
    });
  }

  protected can(action: keyof typeof ClaimAction): boolean {
    return this.claim()?.allowedActions.includes(ClaimAction[action]) ?? false;
  }

  /**
   * Runs one action (approve, settle, ...). While it's in flight the buttons are disabled (`busy`), so a
   * double click can't send it twice. On success the API returns the updated claim, which we display.
   * On error, problemInterceptor has already shown the message, so we just re-enable the buttons.
   */
  protected run(call: Observable<ClaimDetail>, message: string): void {
    this.busy.set(true);
    call.subscribe({
      next: (c) => {
        this.show(c);
        this.toasts.success(message);
      },
      error: () => this.busy.set(false),
    });
  }

  protected respond(requestId: string): void {
    this.run(this.claimant.respondToInformationRequest(this.id(), requestId, { response: this.responseText }), 'Answer sent');
  }

  protected requestInfo(): void {
    this.busy.set(true);
    this.handling.requestInformation(this.id(), { question: this.question }).subscribe({
      next: () => {
        this.toasts.success('Information requested');
        this.claims.getClaim(this.id()).subscribe((c) => this.show(c));
      },
      error: () => this.busy.set(false),
    });
  }

  protected decide(): void {
    const approve = this.outcome() === DecisionOutcome.APPROVED;
    this.run(
      this.handling.decideClaim(this.id(), {
        outcome: this.outcome(),
        amount: approve ? Number(this.approveAmount) : undefined,
        reasonCode: approve ? undefined : this.rejectReason,
        notes: this.notes || undefined,
      }),
      approve ? 'Claim approved' : 'Claim rejected',
    );
  }

  private show(c: ClaimDetail): void {
    this.claim.set(c);
    this.busy.set(false);
    this.question = '';
    this.responseText = '';
    this.reserveAmount = c.reserve.amount;
    this.reserveReason = '';
    this.approveAmount = c.reserve.amount;
  }
}
