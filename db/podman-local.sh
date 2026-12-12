#!/usr/bin/env bash
# Crea (o vuelve a arrancar) un SQL Server propio de este proyecto en podman
# y le aplica db/schema.sql. Se puede ejecutar las veces que quieras.
#
# Uso, desde la carpeta del proyecto y con el archivo .env ya creado:
#   bash db/podman-local.sh
set -euo pipefail
cd "$(dirname "$0")/.."

# Leemos solo las claves que necesitamos del .env
source <(grep -E '^(DB_USUARIO|DB_CONTRASENA|SA_CONTRASENA)=' .env)

CONTENEDOR=moder-metadata-sqlserver
IMAGEN=mcr.microsoft.com/mssql/server:2022-latest
BASE=ModerMetadata

if ! podman container exists "$CONTENEDOR"; then
    echo "Creando el contenedor $CONTENEDOR (puerto 14330)..."
    podman run -d --name "$CONTENEDOR" \
        -e ACCEPT_EULA=Y -e MSSQL_PID=Developer -e "MSSQL_SA_PASSWORD=$SA_CONTRASENA" \
        -p 127.0.0.1:14330:1433 \
        -v moder-metadata-sqldata:/var/opt/mssql \
        "$IMAGEN" >/dev/null
else
    podman start "$CONTENEDOR" >/dev/null
fi

# Ejecuta SQL dentro del contenedor como administrador (sa)
sql() {
    podman exec "$CONTENEDOR" /opt/mssql-tools18/bin/sqlcmd \
        -S localhost -U sa -P "$SA_CONTRASENA" -C -b "$@"
}

echo "Esperando a que SQL Server arranque..."
for _ in $(seq 1 30); do
    sql -Q "SELECT 1" >/dev/null 2>&1 && break
    sleep 2
done

sql -Q "IF DB_ID('$BASE') IS NULL CREATE DATABASE $BASE;"

# SQL Server intenta quedarse con casi toda la RAM libre; para este proyecto basta con 512 MB
sql -Q "EXEC sp_configure 'show advanced options', 1; RECONFIGURE;
EXEC sp_configure 'max server memory (MB)', 512; RECONFIGURE;" >/dev/null

# Usuario propio para el programa: no usamos 'sa' desde Java.
# Si ya existe, se le pone la contraseña que diga el .env (así cambiarla es editar el .env y repetir el script).
sql -d "$BASE" -Q "
IF SUSER_ID('$DB_USUARIO') IS NULL CREATE LOGIN [$DB_USUARIO] WITH PASSWORD = '$DB_CONTRASENA', CHECK_POLICY = OFF;
ELSE ALTER LOGIN [$DB_USUARIO] WITH PASSWORD = '$DB_CONTRASENA';
IF USER_ID('$DB_USUARIO') IS NULL CREATE USER [$DB_USUARIO] FOR LOGIN [$DB_USUARIO];
ALTER ROLE db_owner ADD MEMBER [$DB_USUARIO];"

podman cp db/schema.sql "$CONTENEDOR":/tmp/schema.sql
sql -d "$BASE" -i /tmp/schema.sql

echo "Listo: base $BASE en localhost:14330 (usuario $DB_USUARIO)."
