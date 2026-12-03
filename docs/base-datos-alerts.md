# Contrato de MongoDB: vg-ms-alerts

## Alcance y estado

El servicio actual configura `db_alerts` y escribe `alerts` (`AlertDocument`), además de `audit_logs`. El informe histórico inspeccionó **otra ruta**, `db_alertas.alertas`, en la revisión `5f1b7812`. No se debe renombrar, fusionar o copiar datos solo para hacer coincidir ese informe: primero hay que determinar si esa colección histórica contiene datos que deban conservarse y quién los utiliza. La URI solo se configura mediante `SPRING_DATA_MONGODB_URI`; no debe almacenarse en Git.

El 30 de noviembre de 2026 se verificó Atlas: `db_alerts.alerts` existía y estaba vacía, sin validador y solo con el índice `_id`. Con autorización explícita se aplicó el validador `strict/error` y 12 índices de la migración. La verificación posterior confirmó cero documentos, índices y validador, diez casos de límites mediante `$documents` sin inserciones y cuatro consultas `explain` con índices indicados mediante `hint`. El catálogo comprobado está en `docs/evidencias/atlas-db-alerts-catalogo.json`. Una colección vacía no permite medir rendimiento representativo ni validar documentos históricos. El resultado de la evaluación oficial debe volver a ejecutarse; no se puede prometer una nota de 100 %.

## Revisión de los 19 criterios

| Criterio | Estado en la implementación local y evidencia pendiente |
|---|---|
| DB6-B004 | Contrato `001-alerts-schema.js` aplicado y verificado en `db_alerts.alerts`; la discrepancia con el catálogo histórico sigue documentada. |
| DB6-B005 | `alerts` confirmada en Atlas; `audit_logs` es la colección prevista por el código, todavía no existe en esa base. |
| DB6-B006 | El conversor no escribe `_class` y la colección inspeccionada está vacía. Existe un script de limpieza explícita para posibles datos históricos futuros. |
| DB6-B007 | 12 índices y el validador documentados y confirmados en Atlas. |
| DB6-B008 | `_id` mapeado con `@Id`; el índice primario existe. |
| DB6-B009 | Índices únicos parciales para `(organization_id,codigo)` y `(organization_id,idempotency_key)` confirmados en Atlas. La unicidad es por organización, acorde con el aislamiento del servicio; no se insertaron duplicados para probar el rechazo. |
| DB6-B010 | Tipos BSON definidos en el validador real y mapeo probado con el conversor Mongo; sin documentos reales para contrastar. |
| DB6-B011 | No aplica según informe: no se identificaron valores monetarios o decimales exactos. |
| DB6-B017 | Estructuras de ubicación y evidencia embebidas, según el modelo; pendiente contraste con catálogo actual. |
| DB6-B012 | Validador estricto instalado para organización, emisor, código, tipo y ubicación; ausencia comprobada mediante `$documents`. |
| DB6-B013 | Límites y formatos instalados y comprobados para código y URL mediante `$documents`. El límite de 10 evidencias del DTO es por solicitud, no total del documento. |
| DB6-B014 | Rangos y estados/prioridades instalados; límites y valores inválidos comprobados con `$documents`, sin insertar datos. |
| DB6-B015 | Relaciones y referencias externas sin cascada automática, ya reconocidas por el informe; comprobar con datos actuales. |
| DB6-B016 | No aplica según informe; las referencias entre microservicios no son claves foráneas locales. |
| DB6-B020 | Índices de filtros confirmados en la colección real. |
| DB6-B021 | No aplica según informe. |
| DB6-B022 | Índices compuestos con `organization_id` primero; cuatro consultas `explain` con `hint` utilizaron el índice solicitado. No acredita rendimiento con datos reales. |
| DB6-B023 | El informe previo no detectó redundancias; la revisión efectiva debe repetirse después de aplicar índices. |
| DB6-B029 | `created_at`, `updated_at`, `creado_en` y `actualizado_en` usan `Instant`/BSON Date (instantes UTC). Conversión comprobada localmente; Atlas no contiene valores históricos en `alerts`. |

## Migración controlada

1. Confirma con los responsables la colección canónica y crea y verifica un respaldo de `db_alerts` antes de hacer cambios. No cambies la base utilizada por otro microservicio.
2. Con `mongosh` y la URI en una variable de entorno, ejecuta el diagnóstico, que no escribe:

   ```powershell
   mongosh "$env:SPRING_DATA_MONGODB_URI" --file scripts/mongodb/001-alerts-schema.js
   mongosh "$env:SPRING_DATA_MONGODB_URI" --file scripts/mongodb/002-remove-root-class.js
   ```

3. Revisa el número de documentos incompatibles, grupos duplicados, `_class`, validadores previos e índices incompatibles. El instalador se detiene sin escribir si encuentra cualquiera de esos problemas. Una validación `strict` puede impedir la actualización de documentos antiguos incompatibles; preparar su corrección requiere revisar datos y reglas antes de instalar. Si hay índices antiguos `sparse` con las mismas claves, no se eliminan automáticamente: revisar su contenido y preparar su sustitución antes de continuar.
4. Si hay `_class` en la raíz, y solo después de verificar un respaldo y la compatibilidad, la limpieza explícita se ejecuta con `--eval "globalThis.APPLY_REMOVE_CLASS=true; globalThis.BACKUP_CONFIRMED=true; load('scripts/mongodb/002-remove-root-class.js')"`. Solo elimina ese campo de la colección `alerts`; no toca `alertas` ni otros campos. Es una modificación de datos.
5. Cuando el diagnóstico esté limpio, instalar con:

   ```powershell
   mongosh "$env:SPRING_DATA_MONGODB_URI" --eval "globalThis.APPLY_DB_ALERTS=true; load('scripts/mongodb/001-alerts-schema.js')"
   ```

   El script comprueba el nombre `db_alerts`, crea la colección si no existe, instala el validador `strict` y crea índices. La aplicación no es transaccional: un fallo después de `collMod` puede dejar el esquema instalado y solo algunos índices creados; revisar el resultado y ejecutar el diagnóstico de nuevo antes de reintentar. No borra índices ni datos.
6. Comprobar `db.getCollectionInfos({name:'alerts'})`, `db.alerts.getIndexes()` y las consultas por organización con `explain('executionStats')`. Las pruebas de escritura, duplicidad, rangos y validación deben ejecutarse primero en una base desechable; no usar registros reales como datos de prueba.

Los índices únicos son **parciales**: una clave opcional ausente no consume un valor `null` compartido por todas las alertas de la organización. Los índices `sparse` compuestos anteriores no ofrecían esa garantía cuando `organization_id` sí estaba presente.

## Pruebas locales

- `mvn clean verify`: ejecuta las pruebas Java, entre ellas conversión a BSON, fechas, índices parciales y ausencia de `_class` en nuevas escrituras.
- `node scripts/mongodb/test-schema.cjs`: comprueba con dobles locales que el script opera en modo diagnóstico, rechaza otra base y detiene cambios si hay incompatibilidades. No sustituye una prueba de MongoDB real.
- `003-verify-read-only.js`: comprueba en el servidor los índices, validador y casos válidos e inválidos con `$documents`, sin insertar registros; también comprueba cuatro consultas `explain` con `hint`.
- La inspección Java de Atlas es optativa y de solo lectura: definir `ALERTS_INSPECT_ATLAS=true` y `ALERTS_INSPECT_URI` en el entorno y ejecutar `mvn test -Dtest=AtlasReadOnlyInspectionTest`. No imprime contraseñas ni documentos. No ejecutar sobre otro clúster por accidente.

Referencias: [validación de MongoDB](https://www.mongodb.com/docs/manual/core/schema-validation/specify-validation-level/), [modificación de validadores](https://www.mongodb.com/docs/manual/core/schema-validation/update-schema-validation/) e [índices parciales](https://www.mongodb.com/docs/manual/core/index-partial/).
