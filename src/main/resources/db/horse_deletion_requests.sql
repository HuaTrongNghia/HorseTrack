-- Apply after a verified backup, before deploying this backend. No historical records are deleted.
SET XACT_ABORT ON;
BEGIN TRANSACTION;
IF COL_LENGTH('dbo.Horses', 'deleted_at') IS NULL
    ALTER TABLE dbo.Horses ADD deleted_at DATETIME2 NULL;
IF OBJECT_ID('dbo.Horse_Deletion_Requests', 'U') IS NULL
BEGIN
    CREATE TABLE dbo.Horse_Deletion_Requests (
        request_id INT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        horse_id INT NOT NULL REFERENCES dbo.Horses(horse_id),
        owner_id INT NOT NULL REFERENCES dbo.Users(user_id),
        horse_name NVARCHAR(100) NOT NULL,
        reason NVARCHAR(1000) NOT NULL,
        status VARCHAR(20) NOT NULL CONSTRAINT CK_HorseDeletionStatus CHECK (status IN ('PENDING','APPROVED','REJECTED')),
        requested_at DATETIME2 NOT NULL,
        decided_by INT NULL REFERENCES dbo.Users(user_id),
        decided_at DATETIME2 NULL,
        decision_note NVARCHAR(1000) NULL
    );
    CREATE UNIQUE INDEX UX_HorseDeletion_Pending ON dbo.Horse_Deletion_Requests(horse_id) WHERE status = 'PENDING';
    CREATE INDEX IX_HorseDeletion_Owner ON dbo.Horse_Deletion_Requests(owner_id, requested_at DESC);
END;
COMMIT;
