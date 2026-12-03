# Despliegue en Dokploy: login por password grant + credenciales por servicio (SEC-002 / SEC-011)

Todo está probado en local con este mismo compose. En Dokploy hay que hacer lo siguiente, **en este orden**.
El Atlas es compartido con local: los pasos de datos (6 y 8) son irreversibles y van al final.

## 1. Keycloak (no necesita ser público)
El login es con los formularios propios: la web y la app envían DNI/RUC + contraseña a vg-ms-auth, que las valida
contra Keycloak (password grant). Navegadores y teléfonos nunca hablan con Keycloak.
- `KEYCLOAK_PUBLIC_URL`: URL con la que se publica la consola de administración (o la interna `http://keycloak:8090`).
  Es el `iss` de los tokens.
- `KEYCLOAK_ISSUER_URI` = `KEYCLOAK_PUBLIC_URL` + `/realms/PRS` (lo validan todos los micros).
- Los 7 `SVC_*_CLIENT_SECRET` (`openssl rand -hex 32`; no reusar los de local).

## 2. Realm de producción (realm ya importado)
Desde `vg-ms-api-gateway/`, con el `.env` de producción:
- `./keycloak/apply-service-clients.sh <url>`: roles `SVC_*` y clientes `svc-*`.
- `python3 keycloak/migrate-bcrypt-hashes.py` (idempotente): contraseñas de Mongo a Keycloak.
- `python3 keycloak/disable-orphan-ruc-accounts.py` (dry run) y luego `--disable`.
  (Los scripts Python usan `http://localhost:8090`: correrlos con un túnel a ese Keycloak o editar `KC`.)

## 3. Imágenes y variables de los micros
| Servicio | Imagen | Variables nuevas |
|---|---|---|
| keycloak | `andrehermoza/prs-keycloak:26.2.4-3` | paso 1 |
| vg-ms-auth | `andrehermoza/vg-ms-auth:3.8` | `SVC_CLIENT_SECRET=${SVC_AUTH_CLIENT_SECRET}` |
| vg-ms-usuarios | `andrehermoza/vg-ms-usuarios:3.11` | `SVC_CLIENT_SECRET=${SVC_USUARIOS_CLIENT_SECRET}` |
| vg-ms-castigos | `andrehermoza/vg-ms-castigos:3.5` | `SVC_CLIENT_SECRET=${SVC_CASTIGOS_CLIENT_SECRET}` |
| vg-ms-municipalidades | `andrehermoza/vg-ms-municipalidades:1.8` | `SVC_CLIENT_SECRET=${SVC_MUNICIPALIDADES_CLIENT_SECRET}` |
| vg-ms-entidades / incidentes / subasignacion | builds de `develop` (SEC-011) | `SVC_CLIENT_SECRET` de cada uno |
| vg-ms-alertas | build de `develop` (SEC-011) | ninguna (solo recibe) |
| vg-ms-api-gateway | `andrehermoza/vg-ms-api-gateway:2.22` | ninguna |

Todos: `KEYCLOAK_TOKEN_URI=http://keycloak:8090/realms/PRS/protocol/openid-connect/token` (ya en el anchor del compose)
y **quitar `INTERNAL_API_TOKEN`**. Los micros SEC-011 se despliegan juntos: uno viejo con uno nuevo = 401 entre ellos.

## 4. Web y gateway
- Web: build de producción de `develop` (formulario propio; usa la API pública).
- Gateway 2.21 con auth 3.8 (login de municipalidad por RUC reabierto).

## 5. Comprobación
- Login web con un titular de municipalidad (RUC) y con SUPER_ADMIN (DNI); contraseña incorrecta = 401.
- Llamada entre micros: castigar desde una alerta (castigos → usuarios/alertas/incidentes con tokens `svc-*`).

## 6. Datos municipalidades (irreversible, con backup de Atlas)
`python3 keycloak/unset-password-hashes.py municipalities` (dry run) y luego `--apply`.

## 7. Móvil
Build `production`/`preview` de EAS (solo `EXPO_PUBLIC_API_URL`); probar login, biometría y borrar cuenta.

## 8. Datos usuarios (irreversible, después del móvil nuevo publicado)
`python3 keycloak/unset-password-hashes.py users` y luego `--apply`. Después: plan Task 9 en código
(quitar `passwordHash` de vg-ms-usuarios y los logins antiguos de vg-ms-auth).
