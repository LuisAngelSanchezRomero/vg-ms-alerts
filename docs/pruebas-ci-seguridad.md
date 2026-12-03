# Pruebas, cobertura y seguridad de alerts

Todo se ejecuta localmente o en un runner de GitLab; no publica cambios ni despliega el servicio.

## Pruebas unitarias y cobertura

Requisitos: Java 17, Maven y acceso a las dependencias Maven. Ejecutar desde la raíz del repositorio:

```powershell
mvn clean verify
```

El reporte HTML queda en `target/site/jacoco/index.html` y el XML en `target/site/jacoco/jacoco.xml`. JaCoCo falla la compilación cuando la cobertura de **líneas** de todo el proyecto baja del 80 %. La suite incluye `@Test`, `@BeforeEach`, `@DisplayName` y `@ParameterizedTest`.

Ejemplos de pruebas:

1. `createRequestUsesAuthenticatedTenant`: ignora la identidad enviada en el cuerpo y usa la del usuario autenticado.
2. `persistenceRoundTrip`: comprueba que una alerta conserva su organización, ubicación y evidencia al convertirse a documento y volver.
3. `persistenceFilters`: comprueba consultas por organización, estado, prioridad y usuario.
4. `auditRecord`: comprueba que la auditoría normaliza los datos y registra el resultado.
5. `serverFailure`: comprueba que los errores HTTP del servicio de incidentes se propagan como errores controlados.
6. `admin`: verifica que operaciones administrativas transmitan la organización del JWT.

## SonarCloud / SonarQube

En GitLab configura `SONAR_TOKEN` como variable protegida/enmascarada con permiso de análisis. El job utiliza el proyecto y organización de SonarCloud ya existentes en el repositorio y espera el resultado del quality gate. Si se usa SonarQube Server, cambia las variables de proyecto, organización y URL del job según el servidor. El XML JaCoCo se genera antes del análisis; no se han excluido paquetes para elevar artificialmente el porcentaje. La documentación oficial de Sonar explica que su cobertura combina líneas y condiciones, por lo que su porcentaje puede diferir del porcentaje de líneas JaCoCo. Para exigir el 80 % de la métrica global de Sonar es necesario configurarlo en el quality gate del servidor y agregar suficientes pruebas de condiciones. Un resultado local no actualiza SonarCloud hasta ejecutar el pipeline con un token válido.

## Selenium local

Requisitos: Docker Desktop, Java 17 y Maven. En PowerShell, desde la raíz de alerts:

```powershell
docker compose -f ci/compose.selenium.yml -p alerts-selenium up -d --build
mvn -Pselenium verify
docker compose -f ci/compose.selenium.yml -p alerts-selenium down
```

Espera a que `http://localhost:19006/api/health` y `http://localhost:4444/status` estén disponibles antes del comando Maven. Chromium visita la aplicación y comprueba el estado público y que `/api/alerts` sin sesión responda 401. El proyecto Compose tiene su propio MongoDB efímero y no depende del gateway ni modifica las bases existentes. El informe está en `target/failsafe-reports/`. `alerts.baseUrl` y `selenium.remoteUrl` permiten cambiar las direcciones.

## GitLab CI/CD

El pipeline en `.gitlab-ci.yml` ejecuta `mvn clean verify`, conserva JUnit y HTML/XML de JaCoCo, ejecuta los dos escaneos ZAP y realiza el análisis SonarCloud. Requiere un runner Docker con Docker-in-Docker y modo privilegiado para el job ZAP, acceso a los registros de imágenes y espacio para las imágenes. El quality gate y las alertas del análisis deben revisarse en SonarCloud. No se ha activado un despliegue automático ni se publica imagen alguna.

## Dos pruebas OWASP ZAP

`ci/zap-scan.sh` construye la imagen local de alerts, crea una red aislada y MongoDB desechable, ejecuta ZAP y elimina solo sus propios contenedores y red. Se puede ejecutar en Git Bash con `sh ci/zap-scan.sh`; necesita Docker y acceso a las imágenes. Los resultados HTML y JSON quedan en `target/zap/` y como artefactos de GitLab.

- **Baseline pasivo** (`baseline.html` / `baseline.json`): explora `/api/health` y revisa respuestas y cabeceras sin ataques activos. Sirve, por ejemplo, para observar cabeceras de seguridad y exposición de información.
- **API activo** (`api.html` / `api.json`): importa `/v3/api-docs` y prueba los endpoints descubiertos, incluidos casos de inyección y validaciones. Solo se ejecuta contra la copia y base de datos desechables. La prueba es anónima: no demuestra la seguridad de rutas autenticadas ni de flujos entre servicios.

La política `ci/zap-policy.conf` marca SQL injection (40018) y XSS reflejado (40012) como FAIL. Las demás advertencias se conservan en los reportes, pero `-I` evita que una advertencia por sí sola falle el job; los errores de ejecución y hallazgos FAIL fallan el job. Revisa severidad y evidencia antes de afirmar que no existen vulnerabilidades. No dirigir el escaneo activo a producción o a bases reales.

Referencias: [JaCoCo en SonarQube](https://docs.sonarsource.com/sonarqube-server/2026.1/analyzing-source-code/test-coverage/java-test-coverage), [ZAP Baseline](https://www.zaproxy.org/docs/docker/baseline-scan/) y [ZAP API Scan](https://www.zaproxy.org/docs/docker/api-scan/).
