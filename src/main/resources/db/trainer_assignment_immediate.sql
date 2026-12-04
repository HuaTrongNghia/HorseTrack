-- Run before deploying immediate trainer assignments; retain historical requests.
SET XACT_ABORT ON;
BEGIN TRANSACTION;
IF OBJECT_ID(N'dbo.Assignment_Requests',N'U') IS NOT NULL
BEGIN
    UPDATE dbo.Assignment_Requests
    SET status='CANCELLED',
        decided_at=COALESCE(decided_at,SYSDATETIME()),
        reject_reason=COALESCE(reject_reason,N'Phân công HLV được quản lý áp dụng trực tiếp; yêu cầu xác nhận cũ không còn hiệu lực.')
    WHERE status='PENDING' AND request_type IN ('TRAINER_HORSE','TRAINER_RELEASE');
END;
COMMIT;
