-- Apply after DATABASE_tournament_flow5.sql and before deploying the new race proposal code.
-- Preserves historical decisions and released seats.
SET XACT_ABORT ON;
SET ANSI_NULLS ON;
SET ANSI_PADDING ON;
SET ANSI_WARNINGS ON;
SET ARITHABORT ON;
SET CONCAT_NULL_YIELDS_NULL ON;
SET QUOTED_IDENTIFIER ON;
SET NUMERIC_ROUNDABORT OFF;

BEGIN TRANSACTION;

IF COL_LENGTH('dbo.Competition_Entries', 'replaces_entry_id') IS NULL
    ALTER TABLE dbo.Competition_Entries ADD replaces_entry_id INT NULL;
IF OBJECT_ID('dbo.FK_CE_replaces_entry', 'F') IS NULL
    EXEC(N'ALTER TABLE dbo.Competition_Entries WITH CHECK ADD CONSTRAINT FK_CE_replaces_entry
        FOREIGN KEY (replaces_entry_id) REFERENCES dbo.Competition_Entries (entry_id)');

IF OBJECT_ID('dbo.CHK_Entry_Status', 'C') IS NOT NULL
    ALTER TABLE dbo.Competition_Entries DROP CONSTRAINT CHK_Entry_Status;
ALTER TABLE dbo.Competition_Entries WITH CHECK ADD CONSTRAINT CHK_Entry_Status CHECK (registration_status IN (
    'WAITLISTED', 'WAITING_TRAINER', 'OWNER_REVIEW', 'OWNER_EXPIRED', 'TRAINER_REJECTED', 'TRAINER_EXPIRED',
    'WAITING_VET_EXAM', 'VET_FAILED', 'VET_EXPIRED', 'WAITING_PAYMENT', 'PAYMENT_EXPIRED',
    'REGISTERED', 'RESULT_RECORDED', 'CANCELLED', 'INELIGIBLE', 'NO_SLOT'));

DROP INDEX IF EXISTS UX_CE_owner_active ON dbo.Competition_Entries;
CREATE UNIQUE INDEX UX_CE_owner_active ON dbo.Competition_Entries (competition_id, owner_id)
    WHERE registration_status IN ('WAITLISTED', 'WAITING_TRAINER', 'OWNER_REVIEW', 'WAITING_VET_EXAM', 'WAITING_PAYMENT', 'REGISTERED');

DROP INDEX IF EXISTS UX_CE_horse_active ON dbo.Competition_Entries;
CREATE UNIQUE INDEX UX_CE_horse_active ON dbo.Competition_Entries (competition_id, horse_id)
    WHERE registration_status IN ('WAITLISTED', 'WAITING_TRAINER', 'OWNER_REVIEW', 'WAITING_VET_EXAM', 'WAITING_PAYMENT', 'REGISTERED');

COMMIT TRANSACTION;
