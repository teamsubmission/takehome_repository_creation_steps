# Assumptions

1. **Markets and currencies:** SG→SGD, HK→HKD, AU→AUD, MY→MYR, TH→THB, ID→IDR. A claim uses its policy's currency. "Today" for incident-date checks is the market's local date (`Market.zone()`).
2. **The claimant is the policyholder.** Third-party claimants are out of scope.
3. **Staff scope:** each handler and manager belongs to one market. One **regional manager** (Catherine Yeo) sees all markets, so multi-currency exposure can be shown.
4. **Pick-up is self-assignment only.** Manager reassignment is a next step.
5. **Initial reserve** = `min(estimated loss, sum insured − excess)`, set by the system and audited as a reserve movement. Handlers adjust it while assessing. Approval aligns it to the approved amount. Rejection, settlement and withdrawal release it to zero.
6. **Exposure** = sum of reserves on SUBMITTED, UNDER_REVIEW, AWAITING_INFORMATION and APPROVED claims, per currency, broken down by market and type. There is **no FX conversion or base-currency total**.
7. **SLA** = a decision within **14 calendar days** of reporting. Time spent waiting for the claimant isn't paused (simplification).
8. **Settlement** pays exactly the approved amount, in one payment. Payment execution is out of scope; only a reference is recorded.
9. **Claim number** = `CLM-{market}-{year}-{000001}`, gap-free per market and year.
10. **Unknown policy and someone else's policy** both return 422 `POLICY_NOT_FOUND`, so FNOL can't be used to discover policy numbers.
11. **Invisible claims return 404**, not 403.
12. **Idempotency-Key** is scoped per claimant. Keys don't expire yet (see next-steps).
13. **Document upload** (binary storage) is out of scope. Claimants answer information requests in text.
14. **Seed data:** policy dates are relative to the seed date, so the demo doesn't go stale. About 500 claims are generated **through the domain**, so their events flow through the real pipeline.
