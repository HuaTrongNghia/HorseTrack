-- Run AFTER training_distance_segments.sql and training_heart_rate_simulation.sql,
-- BEFORE deploying this BE. Existing null segment_count deliberately means the legacy 3-segment layout.
-- Do not backfill/relabel old readings: their saved distance bounds remain authoritative.
SET XACT_ABORT ON;
BEGIN TRANSACTION;
IF COL_LENGTH('dbo.Training_Sessions', 'segment_count') IS NULL
    ALTER TABLE dbo.Training_Sessions ADD segment_count INT NULL;
EXEC sys.sp_executesql N'
IF OBJECT_ID(''dbo.CK_Training_Sessions_segment_count'', ''C'') IS NULL
    ALTER TABLE dbo.Training_Sessions WITH CHECK ADD CONSTRAINT CK_Training_Sessions_segment_count
        CHECK (segment_count IS NULL OR segment_count IN (3, 9));
IF OBJECT_ID(''dbo.CK_Session_Readings_segment'', ''C'') IS NOT NULL
    ALTER TABLE dbo.Session_Readings DROP CONSTRAINT CK_Session_Readings_segment;
ALTER TABLE dbo.Session_Readings WITH CHECK ADD CONSTRAINT CK_Session_Readings_segment CHECK
    (segment_no IS NULL OR (segment_no BETWEEN 1 AND 9
     AND (reading_phase=''SESSION'' OR (simulated=1 AND reading_phase=''RECOVERY''))
     AND segment_start_m IS NOT NULL AND segment_end_m IS NOT NULL
     AND segment_start_m >= 0 AND segment_end_m > segment_start_m));
';
COMMIT;
