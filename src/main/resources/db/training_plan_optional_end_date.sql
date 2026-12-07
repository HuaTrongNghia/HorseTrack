-- Start-only training plans. Existing finite plans and their stored dates are preserved.
-- Apply manually with the release; this file is not executed by the application.
IF EXISTS (
    SELECT 1 FROM sys.columns
    WHERE object_id = OBJECT_ID(N'dbo.Training_Plans')
      AND name = N'end_date' AND is_nullable = 0
)
BEGIN
    ALTER TABLE dbo.Training_Plans ALTER COLUMN end_date DATE NULL;
END;
