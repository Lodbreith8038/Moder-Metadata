-- Esquema de la base de Moder-Metadata (SQL Server).
-- Sirve igual para la base local de podman (db/podman-local.sh) y para MonsterASP:
-- se ejecuta conectado a la base del proyecto, solo crea lo que falta y no borra nada.
--
-- Tablas:
--   Formato   -> qué bytes lee cada clase para reconocer un archivo (su "firma")
--   Historial -> un registro por archivo analizado, con su ruta ANTES de modificarlo
--   Metadatos -> los datos leídos de ese archivo (grupo, clave, valor)

-- ---------------------------------------------------------------- Formato
IF OBJECT_ID(N'dbo.Formato', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.Formato (
        IdFormato    INT IDENTITY(1,1) NOT NULL CONSTRAINT PK_Formato PRIMARY KEY,
        Nombre       VARCHAR(20)   NOT NULL CONSTRAINT UQ_Formato_Nombre UNIQUE,  -- PNG, JPG, OFFICE, PDF
        FirmaHex     VARCHAR(64)   NOT NULL,   -- bytes con los que empieza el archivo, en hexadecimal
        BytesFirma   TINYINT       NOT NULL,   -- cuántos bytes hay que leer para reconocerlo
        ClaseLectora VARCHAR(200)  NOT NULL    -- clase Java que sabe leerlo
    );
END;
GO

-- Formatos que conoce el programa (solo se insertan si no están ya)
IF NOT EXISTS (SELECT 1 FROM dbo.Formato WHERE Nombre = 'PNG')
    INSERT INTO dbo.Formato (Nombre, FirmaHex, BytesFirma, ClaseLectora)
    VALUES ('PNG', '89 50 4E 47 0D 0A 1A 0A', 8, 'org.proyecto.analisis.AnalizadorPng');
IF NOT EXISTS (SELECT 1 FROM dbo.Formato WHERE Nombre = 'JPG')
    INSERT INTO dbo.Formato (Nombre, FirmaHex, BytesFirma, ClaseLectora)
    VALUES ('JPG', 'FF D8 FF', 3, 'org.proyecto.analisis.AnalizadorJpg');
-- Antes solo se leía Word (DOCX); ahora la misma clase lee Word, Excel y PowerPoint
UPDATE dbo.Formato SET Nombre = 'OFFICE', ClaseLectora = 'org.proyecto.analisis.AnalizadorOffice'
    WHERE Nombre = 'DOCX';
IF NOT EXISTS (SELECT 1 FROM dbo.Formato WHERE Nombre = 'OFFICE')
    INSERT INTO dbo.Formato (Nombre, FirmaHex, BytesFirma, ClaseLectora)
    VALUES ('OFFICE', '50 4B 03 04', 4, 'org.proyecto.analisis.AnalizadorOffice');
IF NOT EXISTS (SELECT 1 FROM dbo.Formato WHERE Nombre = 'PDF')
    INSERT INTO dbo.Formato (Nombre, FirmaHex, BytesFirma, ClaseLectora)
    VALUES ('PDF', '25 50 44 46 2D', 5, 'org.proyecto.analisis.AnalizadorPDF');
GO

-- ---------------------------------------------------------------- Historial
IF OBJECT_ID(N'dbo.Historial', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.Historial (
        IdHistorial   INT IDENTITY(1,1) NOT NULL CONSTRAINT PK_Historial PRIMARY KEY,
        HashSHA256    CHAR(64)       NULL,       -- huella del contenido (solo la calcula la estrategia precisa)
        NombreArchivo NVARCHAR(255)  NOT NULL,
        RutaOriginal  NVARCHAR(1024) NULL,       -- dónde estaba el archivo antes de modificarlo
        TipoFormato   VARCHAR(20)    NOT NULL,   -- PNG, JPG, OFFICE, PDF... o "Desconocido"
        IdFormato     INT            NULL
            CONSTRAINT FK_Historial_Formato REFERENCES dbo.Formato (IdFormato),
        FirmaLeidaHex VARCHAR(64)    NULL,       -- primeros bytes que se leyeron realmente del archivo
        TamanoBytes   BIGINT         NOT NULL,
        SubidoPor     NVARCHAR(100)  NULL,       -- nombre del integrante, no datos personales
        Fecha         DATETIME2(0)   NOT NULL CONSTRAINT DF_Historial_Fecha DEFAULT SYSUTCDATETIME(),
        VeredictoIA   NVARCHAR(400)  NULL,
        -- Registro del sistema adaptativo: qué implementación se usó, por qué y cuánto tardó
        Estrategia    NVARCHAR(100)  NULL,
        Motivo        NVARCHAR(300)  NULL,
        LatenciaMs    INT            NULL,
        -- Si este registro es una copia modificada, apunta al registro del original (el "antes")
        IdOrigen      INT            NULL
            CONSTRAINT FK_Historial_Origen REFERENCES dbo.Historial (IdHistorial)
    );
    CREATE INDEX IX_Historial_Hash ON dbo.Historial (HashSHA256);
END;
GO

-- Si la tabla ya existía con la versión anterior (sin estas columnas), se agregan
IF COL_LENGTH(N'dbo.Historial', N'RutaOriginal') IS NULL
    ALTER TABLE dbo.Historial ADD RutaOriginal NVARCHAR(1024) NULL;
IF COL_LENGTH(N'dbo.Historial', N'IdFormato') IS NULL
    ALTER TABLE dbo.Historial ADD IdFormato INT NULL
        CONSTRAINT FK_Historial_Formato REFERENCES dbo.Formato (IdFormato);
IF COL_LENGTH(N'dbo.Historial', N'FirmaLeidaHex') IS NULL
    ALTER TABLE dbo.Historial ADD FirmaLeidaHex VARCHAR(64) NULL;
IF COL_LENGTH(N'dbo.Historial', N'Estrategia') IS NULL
    ALTER TABLE dbo.Historial ADD Estrategia NVARCHAR(100) NULL;
IF COL_LENGTH(N'dbo.Historial', N'Motivo') IS NULL
    ALTER TABLE dbo.Historial ADD Motivo NVARCHAR(300) NULL;
IF COL_LENGTH(N'dbo.Historial', N'LatenciaMs') IS NULL
    ALTER TABLE dbo.Historial ADD LatenciaMs INT NULL;
IF COL_LENGTH(N'dbo.Historial', N'IdOrigen') IS NULL
    ALTER TABLE dbo.Historial ADD IdOrigen INT NULL
        CONSTRAINT FK_Historial_Origen REFERENCES dbo.Historial (IdHistorial);
-- En la versión anterior la huella era obligatoria; ahora solo la calcula la estrategia precisa
IF COLUMNPROPERTY(OBJECT_ID(N'dbo.Historial'), N'HashSHA256', 'AllowsNull') = 0
BEGIN
    DROP INDEX IX_Historial_Hash ON dbo.Historial;
    ALTER TABLE dbo.Historial ALTER COLUMN HashSHA256 CHAR(64) NULL;
    CREATE INDEX IX_Historial_Hash ON dbo.Historial (HashSHA256);
END;
GO

-- ---------------------------------------------------------------- Metadatos
IF OBJECT_ID(N'dbo.Metadatos', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.Metadatos (
        IdMetadato  INT IDENTITY(1,1) NOT NULL CONSTRAINT PK_Metadatos PRIMARY KEY,
        IdHistorial INT            NOT NULL
            CONSTRAINT FK_Metadatos_Historial REFERENCES dbo.Historial (IdHistorial) ON DELETE CASCADE,
        Grupo       NVARCHAR(50)   NOT NULL,     -- Archivo, EXIF, XMP, PDF...
        Clave       NVARCHAR(200)  NOT NULL,
        Valor       NVARCHAR(4000) NULL          -- se recorta en Java: la base de MonsterASP solo tiene 1 GB
    );
    CREATE INDEX IX_Metadatos_Historial ON dbo.Metadatos (IdHistorial);
END;
GO
