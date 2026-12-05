-- HorseTrack: đồng bộ database cho BE bản 04/12/2026.
-- Chạy bằng SSMS/Azure Data Studio, chọn database EquineCareDB.
-- DỪNG BACKEND trước khi chạy; khởi động lại sau khi có MIGRATION_SUCCESS.
-- Chỉ chạy toàn bộ file. Không cần SQLCMD mode. Không sửa/xóa dữ liệu lịch sử.
-- Thay đổi nghiệp vụ: đóng yêu cầu xác nhận HLV cũ; chuyển/gom việc CLEAN đang mở;
-- tạo việc dọn và chuông cho chuồng trống cần dọn có nhân viên hợp lệ.
-- Không bao gồm tính năng tạo chuồng mới (tính năng đó không cần migration).
SET NOCOUNT ON;
SET XACT_ABORT ON;
SET ANSI_NULLS ON;
SET QUOTED_IDENTIFIER ON;
SET ANSI_PADDING ON;
SET ANSI_WARNINGS ON;
SET ARITHABORT ON;
SET CONCAT_NULL_YIELDS_NULL ON;
SET NUMERIC_ROUNDABORT OFF;
SET IMPLICIT_TRANSACTIONS OFF;

IF DB_NAME() <> N'EquineCareDB'
    THROW 51000, N'Chọn đúng database EquineCareDB rồi chạy lại toàn bộ file.', 1;
IF @@TRANCOUNT <> 0
    THROW 51000, N'Kết nối đang có transaction mở. Dùng một cửa sổ query mới để chạy file.', 1;

-- NULL = dùng thư mục backup mặc định của SQL Server.
-- Nếu server không có mặc định: nhập đường dẫn TRÊN SERVER, ví dụ /var/opt/mssql/data/.
-- Không nhập đường dẫn ổ D: trên máy cá nhân cho SQL Server chạy Linux.
DECLARE @BackupDirectory NVARCHAR(4000) = NULL;
DECLARE @BackupPath NVARCHAR(4000);
DECLARE @BackupName NVARCHAR(200) = N'EquineCareDB_pre_sync_'
    + CONVERT(NVARCHAR(8), GETDATE(), 112) + N'_'
    + REPLACE(CONVERT(NVARCHAR(8), GETDATE(), 108), N':', N'') + N'_'
    + LEFT(REPLACE(CONVERT(NVARCHAR(36), NEWID()), N'-', N''), 8) + N'.bak';

BEGIN TRY
    IF EXISTS (
        SELECT 1 FROM (VALUES
            (N'External_Competitions'), (N'Training_Plan_Phases'), (N'Training_Sessions'),
            (N'Session_Readings'), (N'Competition_Entries'), (N'Assignment_Requests'),
            (N'Daily_Tasks'), (N'Horses'), (N'Stalls'), (N'Groom_Profiles'),
            (N'Users'), (N'App_Notifications')
        ) required(table_name)
        WHERE OBJECT_ID(N'dbo.' + required.table_name, N'U') IS NULL
    )
        THROW 51000, N'Thiếu bảng nền tảng. Cần database của bản a871122 và luồng thi đấu 5 trước khi chạy.', 1;

    SET @BackupDirectory = COALESCE(NULLIF(LTRIM(RTRIM(@BackupDirectory)), N''),
        CAST(SERVERPROPERTY('InstanceDefaultBackupPath') AS NVARCHAR(4000)));
    IF NULLIF(LTRIM(RTRIM(@BackupDirectory)), N'') IS NULL
        THROW 51000, N'Chưa xác định được thư mục backup. Điền @BackupDirectory bằng thư mục SQL Server có quyền ghi.', 1;
    SET @BackupPath = @BackupDirectory
        + CASE WHEN RIGHT(@BackupDirectory, 1) IN (N'/', N'\') THEN N''
               WHEN CHARINDEX(N'/', @BackupDirectory) > 0 THEN N'/' ELSE N'\' END
        + @BackupName;

    BACKUP DATABASE [EquineCareDB] TO DISK = @BackupPath WITH COPY_ONLY, CHECKSUM;
    RESTORE VERIFYONLY FROM DISK = @BackupPath WITH CHECKSUM;
    SELECT N'BACKUP_VERIFIED' AS step, @BackupPath AS backup_path_on_server;

    -- Các migration con có transaction riêng; transaction ngoài chỉ COMMIT khi tất cả thành công.
    BEGIN TRANSACTION;

    -- BEGIN embedded: tournament_rules.sql
    EXEC sys.sp_executesql N'-- Run after a verified backup, before deploying the tournament rules.
SET XACT_ABORT ON;
BEGIN TRANSACTION;

IF COL_LENGTH(''dbo.External_Competitions'', ''min_slots'') IS NULL
    ALTER TABLE dbo.External_Competitions ADD min_slots INT NULL;

-- Compile after the column exists. Keep legacy capacities of one or two as-is.
EXEC(N''UPDATE dbo.External_Competitions
       SET min_slots = CASE WHEN slots < 3 THEN slots ELSE 3 END
       WHERE min_slots IS NULL;'');

COMMIT;
';
    PRINT N'APPLIED: tournament_rules.sql';
    -- END embedded: tournament_rules.sql

    -- BEGIN embedded: training_heart_rate_ranges.sql
    EXEC sys.sp_executesql N'-- Run after a verified backup, before starting the updated backend.
-- Leave thresholds and alert conclusions on historical measurements intact.
SET XACT_ABORT ON;
BEGIN TRANSACTION;
IF COL_LENGTH(''dbo.Training_Plan_Phases'', ''min_heart_rate'') IS NULL
    ALTER TABLE dbo.Training_Plan_Phases ADD min_heart_rate INT NULL;
IF COL_LENGTH(''dbo.Training_Sessions'', ''min_heart_rate'') IS NULL
    ALTER TABLE dbo.Training_Sessions ADD min_heart_rate INT NULL;
IF COL_LENGTH(''dbo.Session_Readings'', ''min_heart_rate'') IS NULL
    ALTER TABLE dbo.Session_Readings ADD min_heart_rate INT NULL;
IF COL_LENGTH(''dbo.Session_Readings'', ''max_heart_rate'') IS NULL
    ALTER TABLE dbo.Session_Readings ADD max_heart_rate INT NULL;
IF COL_LENGTH(''dbo.Session_Readings'', ''alert_reason_codes'') IS NULL
    ALTER TABLE dbo.Session_Readings ADD alert_reason_codes VARCHAR(64) NULL;
IF COL_LENGTH(''dbo.Session_Readings'', ''threshold_exceeded'') IS NULL
    ALTER TABLE dbo.Session_Readings ADD threshold_exceeded BIT NULL;
COMMIT;
';
    PRINT N'APPLIED: training_heart_rate_ranges.sql';
    -- END embedded: training_heart_rate_ranges.sql

    -- BEGIN embedded: race_owner_review.sql
    EXEC sys.sp_executesql N'-- Apply after DATABASE_tournament_flow5.sql and before deploying the new race proposal code.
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

IF COL_LENGTH(''dbo.Competition_Entries'', ''replaces_entry_id'') IS NULL
    ALTER TABLE dbo.Competition_Entries ADD replaces_entry_id INT NULL;
IF OBJECT_ID(''dbo.FK_CE_replaces_entry'', ''F'') IS NULL
    EXEC(N''ALTER TABLE dbo.Competition_Entries WITH CHECK ADD CONSTRAINT FK_CE_replaces_entry
        FOREIGN KEY (replaces_entry_id) REFERENCES dbo.Competition_Entries (entry_id)'');

IF OBJECT_ID(''dbo.CHK_Entry_Status'', ''C'') IS NOT NULL
    ALTER TABLE dbo.Competition_Entries DROP CONSTRAINT CHK_Entry_Status;
ALTER TABLE dbo.Competition_Entries WITH CHECK ADD CONSTRAINT CHK_Entry_Status CHECK (registration_status IN (
    ''WAITLISTED'', ''WAITING_TRAINER'', ''OWNER_REVIEW'', ''OWNER_EXPIRED'', ''TRAINER_REJECTED'', ''TRAINER_EXPIRED'',
    ''WAITING_VET_EXAM'', ''VET_FAILED'', ''VET_EXPIRED'', ''WAITING_PAYMENT'', ''PAYMENT_EXPIRED'',
    ''REGISTERED'', ''RESULT_RECORDED'', ''CANCELLED'', ''INELIGIBLE'', ''NO_SLOT''));

DROP INDEX IF EXISTS UX_CE_owner_active ON dbo.Competition_Entries;
CREATE UNIQUE INDEX UX_CE_owner_active ON dbo.Competition_Entries (competition_id, owner_id)
    WHERE registration_status IN (''WAITLISTED'', ''WAITING_TRAINER'', ''OWNER_REVIEW'', ''WAITING_VET_EXAM'', ''WAITING_PAYMENT'', ''REGISTERED'');

DROP INDEX IF EXISTS UX_CE_horse_active ON dbo.Competition_Entries;
CREATE UNIQUE INDEX UX_CE_horse_active ON dbo.Competition_Entries (competition_id, horse_id)
    WHERE registration_status IN (''WAITLISTED'', ''WAITING_TRAINER'', ''OWNER_REVIEW'', ''WAITING_VET_EXAM'', ''WAITING_PAYMENT'', ''REGISTERED'');

COMMIT TRANSACTION;
';
    PRINT N'APPLIED: race_owner_review.sql';
    -- END embedded: race_owner_review.sql

    -- BEGIN embedded: trainer_assignment_immediate.sql
    EXEC sys.sp_executesql N'-- Run before deploying immediate trainer assignments; retain historical requests.
SET XACT_ABORT ON;
BEGIN TRANSACTION;
IF OBJECT_ID(N''dbo.Assignment_Requests'',N''U'') IS NOT NULL
BEGIN
    UPDATE dbo.Assignment_Requests
    SET status=''CANCELLED'',
        decided_at=COALESCE(decided_at,SYSDATETIME()),
        reject_reason=COALESCE(reject_reason,N''Phân công HLV được quản lý áp dụng trực tiếp; yêu cầu xác nhận cũ không còn hiệu lực.'')
    WHERE status=''PENDING'' AND request_type IN (''TRAINER_HORSE'',''TRAINER_RELEASE'');
END;
COMMIT;
';
    PRINT N'APPLIED: trainer_assignment_immediate.sql';
    -- END embedded: trainer_assignment_immediate.sql

    -- BEGIN embedded: automatic_stall_cleaning.sql
    EXEC sys.sp_executesql N'-- SQL Server. Back up database and stop BE before running; deploy matching code after success.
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

IF EXISTS (SELECT 1 FROM sys.columns WHERE object_id = OBJECT_ID(N''dbo.Daily_Tasks'')
           AND name = N''horse_id'' AND is_nullable = 0)
    ALTER TABLE dbo.Daily_Tasks ALTER COLUMN horse_id INT NULL;

IF NOT EXISTS (SELECT 1 FROM sys.check_constraints WHERE name = N''CK_DT_stall_cleaning_subject''
               AND parent_object_id = OBJECT_ID(N''dbo.Daily_Tasks''))
    ALTER TABLE dbo.Daily_Tasks WITH CHECK ADD CONSTRAINT CK_DT_stall_cleaning_subject
        CHECK (horse_id IS NOT NULL OR (task_type = ''CLEAN'' AND stall_id IS NOT NULL));

-- Keep old manual CLEAN tasks executable at their original stall, independently of the horse.
UPDATE t SET stall_id = COALESCE(t.stall_id, h.stall_id)
FROM dbo.Daily_Tasks t LEFT JOIN dbo.Horses h ON h.horse_id = t.horse_id
WHERE t.task_type = ''CLEAN'' AND t.status IN (''TODO'', ''IN_PROGRESS'') AND t.stall_id IS NULL;

UPDATE dbo.Daily_Tasks SET horse_id = NULL
WHERE task_type = ''CLEAN'' AND status IN (''TODO'', ''IN_PROGRESS'') AND stall_id IS NOT NULL;

;WITH ranked AS (
    SELECT task_id, ROW_NUMBER() OVER (PARTITION BY stall_id ORDER BY task_id DESC) AS rn
    FROM dbo.Daily_Tasks WHERE task_type = ''CLEAN'' AND horse_id IS NULL
        AND stall_id IS NOT NULL AND status IN (''TODO'', ''IN_PROGRESS'')
)
UPDATE t SET status = ''SKIPPED''
FROM dbo.Daily_Tasks t JOIN ranked r ON r.task_id = t.task_id WHERE r.rn > 1;

DECLARE @now DATETIME2 = SYSDATETIME();
DECLARE @created TABLE (task_id INT, groom_id INT, stall_id INT);

INSERT dbo.Daily_Tasks (horse_id, groom_id, task_type, scheduled_time, task_date, title, stall_id,
                       status, instructions, is_medical_diet, created_at)
OUTPUT inserted.task_id, inserted.groom_id, inserted.stall_id INTO @created
SELECT NULL, cleaner.user_id, ''CLEAN'', CAST(@now AS TIME), CAST(@now AS DATE),
       N''Dọn chuồng '' + s.stall_code, s.stall_id, ''TODO'',
       N''Vệ sinh chuồng trống và xác nhận hoàn thành trong Việc hôm nay.'', 0, @now
FROM dbo.Stalls s
CROSS APPLY (
    SELECT TOP (1) u.user_id FROM dbo.Groom_Profiles gp JOIN dbo.Users u ON u.user_id = gp.user_id
    WHERE LOWER(LTRIM(RTRIM(gp.assigned_barn_zone))) = LOWER(LTRIM(RTRIM(s.barn_zone)))
        AND u.role_name = ''Groom'' AND u.is_active = 1 AND u.email_verified_at IS NOT NULL
    ORDER BY u.user_id
) cleaner
WHERE s.clean_status = ''NEEDS_CLEANING''
    AND NOT EXISTS (SELECT 1 FROM dbo.Horses h WHERE h.stall_id = s.stall_id)
    AND NOT EXISTS (SELECT 1 FROM dbo.Daily_Tasks t WHERE t.stall_id = s.stall_id
        AND t.task_type = ''CLEAN'' AND t.status IN (''TODO'', ''IN_PROGRESS''));

INSERT dbo.App_Notifications (user_id, purpose, title, message, link, is_read, created_at)
SELECT c.groom_id, ''STALL_CLEANING_ASSIGNED'', N''Việc mới: Dọn chuồng '' + s.stall_code,
       N''Bạn được giao dọn chuồng trống '' + s.stall_code + N'' trong Việc hôm nay.'', ''/groom'', 0, @now
FROM @created c JOIN dbo.Stalls s ON s.stall_id = c.stall_id;

COMMIT;

-- Resolve these zones by assigning an active, confirmed Groom before use.
SELECT s.stall_id, s.stall_code, s.barn_zone AS zone_without_cleaning_task
FROM dbo.Stalls s
WHERE s.clean_status = ''NEEDS_CLEANING''
    AND NOT EXISTS (SELECT 1 FROM dbo.Horses h WHERE h.stall_id = s.stall_id)
    AND NOT EXISTS (SELECT 1 FROM dbo.Daily_Tasks t WHERE t.stall_id = s.stall_id
        AND t.task_type = ''CLEAN'' AND t.status IN (''TODO'', ''IN_PROGRESS''));
';
    PRINT N'APPLIED: automatic_stall_cleaning.sql';
    -- END embedded: automatic_stall_cleaning.sql

    DECLARE @Expected TABLE (table_name SYSNAME, column_name SYSNAME);
    INSERT @Expected VALUES
        (N'External_Competitions', N'min_slots'),
        (N'Training_Plan_Phases', N'min_heart_rate'),
        (N'Training_Sessions', N'min_heart_rate'),
        (N'Session_Readings', N'min_heart_rate'),
        (N'Session_Readings', N'max_heart_rate'),
        (N'Session_Readings', N'alert_reason_codes'),
        (N'Session_Readings', N'threshold_exceeded'),
        (N'Competition_Entries', N'replaces_entry_id');
    IF EXISTS (SELECT 1 FROM @Expected WHERE COL_LENGTH(N'dbo.' + table_name, column_name) IS NULL)
        THROW 51000, N'Còn thiếu cột sau migration; rollback toàn bộ thay đổi.', 1;
    IF NOT EXISTS (SELECT 1 FROM sys.columns WHERE object_id = OBJECT_ID(N'dbo.Daily_Tasks')
                   AND name = N'horse_id' AND is_nullable = 1)
        THROW 51000, N'Daily_Tasks.horse_id chưa cho phép NULL; rollback toàn bộ thay đổi.', 1;
    IF @@TRANCOUNT <> 1
        THROW 51000, N'Transaction không cân bằng; không xác nhận migration.', 1;

    COMMIT TRANSACTION;
    SELECT N'MIGRATION_SUCCESS' AS result, @BackupPath AS verified_backup_path_on_server;
    SELECT table_name, column_name, COL_LENGTH(N'dbo.' + table_name, column_name) AS column_bytes
    FROM @Expected ORDER BY table_name, column_name;
    PRINT N'Hoàn tất. Có thể khởi động lại Backend và tải lại Giải đấu, Giáo án/buổi tập.';
END TRY
BEGIN CATCH
    IF XACT_STATE() <> 0 ROLLBACK TRANSACTION;
    SELECT N'MIGRATION_FAILED' AS result, ERROR_NUMBER() AS error_number,
           ERROR_MESSAGE() AS error_message, @BackupPath AS backup_path_on_server;
    THROW;
END CATCH;
