-- Run after a verified backup, BEFORE starting this BE version. No legacy readings are backfilled.
SET XACT_ABORT ON;
BEGIN TRANSACTION;
IF COL_LENGTH('dbo.Training_Sessions', 'total_distance_m') IS NULL
    ALTER TABLE dbo.Training_Sessions ADD total_distance_m DECIMAL(10,2) NULL;
IF COL_LENGTH('dbo.Training_Sessions', 'target_speed_kmh') IS NULL
    ALTER TABLE dbo.Training_Sessions ADD target_speed_kmh DECIMAL(5,2) NULL;
IF COL_LENGTH('dbo.Session_Readings', 'segment_no') IS NULL
    ALTER TABLE dbo.Session_Readings ADD segment_no INT NULL;
IF COL_LENGTH('dbo.Session_Readings', 'segment_start_m') IS NULL
    ALTER TABLE dbo.Session_Readings ADD segment_start_m DECIMAL(10,2) NULL;
IF COL_LENGTH('dbo.Session_Readings', 'segment_end_m') IS NULL
    ALTER TABLE dbo.Session_Readings ADD segment_end_m DECIMAL(10,2) NULL;
IF COL_LENGTH('dbo.Session_Readings', 'threshold_exceeded') IS NULL
    ALTER TABLE dbo.Session_Readings ADD threshold_exceeded BIT NULL;
-- Separate batches avoid SQL Server compiling references before the ADD columns executes.
COMMIT;
GO
SET XACT_ABORT ON;
BEGIN TRANSACTION;
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id=OBJECT_ID('dbo.Session_Readings') AND name='UX_Session_Readings_segment')
    CREATE UNIQUE INDEX UX_Session_Readings_segment ON dbo.Session_Readings(session_id,segment_no)
    WHERE segment_no IS NOT NULL;
IF NOT EXISTS (SELECT 1 FROM sys.check_constraints WHERE name='CK_Session_Readings_segment')
    ALTER TABLE dbo.Session_Readings ADD CONSTRAINT CK_Session_Readings_segment CHECK
    (segment_no IS NULL OR (reading_phase='SESSION' AND segment_no BETWEEN 1 AND 9
     AND segment_start_m IS NOT NULL AND segment_end_m IS NOT NULL
     AND segment_start_m >= 0 AND segment_end_m > segment_start_m));
COMMIT;
GO
