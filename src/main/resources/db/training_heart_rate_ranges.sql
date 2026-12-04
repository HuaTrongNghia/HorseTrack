-- Run after a verified backup, before starting the updated backend.
-- Leave thresholds and alert conclusions on historical measurements intact.
SET XACT_ABORT ON;
BEGIN TRANSACTION;
IF COL_LENGTH('dbo.Training_Plan_Phases', 'min_heart_rate') IS NULL
    ALTER TABLE dbo.Training_Plan_Phases ADD min_heart_rate INT NULL;
IF COL_LENGTH('dbo.Training_Sessions', 'min_heart_rate') IS NULL
    ALTER TABLE dbo.Training_Sessions ADD min_heart_rate INT NULL;
IF COL_LENGTH('dbo.Session_Readings', 'min_heart_rate') IS NULL
    ALTER TABLE dbo.Session_Readings ADD min_heart_rate INT NULL;
IF COL_LENGTH('dbo.Session_Readings', 'max_heart_rate') IS NULL
    ALTER TABLE dbo.Session_Readings ADD max_heart_rate INT NULL;
IF COL_LENGTH('dbo.Session_Readings', 'alert_reason_codes') IS NULL
    ALTER TABLE dbo.Session_Readings ADD alert_reason_codes VARCHAR(64) NULL;
IF COL_LENGTH('dbo.Session_Readings', 'threshold_exceeded') IS NULL
    ALTER TABLE dbo.Session_Readings ADD threshold_exceeded BIT NULL;
COMMIT;
GO
