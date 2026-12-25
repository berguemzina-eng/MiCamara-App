#!/bin/sh
# Deja la llave en su sitio mientras se compila. FIRMA es "clave:llave en base64" y viene de los secretos de GitHub.
set -e
[ -n "$FIRMA" ] || { echo "Sin la llave: se compila con una firma de pruebas y no se publica."; exit 0; }
limpia=$(printf %s "$FIRMA" | tr -d ' \r\n\t')
clave=${limpia%%:*}
echo "::add-mask::$clave"
mkdir -p app/firma
printf %s "${limpia#*:}" | base64 -d > app/firma/micamara.jks || { echo "::error::El secreto FIRMA está incompleto"; exit 1; }
keytool -list -keystore app/firma/micamara.jks -storepass "$clave" -alias micamara > /dev/null 2>&1 || { echo "::error::El secreto FIRMA no es correcto: hay que volver a pegarlo entero"; exit 1; }
echo "CLAVE_FIRMA=$clave" >> "$GITHUB_ENV"
echo "firmada=si" >> "$GITHUB_OUTPUT"
