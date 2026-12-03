# Microservicio de Alertas - Canete Seguro

Este microservicio forma parte del sistema **Canete Seguro** y se encarga de la gestión de alertas de emergencia reportadas por los ciudadanos.

## Características

- **Framework**: Spring Boot 3.3.5 con WebFlux (Reactive)
- **Base de datos**: MongoDB (Reactive)
- **Java**: 17
- **Build**: Maven
- **Documentación**: OpenAPI 3 / Swagger UI

## Arquitectura (Estándar PRS241 Hexagonal Simplificado)

El microservicio implementa la arquitectura estándar hexagonal por capas definida en `PRS241_standards-ProjectArchitecture`:

- **domain**:
  - `models/`: Modelos de negocio puros (`Alerta`, `Ubicacion`, `Evidencia`), sin anotaciones de Spring ni de persistencia.
  - `enums/`: Enumeraciones de dominio (`EstadoAlerta`, `PrioridadAlerta`, `TipoEmergencia`, `Status` A/I/S/P).
  - `ports/`: Puertos de dominio (`AlertaRepositoryPort`).
- **application**:
  - `services/`: Interfaces de casos de uso (`AlertaService`).
  - `services/impl/`: Implementaciones de casos de uso (`AlertaServiceImpl`).
- **infrastructure**:
  - `document/`: Documentos de MongoDB (`BaseDocument`, `AlertaDocument`).
  - `repository/`: Repositorios reactivos Spring Data (`AlertaRepository`).
  - `mapper/`: Mappers bidireccionales (`AlertaMapper`, `AlertaDtoMapper`).
  - `dto/`: DTOs organizados en `request/`, `response/` y `common/` (`ResponseDto`, `ErrorMessage`, `ValidationError`).
  - `rest/`: Controladores REST divididos en `client/` (`AlertaRest`, `HealthRest`) y `admin/` (`AdminAlertaRest`).
  - `client/`: Clientes reactivos internos y externos (`IncidenteInternalClient`).
  - `security/`: Configuración de seguridad reactiva y validación dual de JWT (`SecurityConfig`).
  - `validation/`: Validaciones de infraestructura (`RequestValidator`).
  - `exception/`: Manejador centralizado (`GlobalExceptionHandler`) y excepciones de negocio tipadas en `custom/`.
  - `config/`: Configuraciones de WebClient, OpenAPI y MongoDB.

## Modelo de Datos

### Alerta
- `_id`: ObjectId - Identificador único
- `emisor_usuario_id`: String - ID del ciudadano que reportó
- `tipo_emergencia`: String - Categoría del evento
- `ubicacion`: Object - Coordenadas geográficas (lat, lng)
- `evidencias`: Array - Fotos, videos, audios o textos
- `estado`: String - PENDIENTE, ACTIVA, RESUELTA
- `prioridad`: String - ALTA, MEDIA, BAJA
- `creado_en`: DateTime - Fecha de creación
- `actualizado_en`: DateTime - Fecha de última actualización

## Endpoints Principales

### CRUD Básico
- `POST /api/alerts` - Crear nueva alerta
- `GET /api/alertas` - Listar todas las alertas
- `GET /api/alertas/{id}` - Obtener alerta por ID
- `PUT /api/alertas/{id}` - Actualizar alerta
- `DELETE /api/alertas/{id}` - Eliminar alerta

### Consultas Específicas
- `GET /api/alertas/usuario/{emisorUsuarioId}` - Alertas por usuario
- `GET /api/alertas/tipo/{tipoEmergencia}` - Alertas por tipo
- `GET /api/alertas/estado/{estado}` - Alertas por estado
- `GET /api/alertas/prioridad/{prioridad}` - Alertas por prioridad

### Estadísticas
- `GET /api/alertas/estadisticas/estado/{estado}` - Contar alertas por estado

### Salud del Servicio
- `GET /api/health` - Estado general del servicio
- `GET /api/health/database` - Estado de la conexión a MongoDB

## Configuración
## Configuración

La configuración común está en `application.yml`; los valores por entorno están separados en `application-dev.yml` y `application-prod.yml`. El perfil predeterminado es `dev`; Docker Compose selecciona `prod` por defecto. Para producción, define explícitamente `SPRING_PROFILES_ACTIVE=prod`.

Crea un `.env` local a partir de `.env.example` y completa los valores reales fuera del código fuente. `.env` está excluido de Git; no compartas ni subas ese archivo. La aplicación requiere `SPRING_DATA_MONGODB_URI` y la configuración OIDC. En producción también requiere `KEYCLOAK_ISSUER_URI`, `KEYCLOAK_JWK_SET_URI` y `SERVICES_INCIDENTES_URL`; si falta alguna variable requerida, el servicio no debe arrancar.

Al iniciar desde la raíz del proyecto, Spring carga automáticamente `.env` si existe. Usa una URI MongoDB completa en `SPRING_DATA_MONGODB_URI`; las variables de entorno del sistema tienen prioridad sobre el archivo. Para ejecutar sin el archivo, configura las variables directamente en el entorno.

`SERVER_PORT` usa `9006` al ejecutar localmente. El Compose aislado establece el puerto interno `9003`.

## Documentación API

Una vez iniciado el servicio, la documentación interactiva estará disponible en:
- **Swagger UI**: http://localhost:9006/swagger-ui.html
- **OpenAPI JSON**: http://localhost:9006/v3/api-docs

## Ejecución

```bash
# Compilar el proyecto
./mvnw clean compile

# Ejecutar tests
./mvnw test

# Ejecutar la aplicación
./mvnw spring-boot:run

# Crear JAR ejecutable
./mvnw clean package
```

## Monitoreo

El servicio incluye Spring Boot Actuator con los siguientes endpoints:
- `/actuator/health` - Estado de salud
- `/actuator/info` - Información de la aplicación
- `/actuator/metrics` - Métricas del sistema

## Tipos de Emergencia Soportados

- `ACCIDENTE_TRANSITO`
- `INCENDIO`
- `SALUD`
- `ROBO`
- `VIOLENCIA`
- `DESASTRE_NATURAL`
- `EMERGENCIA_MEDICA`
- `OTRO`

## Estados de Alerta

- `PENDIENTE` - Alerta recién creada, pendiente de revisión
- `ACTIVA` - Alerta en proceso de atención
- `RESUELTA` - Alerta atendida y cerrada

## Niveles de Prioridad

- `ALTA` - Requiere atención inmediata
- `MEDIA` - Atención en tiempo normal
- `BAJA` - Puede esperar

## Integración con otros Microservicios

Este microservicio está preparado para integrarse con:
- **Microservicio de Incidentes**: Para escalamiento de alertas
- **Microservicio de Usuarios**: Para validación de emisores
- **Microservicio de Notificaciones**: Para alertas en tiempo real

## Consideraciones de Desarrollo

- Todos los endpoints son reactivos (retornan Mono/Flux)
- Validación automática de campos obligatorios
- Manejo centralizado de excepciones
- Logging estructurado para monitoreo
- Documentación automática con OpenAPI
## Seguridad y configuración

- Las rutas de alertas requieren un JWT válido con un rol permitido. Los ciudadanos acceden a sus propias alertas; el personal autorizado accede a las de su organización y SUPER_ADMIN tiene acceso global. La cancelación y el agregado de evidencias están reservados al emisor. La eliminación requiere SUPER_ADMIN.
- La identidad se obtiene de los claims uid, user_id, id o sub; la organización, de organization_id, tenant_id, eid o mid del JWT. Las consultas de lectura filtran por esa organización en MongoDB; solo SUPER_ADMIN puede consultar globalmente y únicamente cuando el token no incluye organización. Se rechazan solicitudes sin organización cuando es necesaria. Las cabeceras y el cuerpo no establecen la identidad ni el tenant.
- Sin autenticación válida se responde 401; sin permiso, 403. Las rutas internas requieren un JWT OIDC con el rol de servicio correspondiente.
- La integración que enviaba evidencias mediante POST ahora debe autenticarse como el emisor; coordine este cambio con el servicio consumidor.

## Seguridad de Red y Despliegue (SEC-012)

- **Aislamiento en Red Privada**: `vg-ms-alertas` opera exclusivamente en la red privada `vg-network` (administrada por `vg-ms-api-gateway`).
- **Sin Exposición Pública de Puertos**: El archivo de despliegue `docker-compose.yml` no publica ningún puerto al host (`ports:` eliminado), utilizando únicamente `expose: 9003` para comunicación interna.
- **Ruta de Ingress a través del Gateway**: Todo el tráfico externo es encaminado exclusivamente a través de `vg-ms-api-gateway` (puerto 9000).
- **Protección de Endpoints Internos**: Las rutas `/internal/alerts/**` están aisladas de accesos públicos y requieren adicionalmente autenticación M2M OIDC con el rol `SVC_ALERTS_READ` (SEC-011). Las políticas de Ingress (`k8s/ingress.yaml`) y NetworkPolicy (`k8s/network-policy.yaml`) bloquean y omiten la exposición de `/internal/**`.
- **Manifiestos Kubernetes Disponibles**:
  - `k8s/service.yaml`: Define servicio `ClusterIP` interno en puerto 9003.
  - `k8s/ingress.yaml`: Restringe el enrutamiento público exclusivamente a `/api/alerts/**`.
  - `k8s/network-policy.yaml`: Restringe el acceso de red entrante exclusivamente desde el pod `vg-ms-api-gateway`.
- **Contrato de Roles Keycloak (SEC-006)**: El contrato del realm externo se encuentra verificado y documentado en `keycloak/PRS-realm.json`, confirmando que los claims `roles`, `realm_access.roles` y `resource_access.*.roles` corresponden a los roles normalizados consumidos por la aplicación.
- **Depuración Local Aislada**: Para depuración local directa sin gateway se puede ejecutar:
  ```bash
  docker compose run --rm -p 127.0.0.1:9003:9003 vg-ms-alertas
  ```

La consulta interna `GET /internal/alerts/{id}` requiere un JWT de servicio con el rol `SVC_ALERTS_READ` y un claim de organización (`organization_id`, `tenant_id`, `eid` o `mid`); la búsqueda se limita a esa organización. Los ciudadanos sin organización en su token mantienen acceso a sus propias alertas.

El archivo `keycloak/PRS-realm.json` describe el cliente confidencial `svc-vg-ms-alertas`, limitado al rol `SVC_ALERTS_READ`. Para importar el realm en un Keycloak propio, configura `SVC_ALERTAS_CLIENT_SECRET` en el entorno del proceso de Keycloak con un secreto generado de forma segura; el valor de `.env.example` es solo un marcador y no debe utilizarse en producción. Este archivo es una configuración de referencia: cambiarlo no modifica un realm ya desplegado, que debe configurarse y verificarse por separado.