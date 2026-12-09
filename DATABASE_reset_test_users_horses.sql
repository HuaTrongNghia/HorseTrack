/*
RESET TEST DATA - SQL Server / EquineCareDB

Chay TOAN BO file trong SSMS. Dung backend va sao luu DB truoc khi xoa that.
1. Dien @KeepUsername bang tai khoan quan ly can giu (khong doi mat khau).
2. Chay voi @Execute = 0 de xem truoc: KHONG thuc hien DELETE/UPDATE.
3. Kiem tra server, database, tai khoan giu va so dong; doi @Execute = 1,
   @ConfirmDatabase thanh ten DB, sau do chay lai TOAN BO file.

XOA: user tru tai khoan giu; ngua, anh, dang ky, yeu cau xoa; cham soc,
huan luyen, y te, khau phan, dang ky thi dau; hoa don/thanh toan/hoan tien;
giao dich kho, lo hang, don mua, kiem ke, yeu cau vat tu; thong bao,
phien dang nhap (ke ca admin), audit log va email log trong DB.
Kho: current_stock va held_stock ve 0.
GIU: tai khoan va ho so cua username duoc chon, danh muc vat tu,
nha cung cap, chuong (gia/trang thai giu nguyen), danh muc giai dau/giai thuong.
Bo phan cong groom cu tren chuong neu schema co cot nay.
Khong reset identity; khong xoa file/anh tren dich vu ngoai DB.
Khong tat khoa ngoai. Thu tu DELETE duoc tinh tu FK tren DB dang chay.
Loi/cau truc FK khong ho tro: dung hoac rollback toan bo.
*/
SET NOCOUNT ON;
SET XACT_ABORT ON;
SET QUOTED_IDENTIFIER ON;
SET ANSI_NULLS ON;
SET ANSI_WARNINGS ON;
SET ANSI_PADDING ON;
SET ARITHABORT ON;
SET CONCAT_NULL_YIELDS_NULL ON;
SET NUMERIC_ROUNDABORT OFF;

DECLARE @Execute bit = 0;
DECLARE @KeepUsername nvarchar(100) = N'admin'; -- SUA tai khoan quan ly can giu
DECLARE @ConfirmDatabase sysname = N'';        -- Khi xoa that: N'EquineCareDB'

IF DB_NAME() <> N'EquineCareDB'
    THROW 51000, N'Hay chon database EquineCareDB va chay lai toan bo file.', 1;
IF @@TRANCOUNT <> 0
    THROW 51000, N'Hay dung cua so query moi, khong co transaction dang mo.', 1;
IF @Execute = 1 AND @ConfirmDatabase <> DB_NAME()
    THROW 51000, N'Chua xac nhan database: dien @ConfirmDatabase.', 1;
IF OBJECT_ID(N'dbo.Users', N'U') IS NULL OR OBJECT_ID(N'dbo.Horses', N'U') IS NULL
    THROW 51000, N'Thieu bang Users/Horses. Khong dung schema du kien.', 1;

DECLARE @KeepUserId int;
SELECT @KeepUserId = user_id FROM dbo.Users
WHERE username = @KeepUsername;
IF @KeepUserId IS NULL
    THROW 51000, N'Khong tim thay username can giu. Kiem tra @KeepUsername va database.', 1;

-- Chi cac bang trong danh sach nay moi duoc DELETE.
DECLARE @Targets table (table_name sysname PRIMARY KEY, object_id int, delete_order int NULL);
INSERT @Targets(table_name) VALUES
 (N'Task_Material_Usage'), (N'Daily_Tasks'), (N'care_tasks'),
 (N'Diet_Change_Requests'), (N'Nutrition_Plan_Details'), (N'Nutrition_Plans'), (N'Diet_Plans'),
 (N'Competition_Entries'), (N'Invoice_Refunds'), (N'Payment_Transactions'),
 (N'Invoice_Line_Items'), (N'Invoices'), (N'Stock_Holds'),
 (N'Stock_Transactions'), (N'Stock_Count_Lines'), (N'Stock_Counts'),
 (N'Inventory_Lots'), (N'Purchase_Order_Lines'), (N'Purchase_Orders'), (N'Material_Requisitions'),
 (N'prescriptions'), (N'treatment_stages'), (N'Protocol_Progress_Notes'),
 (N'Protocol_Items'), (N'Protocol_Phases'), (N'Treatment_Protocols'),
 (N'Prescription_Items'), (N'Injury_Marks'), (N'Medical_Records'), (N'Vet_Cases'),
 (N'Vaccinations'), (N'Incident_Reports'), (N'Training_Alerts'), (N'Training_Plan_Adjustments'),
 (N'Session_Alerts'), (N'Session_Readings'), (N'Training_Sessions'), (N'Training_Days'),
 (N'Training_Plan_Phases'), (N'Training_Plans'), (N'Assignment_Requests'),
 (N'Registration_Checks'), (N'Registration_Attachments'), (N'Horse_Registrations'),
 (N'Horse_Photos'), (N'Horse_Deletion_Requests'), (N'Horses'),
 (N'App_Notifications'), (N'Refresh_Tokens'), (N'Audit_Logs'), (N'Email_Logs'),
 (N'Trainer_Profiles'), (N'Groom_Profiles'), (N'Veterinarian_Profiles'),
 (N'Club_Manager_Profiles'), (N'Horse_Owner_Profiles'), (N'Users');

UPDATE @Targets SET object_id = OBJECT_ID(N'dbo.' + QUOTENAME(table_name), N'U');
SELECT table_name AS optional_table_not_present FROM @Targets WHERE object_id IS NULL;
DELETE FROM @Targets WHERE object_id IS NULL;

-- FK tu bang con sang bang cha: xoa bang con truoc.
-- FK tu tham chieu khong can sap xep: DELETE ca tap hang trong mot statement.
DECLARE @Order int = 0, @ObjectId int, @Table sysname, @Sql nvarchar(max), @Filter nvarchar(300);
WHILE EXISTS (SELECT 1 FROM @Targets WHERE delete_order IS NULL)
BEGIN
    SET @ObjectId = NULL;
    SELECT TOP (1) @ObjectId = p.object_id FROM @Targets p
    WHERE p.delete_order IS NULL AND NOT EXISTS (
        SELECT 1 FROM sys.foreign_keys fk
        JOIN @Targets child ON child.object_id = fk.parent_object_id
        WHERE fk.referenced_object_id = p.object_id
          AND child.object_id <> p.object_id AND child.delete_order IS NULL
    ) ORDER BY p.table_name;
    IF @ObjectId IS NULL
    BEGIN
        SELECT table_name AS unresolved_dependency FROM @Targets WHERE delete_order IS NULL;
        THROW 51000, N'Co vong khoa ngoai giua cac bang. Chua xoa du lieu; can kiem tra schema.', 1;
    END;
    SET @Order += 1;
    UPDATE @Targets SET delete_order = @Order WHERE object_id = @ObjectId;
END;

SELECT @@SERVERNAME AS server_name, DB_NAME() AS database_name, @Execute AS execute_delete;
SELECT user_id, username, role_name AS account_to_keep FROM dbo.Users WHERE user_id = @KeepUserId;

-- Xem truoc chinh xac so hang du kien xoa; chi SELECT, ke ca khi @Execute = 0.
CREATE TABLE #ResetPreview (delete_order int, table_name sysname, rows_to_delete bigint);
DECLARE PreviewCursor CURSOR LOCAL FAST_FORWARD FOR
    SELECT delete_order, table_name FROM @Targets ORDER BY delete_order;
OPEN PreviewCursor;
FETCH NEXT FROM PreviewCursor INTO @Order, @Table;
WHILE @@FETCH_STATUS = 0
BEGIN
    SET @Filter = CASE WHEN @Table IN (N'Users', N'Trainer_Profiles', N'Groom_Profiles',
        N'Veterinarian_Profiles', N'Club_Manager_Profiles', N'Horse_Owner_Profiles')
        THEN N' WHERE user_id <> @Keep' ELSE N'' END;
    SET @Sql = N'INSERT #ResetPreview SELECT @Seq, @Name, COUNT_BIG(*) FROM dbo.'
        + QUOTENAME(@Table) + @Filter + N';';
    EXEC sys.sp_executesql @Sql, N'@Seq int, @Name sysname, @Keep int', @Order, @Table, @KeepUserId;
    FETCH NEXT FROM PreviewCursor INTO @Order, @Table;
END;
CLOSE PreviewCursor;
DEALLOCATE PreviewCursor;
SELECT * FROM #ResetPreview ORDER BY delete_order;
DROP TABLE #ResetPreview;

IF @Execute = 0
BEGIN
    PRINT N'PREVIEW ONLY: chua xoa/cap nhat du lieu. Xem huong dan dau file de xoa that.';
    RETURN;
END;

BEGIN TRY
    BEGIN TRANSACTION;
    -- Schema cu luu groom truc tiep tren Stalls; schema moi khong co cot nay.
    IF COL_LENGTH(N'dbo.Stalls', N'assigned_groom_id') IS NOT NULL
        EXEC sys.sp_executesql N'UPDATE dbo.Stalls SET assigned_groom_id = NULL;';

    DECLARE DeleteCursor CURSOR LOCAL FAST_FORWARD FOR
        SELECT table_name FROM @Targets ORDER BY delete_order;
    OPEN DeleteCursor;
    FETCH NEXT FROM DeleteCursor INTO @Table;
    WHILE @@FETCH_STATUS = 0
    BEGIN
        SET @Filter = CASE WHEN @Table IN (N'Users', N'Trainer_Profiles', N'Groom_Profiles',
            N'Veterinarian_Profiles', N'Club_Manager_Profiles', N'Horse_Owner_Profiles')
            THEN N' WHERE user_id <> @Keep' ELSE N'' END;
        SET @Sql = N'DELETE FROM dbo.' + QUOTENAME(@Table) + @Filter + N';';
        EXEC sys.sp_executesql @Sql, N'@Keep int', @KeepUserId;
        FETCH NEXT FROM DeleteCursor INTO @Table;
    END;
    CLOSE DeleteCursor;
    DEALLOCATE DeleteCursor;

    IF OBJECT_ID(N'dbo.Inventory_Items', N'U') IS NOT NULL
        EXEC sys.sp_executesql N'UPDATE dbo.Inventory_Items SET current_stock = 0, held_stock = 0;';

    IF EXISTS (SELECT 1 FROM dbo.Horses)
       OR EXISTS (SELECT 1 FROM dbo.Users WHERE user_id <> @KeepUserId)
       OR NOT EXISTS (SELECT 1 FROM dbo.Users WHERE user_id = @KeepUserId)
        THROW 51000, N'Kiem tra sau xoa khong dat. Rollback.', 1;

    COMMIT TRANSACTION;
    SELECT N'RESET_SUCCESS' AS result, user_id, username, role_name FROM dbo.Users;
END TRY
BEGIN CATCH
    IF XACT_STATE() <> 0 ROLLBACK TRANSACTION;
    THROW;
END CATCH;
