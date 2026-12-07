-- Apply after a verified backup, before running this BE.
SET XACT_ABORT ON;
BEGIN TRANSACTION;
IF COL_LENGTH('dbo.Training_Sessions', 'stopped_by') IS NULL
    ALTER TABLE dbo.Training_Sessions ADD stopped_by VARCHAR(10) NULL;
IF COL_LENGTH('dbo.Training_Sessions', 'stop_case_code') IS NULL
    ALTER TABLE dbo.Training_Sessions ADD stop_case_code VARCHAR(40) NULL;
EXEC sys.sp_executesql N'
IF OBJECT_ID(''dbo.CK_Training_Sessions_stopped_by'', ''C'') IS NULL
    ALTER TABLE dbo.Training_Sessions WITH CHECK ADD CONSTRAINT CK_Training_Sessions_stopped_by
        CHECK (stopped_by IS NULL OR stopped_by IN (''TRAINER'', ''GROOM''));
';
COMMIT;
