# Tournament rules, heart rate and owner decisions implementation plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans. Independent modules have exclusive file ownership; root integrates and reviews.

**Goal:** Implement approved BE rules for meaningful input, prizes/capacity, heart-rate ranges, immediate trainer assignment and owner race choices.
**Architecture:** Extend existing Spring services and DTOs; additive SQL Server migrations preserve historical values. Use the current slot allocator and notifications rather than a second workflow.
**Tech Stack:** Java 21, Spring Boot 3.3, JPA/SQL Server, JUnit/Mockito, offline Maven cache.
**Spec:** docs/superpowers/specs/2026-12-04-tournament-rules-trainer-owner-decisions-design.md (approved 04/12/2026).

## Global constraints
- BE only; FE read-only and integration notes. No production deployment or migration in this local implementation.
- Preserve legacy slots=1/2, max HR=40/60, stored alert decisions and rejected proposal history.
- Names use agreed heuristics, not semantic AI. Each reward >= fee*5 and strictly descending by rank; prize count <= max slots.
- Low alert iff HR < minHR-5, high alert iff HR > maxHR. Immediate resume decision retained.
- Owner has 2 days capped by registration close to KEEP/CHANGE/CANCEL after trainer rejection, retaining the held slot.

## Review focus
- Unicode/name normalization and valid addresses/brands must not be rejected.
- Concurrent assignment cannot exceed five horses or revive an old pending request.
- Owner CHANGE cannot promote waitlist or leave two active entries; predecessor opinion/history must survive.
- New HR policy cannot retroactively change an old recorded alert conclusion.
- Schema migration must work with legacy capacity and status constraints.

## Task 1: Input and tournament rules
Files: new common/validation/DisplayNameRules.java; tournament create/detail/list DTOs, ExternalCompetition, TournamentService/RaceMapper fields; supplier DTO/service; own SQL tournament_rules.sql.
Interface: DisplayNameRules.normalize(String value, String label, int maxLength) returns normalized validated text. minSlots default3, slots existing maximum. Supplier API omits contactEmail, leaves DB history.
- [x] Write failing tests for valid Vietnamese/brands/addresses, 00whdf/numbers/symbols/repetition and supplier email omission.
- [x] Write failing tests for fee*5 per rank, strict prize ordering, count<=slots, min/maxSlots and publication checks.
- [x] Implement shared policy and service validation, preserve existing duplicate/date/eligibility guards.
- [x] Run targeted tests and review all callers/schema fields.

## Task 2: Heart-rate lower bound
Files: training DTOs/entities, SessionMonitorService/SessionReadingView/TrainingPlanPhases and mapper sites, SQL training_heart_rate_ranges.sql.
Interfaces: minHeartRate alongside maxHeartRate throughout; new readings snapshot lower bound/alert reasons as needed, flags remain authoritative for history.
- [x] Write failing boundary tests for min60:54 alert/55 normal, max180:180 normal/181 alert; recovery and history.
- [x] Implement phase/session lower thresholds, valid pair checks, DTO maps and resume/future-session synchronization.
- [x] Add additive nullable migration and run targeted tests.

## Task 3: Owner choices after trainer rejection
Files: tournament CompetitionEntry, RaceProposalService/controller, RaceSlotAllocator/Mapper/deadline worker/repositories/dossier, new OwnerRaceDecisionDTO; SQL race_owner_review.sql.
Interfaces: OWNER_REVIEW holding/active/in-stage; PUT /race-proposals/{id}/owner-decision {action,horseId}; successor replacesEntryId. Existing trainer approval/vet/payment behavior retained.
- [x] Write failing KEEP/CHANGE/CANCEL/access/expiry/capacity/history tests.
- [x] Implement state transition, atomic seat transfer without waitlist promotion, owner timeout and notification labels.
- [x] Preserve legacy complaint flow but reject over-capacity restoration.
- [x] Add status/index migration and run targeted tests.

## Task 4: Immediate trainer assignment (root)
Files: HorseServiceImpl, AssignmentRequestWriter/DecisionService/controller, tests, SQL trainer_assignment_immediate.sql.
Interfaces: existing manager assign/release endpoints apply immediately; pending trainer request paths retired, Groom zone confirmations unchanged.
- [x] Write failing tests for direct effect, old/new/manager bells, five-horse guard, open-plan rejection and stale request denial.
- [x] Implement consistent user-before-horse lock sequence, immediate writes, notifications and pending cleanup.
- [x] Run targeted tests and review old callers.

## Task 5: Integrate, review, verify
- [x] Serialize Maven builds across agents; use mvn '-Dmaven.repo.local=D:\SWP391\Backend\target\maven-repository' -o -q package.
- [x] Conduct independent review, fix defects and rerun affected/full checks.
- [x] Write docs/FE_SYNC_2026-12-04_BUSINESS_RULES.md with exact request/response changes, legacy behavior and required migrations.
- [x] Confirm FE unchanged, secrets absent, no production changes, report verified results.

## Execution ledger
- 04/12/2026: user explicitly approved and requested implementation; no further design approval required.
- Base a871122 on local test; preserve unrelated files and create isolated codex branch for this implementation.

- Final verification 04/12/2026: fresh Maven package succeeded; 139 tests across 27 classes, zero failures/errors/skips. Independent review's medical-lock/horse-replacement race fixed with regression tests and re-reviewed. JSON enum input returns 400; retired trainer request creators rejected. FE unchanged; SQL migration and live concurrency have not been run on SQL Server. No push or production deployment.
