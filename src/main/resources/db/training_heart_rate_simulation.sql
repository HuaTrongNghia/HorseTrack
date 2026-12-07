-- Chạy sau khi sao lưu, TRƯỚC khi bật bản BE này.
-- Mô phỏng nhịp tim và cảnh báo khi tập: cột theo dõi phiên mô phỏng, bảng cảnh báo gửi HLV và bảng điều chỉnh giáo án.
-- Chạy lại an toàn: giữ dữ liệu, tạo lại index/check phù hợp khi cần.
SET NOCOUNT ON;
SET XACT_ABORT ON;
SET ANSI_NULLS ON;
SET ANSI_PADDING ON;
SET ANSI_WARNINGS ON;
SET ARITHABORT ON;
SET CONCAT_NULL_YIELDS_NULL ON;
SET QUOTED_IDENTIFIER ON;
SET NUMERIC_ROUNDABORT OFF;

BEGIN TRAN;

IF COL_LENGTH('dbo.Training_Sessions', 'simulated') IS NULL
    ALTER TABLE dbo.Training_Sessions ADD simulated BIT NULL;
IF COL_LENGTH('dbo.Training_Sessions', 'consecutive_exceed_count') IS NULL
    ALTER TABLE dbo.Training_Sessions ADD consecutive_exceed_count INT NULL;
IF COL_LENGTH('dbo.Training_Sessions', 'distance_covered_m') IS NULL
    ALTER TABLE dbo.Training_Sessions ADD distance_covered_m DECIMAL(10, 2) NULL;
IF COL_LENGTH('dbo.Training_Sessions', 'recovery_state') IS NULL
    ALTER TABLE dbo.Training_Sessions ADD recovery_state NVARCHAR(20) NULL;
IF COL_LENGTH('dbo.Training_Sessions', 'recovery_started_at') IS NULL
    ALTER TABLE dbo.Training_Sessions ADD recovery_started_at DATETIME2 NULL;
IF COL_LENGTH('dbo.Training_Sessions', 'recovery_duration_seconds') IS NULL
    ALTER TABLE dbo.Training_Sessions ADD recovery_duration_seconds INT NULL;

IF COL_LENGTH('dbo.Session_Readings', 'simulated') IS NULL
    ALTER TABLE dbo.Session_Readings ADD simulated BIT NULL;

-- Compile after ADD; preserve one manual reading/segment, allow repeated simulated/recovery samples.
EXEC sys.sp_executesql N'
DROP INDEX IF EXISTS UX_Session_Readings_segment ON dbo.Session_Readings;
IF OBJECT_ID(''dbo.CK_Session_Readings_segment'', ''C'') IS NOT NULL
    ALTER TABLE dbo.Session_Readings DROP CONSTRAINT CK_Session_Readings_segment;
UPDATE dbo.Session_Readings SET simulated = 0 WHERE simulated IS NULL;
IF EXISTS(SELECT 1 FROM sys.columns WHERE object_id=OBJECT_ID(''dbo.Session_Readings'')
          AND name=''simulated'' AND is_nullable=1)
    ALTER TABLE dbo.Session_Readings ALTER COLUMN simulated BIT NOT NULL;
IF EXISTS(SELECT 1 FROM sys.columns WHERE object_id=OBJECT_ID(''dbo.Session_Readings'')
          AND name=''simulated'' AND default_object_id=0)
    ALTER TABLE dbo.Session_Readings ADD CONSTRAINT DF_Session_Readings_simulated DEFAULT(0) FOR simulated;
CREATE UNIQUE INDEX UX_Session_Readings_segment ON dbo.Session_Readings(session_id,segment_no)
    WHERE segment_no IS NOT NULL AND simulated = 0;
ALTER TABLE dbo.Session_Readings WITH CHECK ADD CONSTRAINT CK_Session_Readings_segment CHECK
    (segment_no IS NULL OR (segment_no BETWEEN 1 AND 9
     AND (reading_phase=''SESSION'' OR (simulated=1 AND reading_phase=''RECOVERY''))
     AND segment_start_m IS NOT NULL AND segment_end_m IS NOT NULL
     AND segment_start_m >= 0 AND segment_end_m > segment_start_m));
';

IF OBJECT_ID('dbo.Training_Alerts', 'U') IS NULL
BEGIN
    CREATE TABLE dbo.Training_Alerts (
        alert_id        BIGINT IDENTITY(1, 1) NOT NULL CONSTRAINT PK_Training_Alerts PRIMARY KEY,
        session_id      INT            NOT NULL,
        exceed_count    INT            NOT NULL,
        heart_rate_bpm  INT            NOT NULL,
        speed_kmh       DECIMAL(5, 2)  NOT NULL,
        min_heart_rate  INT            NULL,
        max_heart_rate  INT            NULL,
        alert_reason    NVARCHAR(500)  NULL,
        status          NVARCHAR(20)   NOT NULL CONSTRAINT DF_Training_Alerts_status DEFAULT 'UNSEEN',
        created_at      DATETIME2      NOT NULL CONSTRAINT DF_Training_Alerts_created DEFAULT SYSDATETIME(),
        acknowledged_at DATETIME2      NULL,
        acknowledged_by INT            NULL,
        resolved_at     DATETIME2      NULL,
        CONSTRAINT FK_TA_session FOREIGN KEY (session_id) REFERENCES dbo.Training_Sessions (session_id),
        CONSTRAINT FK_TA_ack_user FOREIGN KEY (acknowledged_by) REFERENCES dbo.Users (user_id),
        CONSTRAINT CK_TA_status CHECK (status IN ('UNSEEN', 'ACKNOWLEDGED', 'RESOLVED'))
    );
    CREATE INDEX IX_Training_Alerts_session ON dbo.Training_Alerts (session_id, alert_id);
END;

IF OBJECT_ID('dbo.Training_Plan_Adjustments', 'U') IS NULL
BEGIN
    CREATE TABLE dbo.Training_Plan_Adjustments (
        adjustment_id BIGINT IDENTITY(1, 1) NOT NULL CONSTRAINT PK_Training_Plan_Adjustments PRIMARY KEY,
        session_id    INT             NOT NULL,
        plan_id       INT             NULL,
        adjusted_by   INT             NOT NULL,
        adjusted_at   DATETIME2       NOT NULL CONSTRAINT DF_TPA_adjusted DEFAULT SYSDATETIME(),
        reason        NVARCHAR(500)   NOT NULL,
        changes       NVARCHAR(1000)  NULL,
        CONSTRAINT FK_TPA_session FOREIGN KEY (session_id) REFERENCES dbo.Training_Sessions (session_id),
        CONSTRAINT FK_TPA_plan FOREIGN KEY (plan_id) REFERENCES dbo.Training_Plans (plan_id),
        CONSTRAINT FK_TPA_user FOREIGN KEY (adjusted_by) REFERENCES dbo.Users (user_id)
    );
    CREATE INDEX IX_Training_Plan_Adjustments_session ON dbo.Training_Plan_Adjustments (session_id, adjustment_id);
END;

COMMIT;

SELECT c.name AS column_name, TYPE_NAME(c.user_type_id) AS type_name
FROM sys.columns c
WHERE c.object_id = OBJECT_ID('dbo.Training_Sessions')
  AND c.name IN ('simulated', 'consecutive_exceed_count', 'distance_covered_m', 'recovery_state', 'recovery_started_at', 'recovery_duration_seconds');
SELECT name FROM sys.tables WHERE name IN ('Training_Alerts', 'Training_Plan_Adjustments');
