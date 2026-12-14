-- SQL Server: apply before starting the backend with stall deletion support.
IF COL_LENGTH(N'dbo.Stalls', N'deleted_at') IS NULL
    ALTER TABLE dbo.Stalls ADD deleted_at DATETIME2 NULL;
