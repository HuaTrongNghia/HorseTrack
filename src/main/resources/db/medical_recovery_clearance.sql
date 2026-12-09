-- Run after verified backup, before deploying this backend.
SET XACT_ABORT ON;
BEGIN TRANSACTION;
IF COL_LENGTH('dbo.Horses', 'medical_recovered_at') IS NULL
    ALTER TABLE dbo.Horses ADD medical_recovered_at DATETIME2 NULL;
IF COL_LENGTH('dbo.Horses', 'medical_recovery_case_id') IS NULL
    ALTER TABLE dbo.Horses ADD medical_recovery_case_id INT NULL;
EXEC sys.sp_executesql N'
IF OBJECT_ID(''dbo.FK_Horses_MedicalRecoveryCase'', ''F'') IS NULL
    ALTER TABLE dbo.Horses WITH CHECK ADD CONSTRAINT FK_Horses_MedicalRecoveryCase
        FOREIGN KEY (medical_recovery_case_id) REFERENCES dbo.Vet_Cases(case_id);
';
COMMIT;
