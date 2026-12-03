-- SQL Server hiện tại: chạy trước khi triển khai BE có hỗ trợ ảnh ngựa.
IF OBJECT_ID(N'dbo.Horse_Photos', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.Horse_Photos (
        horse_id INT NOT NULL PRIMARY KEY,
        mime_type VARCHAR(30) NOT NULL,
        photo_content VARBINARY(MAX) NOT NULL,
        updated_at DATETIME2 NOT NULL,
        CONSTRAINT FK_Horse_Photos_horse FOREIGN KEY (horse_id) REFERENCES dbo.Horses(horse_id) ON DELETE CASCADE,
        CONSTRAINT CK_Horse_Photos_mime CHECK (mime_type IN ('image/jpeg', 'image/png')),
        CONSTRAINT CK_Horse_Photos_size CHECK (DATALENGTH(photo_content) BETWEEN 1 AND 2097152)
    );
END;
