# Medical flow implementation plan

> For agentic workers, execute the tasks in this session and verify the integrated result.

**Goal** Apply the medical flow approved in chat on 09/12/2026.

**Architecture** Reuse case reporting, protocol phases, stock holds, invoice verification and VetLock. Add an explicit clinical-recovery confirmation and enforce financial clearance for the current case before unlocking. Payment events re-evaluate a recorded recovery.

**Tech Stack** Spring Boot, JPA, SQL Server, JUnit and Mockito.

**Spec** The approved table from the two medical swimlane images. Treatment phases require confirmed payment before starting except emergency cases. Phase deadlines remain their start dates. Medical Freeze means overdue payment and preserves training lock. Emergency treatment continues despite debt. Recovery plus settled current-case invoices, including supplements, permits unlock. Stock assessment must cover all phases using actual stock and verified incoming orders arriving by protocol start.

## Global constraints

- Change BE and write FE integration notes. Existing FE remains read-only.
- Preserve existing invoice/payment verification and stock-ledger consistency.
- Preserve user files currently untracked outside this task.
- No live database changes or deployment during implementation.

## Review focus

- Duplicate invoice issuance and retried verified callbacks must remain idempotent.
- Timely incoming stock can satisfy a plan but cannot be dispensed before receipt.
- Paying debt during ongoing treatment must not unlock training.
- Emergency bypass permits treatment and never marks an invoice paid.
- Older protocols and paid historical records must remain readable.

## Task 1 — Phase billing

- [x] Add regression tests for current-phase invoice notification, phase order, deadline/freeze distinction and emergency bypass.
- [x] Adapt ProtocolPhaseBilling to issue invoices only for clinically available phases after stock approval. Re-evaluate on phase completion and verified payment.
- [x] Provide `hasOutstandingBalance(TreatmentProtocol)` and `paymentGate(TreatmentProtocol, LocalDate)` for recovery checks and DTO mapping. Gates are CLEAR, WAITING_PAYMENT, MEDICAL_FREEZE and EMERGENCY.
- [x] Publish `ProtocolPaymentSettledEvent(Integer protocolId)` from verified invoice payment callback for recovery re-evaluation.

## Task 2 — Whole-protocol stock assessment

- [x] Add regressions for all-phase needs, timely incoming orders, late/insufficient shipments and no premature dispensing.
- [x] Update ProtocolStockServiceImpl to assess actual holds plus verified remaining incoming quantities by protocol start. Missing or late supplies return a request to revise the prescription and notify the vet.
- [x] After stock approval use existing billing methods. Preserve stock receipt, supplement and dispensing guards. Document exact stock states and FE changes.

## Task 3 — Clinical recovery and clearance

- [x] Add persistent Horse.medicalRecoveredAt and idempotent migration.
- [x] Add recovery confirmation API that records clinical recovery after protocols finish, closes the current case with outcome and either unlocks or retains VetLock pending case-specific debt.
- [x] Guard existing unlock entry points with clinical/protocol and payment conditions. Verified payment may unlock only previously confirmed recovery with no new clinical work.
- [x] Notify owner/trainer on lock, assessment conclusion and final clearance. Provide a final current-case summary of protocols, clinical notes and invoice totals through an authorized API.
- [x] Update TreatmentProtocolDTO with payment gate and documented UI actions. Ensure next-phase completion issues the next invoice without pulling its due date forward.

## Verification

- [x] Run `mvn -Dmaven.repo.local=D:\SWP391\Backend\target\maven-repository -o package` after implementations are stable.
- [x] Review affected paths and resolve regressions. Record test counts and remaining deployment requirements in the FE guide.

## Implementation rulings

- Payment-triggered recovery runs AFTER_COMMIT in a new transaction so an invoice write never waits for a horse lock held by recovery reading that invoice. A one-minute retry revisits clinically recovered locked horses after transient failures.
- Recovery confirmation targets the latest noncancelled case. A historical paid case cannot replace the case currently awaiting clearance.
- Every existing lock writer invalidates recorded recovery. Existing generic unlock and legacy record recovery route through the shared clearance guard.
- Existing single purchase-order link per shortage item remains the allocation contract. A selected order must cover the shortfall after existing commitments.
- Source and tests are checked locally. Migrations and deployment are separate authorized release operations.

## Verified result

- Offline Maven package completed with exit code 0; 281 tests, 0 failures, 0 errors, 0 skipped.
- Integrated code review resolved historical-case clearance, legacy unlock bypasses and stock/payment lock ordering.
- git diff --check passed. FE guide and SQL migration are prepared; no live migration or deployment was performed.
