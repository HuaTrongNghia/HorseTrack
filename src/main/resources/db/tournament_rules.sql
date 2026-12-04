-- Run after a verified backup, before deploying the tournament rules.
SET XACT_ABORT ON;
BEGIN TRANSACTION;

IF COL_LENGTH('dbo.External_Competitions', 'min_slots') IS NULL
    ALTER TABLE dbo.External_Competitions ADD min_slots INT NULL;

-- Compile after the column exists. Keep legacy capacities of one or two as-is.
EXEC(N'UPDATE dbo.External_Competitions
       SET min_slots = CASE WHEN slots < 3 THEN slots ELSE 3 END
       WHERE min_slots IS NULL;');

COMMIT;
