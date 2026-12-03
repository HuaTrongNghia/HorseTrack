# Notifications, stalls and distance training implementation plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task.

**Goal:** Implement the nine approved BE requirements and document FE integration.
**Architecture:** Extend current Spring services, retain SQL Server history, use additive DTO/schema fields and transactional updates. Independent modules can be implemented in parallel with exclusive file ownership; integrate and review all changes before completion.
**Tech Stack:** Java 21, Spring Boot 3.3, JPA, SQL Server, JUnit/Mockito, Maven offline cache.
**Spec:** docs/superpowers/specs/2026-12-03-notifications-stalls-distance-training-design.md (approved by user 2026-12-03).

## Global constraints
- BE only; FE read-only, supply integration notes.
- No production deployment or database mutation.
- Preserve completed work/history and existing local deployment document changes.
- HLV may adjust and resume immediately without recovery; medical lock still blocks.

## Review focus
- Attachment bytes survive resubmission without changing rejected-history files (task 1).
- Concurrent stall move/completion cannot give old Groom new ownership (task 2).
- Repeat threshold crossing ignores recovery from the earlier pause (task 4).
- Mid-session distance adjustment preserves finished segment boundaries (task 4).
- Legacy sessions remain readable/completable without invented segments (task 4).

## Task 1: Registration and notifications
Files: horse/service/HorseServiceImpl.java, RegistrationAttachmentService.java; notification service/controller/entity/schema; new tests for resubmission and notification access.
Interfaces: add carryForward(HorseRegistration from, HorseRegistration to), notification detail(Long id); existing push signatures unchanged.
- [x] Write failing tests for manager notifications, attachment bytes/history, full message and detail ownership; run targeted tests.
- [x] Implement minimal service/controller changes, additive SQL full-message migration.
- [x] Run targeted tests and inspect resulting diff.

## Task 2: Stall transfer and handover
Files: new horse/service/HorseStallTransferService.java and controller/DTO; horse/stall/care repositories; care and nutrition read scope only as needed.
Interfaces: PUT /api/v1/horses/{horseId}/stall with stallId, groomId, note; result includes old/new stall and transferred task count. Manager only.
- [x] Write failing tests for valid transfer, dirty/occupied/wrong-zone validation, preserving completed tasks and transferring all open task payloads.
- [x] Implement locks, atomic handover, notification/audit and Groom read scope.
- [x] Run targeted tests and inspect diff.

## Task 3: Guides, completion and owner evaluation
Files: training/service/PlanTypeGuide.java, impl/TrainingExecutionServiceImpl.java, new guide update service/controller/DTO; tests and OwnerTrainingServiceImpl only if needed.
Interfaces: PUT /api/v1/training-plans/{planId}/guide accepts customSummary/customSteps for all types; no fixed minute copy. Completion/evaluation pushes owner notifications.
- [x] Write failing tests for custom built-in guides, minute-free defaults, owner notifications/evaluation visibility.
- [x] Implement service behavior with current access guards and retained medical lock.
- [x] Run targeted tests and inspect diff.

## Task 4: Three segments and immediate trainer decisions
Files: training/entity TrainingSession/SessionReading, DTOs, SessionMonitorService/SessionReadingView; new SessionDistanceTracking helper; relevant DTO mapper sites; SQL migration.
Interfaces: reading request segmentNo 1..3; response totalDistanceM, segment boundaries and monitoringStatus; resume accepts no recovery. Segment snapshot fields nullable for old sessions.
- [x] Write failing tests for thirds, rounding, ordering/duplicates, remaining-distance redistribution, repeat alerts, resume without recovery and VetLock.
- [x] Add schema fields, validated segment writes, deterministic current-state derivation, immediate adjustment/resume and mapper coverage.
- [x] Enforce full three segments on completing newly tracked sessions, retain old session behavior.
- [x] Run targeted tests and inspect diff.

## Task 5: Integration and verification
- [x] Run all tests and package: mvn '-Dmaven.repo.local=D:\SWP391\Backend\target\maven-repository' -o -q package.
- [x] Review all changed BE code against the approved design; fix defects and rerun affected checks.
- [x] Write docs/FE_SYNC_2026-12-03_NOTIFICATIONS_TRAINING.md with precise payloads/routes, modal and timestamp precedence rules, retained attachment IDs and owner evaluation display.
- [x] Verify FE unchanged, no production mutation, and report local test evidence plus SQL/FE work remaining.

## Execution ledger
- User approved full design and proposed scope of adjustments (current remainder + unstarted sessions in phase).
- Ruling: execute independent tasks with exclusive file ownership in the existing user workspace, use a dedicated codex branch if permitted; do not relocate user changes or share Maven output across simultaneous builds.

- Final verification 04/12/2026: full Maven package passed, 71 tests / 17 classes, zero failures/errors/skips. Static review passed after attachment lock and legacy measurement ordering fixes. SQL Server migration and lock contention remain unexecuted on live DB. Frontend files untouched. Changes remain local on codex/notifications-stalls-distance-training.
