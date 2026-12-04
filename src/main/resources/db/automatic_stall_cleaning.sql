-- SQL Server. Back up database and stop BE before running; deploy matching code after success.
-- Safe to rerun: existing tasks/history remain; no duplicate backfill tasks or bells.
SET XACT_ABORT ON;
SET ANSI_NULLS ON;
SET QUOTED_IDENTIFIER ON;
SET ANSI_WARNINGS ON;
SET ANSI_PADDING ON;
SET CONCAT_NULL_YIELDS_NULL ON;
SET ARITHABORT ON;
SET NUMERIC_ROUNDABORT OFF;
BEGIN TRANSACTION;

IF EXISTS (SELECT 1 FROM sys.columns WHERE object_id = OBJECT_ID(N'dbo.Daily_Tasks')
           AND name = N'horse_id' AND is_nullable = 0)
    ALTER TABLE dbo.Daily_Tasks ALTER COLUMN horse_id INT NULL;

IF NOT EXISTS (SELECT 1 FROM sys.check_constraints WHERE name = N'CK_DT_stall_cleaning_subject'
               AND parent_object_id = OBJECT_ID(N'dbo.Daily_Tasks'))
    ALTER TABLE dbo.Daily_Tasks WITH CHECK ADD CONSTRAINT CK_DT_stall_cleaning_subject
        CHECK (horse_id IS NOT NULL OR (task_type = 'CLEAN' AND stall_id IS NOT NULL));

-- Keep old manual CLEAN tasks executable at their original stall, independently of the horse.
UPDATE t SET stall_id = COALESCE(t.stall_id, h.stall_id)
FROM dbo.Daily_Tasks t LEFT JOIN dbo.Horses h ON h.horse_id = t.horse_id
WHERE t.task_type = 'CLEAN' AND t.status IN ('TODO', 'IN_PROGRESS') AND t.stall_id IS NULL;

UPDATE dbo.Daily_Tasks SET horse_id = NULL
WHERE task_type = 'CLEAN' AND status IN ('TODO', 'IN_PROGRESS') AND stall_id IS NOT NULL;

;WITH ranked AS (
    SELECT task_id, ROW_NUMBER() OVER (PARTITION BY stall_id ORDER BY task_id DESC) AS rn
    FROM dbo.Daily_Tasks WHERE task_type = 'CLEAN' AND horse_id IS NULL
        AND stall_id IS NOT NULL AND status IN ('TODO', 'IN_PROGRESS')
)
UPDATE t SET status = 'SKIPPED'
FROM dbo.Daily_Tasks t JOIN ranked r ON r.task_id = t.task_id WHERE r.rn > 1;

DECLARE @now DATETIME2 = SYSDATETIME();
DECLARE @created TABLE (task_id INT, groom_id INT, stall_id INT);

INSERT dbo.Daily_Tasks (horse_id, groom_id, task_type, scheduled_time, task_date, title, stall_id,
                       status, instructions, is_medical_diet, created_at)
OUTPUT inserted.task_id, inserted.groom_id, inserted.stall_id INTO @created
SELECT NULL, cleaner.user_id, 'CLEAN', CAST(@now AS TIME), CAST(@now AS DATE),
       N'Dọn chuồng ' + s.stall_code, s.stall_id, 'TODO',
       N'Vệ sinh chuồng trống và xác nhận hoàn thành trong Việc hôm nay.', 0, @now
FROM dbo.Stalls s
CROSS APPLY (
    SELECT TOP (1) u.user_id FROM dbo.Groom_Profiles gp JOIN dbo.Users u ON u.user_id = gp.user_id
    WHERE LOWER(LTRIM(RTRIM(gp.assigned_barn_zone))) = LOWER(LTRIM(RTRIM(s.barn_zone)))
        AND u.role_name = 'Groom' AND u.is_active = 1 AND u.email_verified_at IS NOT NULL
    ORDER BY u.user_id
) cleaner
WHERE s.clean_status = 'NEEDS_CLEANING'
    AND NOT EXISTS (SELECT 1 FROM dbo.Horses h WHERE h.stall_id = s.stall_id)
    AND NOT EXISTS (SELECT 1 FROM dbo.Daily_Tasks t WHERE t.stall_id = s.stall_id
        AND t.task_type = 'CLEAN' AND t.status IN ('TODO', 'IN_PROGRESS'));

INSERT dbo.App_Notifications (user_id, purpose, title, message, link, is_read, created_at)
SELECT c.groom_id, 'STALL_CLEANING_ASSIGNED', N'Việc mới: Dọn chuồng ' + s.stall_code,
       N'Bạn được giao dọn chuồng trống ' + s.stall_code + N' trong Việc hôm nay.', '/groom', 0, @now
FROM @created c JOIN dbo.Stalls s ON s.stall_id = c.stall_id;

COMMIT;

-- Resolve these zones by assigning an active, confirmed Groom before use.
SELECT s.stall_id, s.stall_code, s.barn_zone AS zone_without_cleaning_task
FROM dbo.Stalls s
WHERE s.clean_status = 'NEEDS_CLEANING'
    AND NOT EXISTS (SELECT 1 FROM dbo.Horses h WHERE h.stall_id = s.stall_id)
    AND NOT EXISTS (SELECT 1 FROM dbo.Daily_Tasks t WHERE t.stall_id = s.stall_id
        AND t.task_type = 'CLEAN' AND t.status IN ('TODO', 'IN_PROGRESS'));
