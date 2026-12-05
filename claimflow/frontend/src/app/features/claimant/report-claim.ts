import { Component, computed, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { ClaimantService, PoliciesService, Policy } from '../../api/generated';
import { LabelPipe, MoneyPipe } from '../../shared/format';

@Component({
  selector: 'app-report-claim',
  imports: [ReactiveFormsModule, RouterLink, MoneyPipe, LabelPipe],
  template: `
    <div class="page-head"><h1>Report an incident</h1><a routerLink="/claimant">Cancel</a></div>
    <form class="card form" [formGroup]="form" (ngSubmit)="submit()">
      <label>Policy
        <select formControlName="policyNumber">
          <option value="" disabled>Select a policy</option>
          @for (p of policies(); track p.id) {
            <option [value]="p.policyNumber" [disabled]="p.status !== 'ACTIVE'">
              {{ p.policyNumber }} · {{ p.product | label }} · {{ p.status | label }}
            </option>
          }
        </select>
      </label>
      @if (selected(); as p) {
        <p class="muted small">Sum insured {{ p.sumInsured | money }}, excess {{ p.excess | money }}. Amounts are in {{ p.currency }}.</p>
      }
      <label>Date of incident <input type="date" formControlName="incidentDate" [max]="today" /></label>
      <label>Where did it happen? <input formControlName="location" maxlength="255" placeholder="e.g. Orchard Road, Singapore" /></label>
      <label>What happened? <textarea formControlName="description" rows="4" maxlength="4000"
        placeholder="Describe the incident and the damage (at least 10 characters)"></textarea></label>
      <label>Estimated loss ({{ selected()?.currency ?? '—' }}) <input type="number" min="0.01" step="0.01" formControlName="estimatedLoss" /></label>
      <div class="actions">
        <button class="btn primary" type="submit" [disabled]="form.invalid || busy()">Submit claim</button>
      </div>
    </form>
  `,
})
export class ReportClaim {
  private readonly claims = inject(ClaimantService);
  private readonly router = inject(Router);
  protected readonly policies = signal<Policy[]>([]);
  protected readonly busy = signal(false);
  protected readonly today = new Date().toISOString().slice(0, 10);
  /** One key per form: a double click or network retry replays instead of creating a second claim. */
  private readonly idempotencyKey = crypto.randomUUID();

  protected readonly form = inject(FormBuilder).nonNullable.group({
    policyNumber: ['', Validators.required],
    incidentDate: [this.today, Validators.required],
    location: ['', [Validators.required, Validators.minLength(2)]],
    description: ['', [Validators.required, Validators.minLength(10)]],
    estimatedLoss: [0, [Validators.required, Validators.min(0.01)]],
  });
  private readonly policyNumber = signal('');
  protected readonly selected = computed(() => this.policies().find((p) => p.policyNumber === this.policyNumber()));

  constructor() {
    inject(PoliciesService).listMyPolicies().subscribe((p) => this.policies.set(p));
    this.form.controls.policyNumber.valueChanges.subscribe((v) => this.policyNumber.set(v));
  }

  protected submit(): void {
    const policy = this.selected();
    if (!policy) {
      return;
    }
    const v = this.form.getRawValue();
    this.busy.set(true);
    this.claims
      .submitClaim(this.idempotencyKey, {
        policyNumber: v.policyNumber,
        type: policy.product,
        incidentDate: v.incidentDate,
        location: v.location,
        description: v.description,
        estimatedLoss: Number(v.estimatedLoss),
      })
      .subscribe({
        next: (claim) => this.router.navigate(['/claimant/claims', claim.id]),
        error: () => this.busy.set(false),
      });
  }
}
