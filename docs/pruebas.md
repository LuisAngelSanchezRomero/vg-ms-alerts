# Pruebas en cualquier PC: Selenium y OWASP ZAP

No necesitan el `.env`, Atlas, ni el stack normal encendido. Usan datos ficticios y las imágenes publicadas, así que no compilan nada. Los comandos son iguales en PowerShell, CMD, Git Bash, macOS y Linux.

## Qué instalar

| Programa | Para qué | Nota |
|---|---|---|
| Git | Clonar | |
| Docker Desktop (en Linux, Docker Engine con Compose) | ZAP y Selenium | Debe estar abierto y usar contenedores Linux. En Windows necesita WSL 2 y la virtualización activada en la BIOS |
| Node 22 o superior | Solo Selenium | |

**Recursos:** 8 GB de RAM, con unos 2 GB libres para Docker, y unos 12 GB libres en el disco. No ejecute las dos pruebas a la vez y, si puede, apague antes el stack normal. **La primera vez necesita Internet** para descargar las imágenes. Selenium también descarga su paquete y, si no está instalado, Chrome: hágalo antes de presentar.

Clone los dos repositorios en la misma carpeta. **Use `-b develop`:** la rama por defecto de ambos es `main`, que no tiene estas pruebas.

```bash
git clone -b develop https://gitlab.com/vallegrande/as241s5_prs1/backend/vg-ms-api-gateway.git
git clone -b develop https://gitlab.com/vallegrande/as241s5_prs1/frontend/web.git
```

```text
mi-carpeta/
├── vg-ms-api-gateway/
└── web/
```

## Seguridad: OWASP ZAP

Desde `vg-ms-api-gateway`:

```bash
docker compose -f zap/docker-compose.yml run --rm zap
```

Analiza, uno por uno, **users, penalties y municipalities**. Cada uno pasa por dos pruebas:

1. **`anonymous` (sin token):** las rutas protegidas deben responder 401.
2. **`token` (ataque con sesión):** con un token temporal de SUPER_ADMIN, busca inyección SQL, de comandos y de código, XSS, XXE y acceso a archivos, entre otros.

Al final muestra `PASSED` o `FAILED` por servicio. Los reportes quedan en `zap-report/<servicio>/anonymous.html` y `token.html`. El contenedor de ZAP se elimina y Mongo se detiene solo. Para borrar también el resto: `docker compose -f zap/docker-compose.yml down -v`.

La red es interna, sin Internet. Las reglas que hacen fallar la prueba están en `zap/rules.tsv`. No incluye inyección NoSQL, porque la imagen de ZAP no trae esa regla. Cada microservicio explica las pruebas con más detalle en su `docs/pruebas.md`, y su pipeline ejecuta el mismo análisis.

## Funcional: Selenium

Desde `web`:

```bash
npm run e2e:castigos
```

Usa `e2e/docker-compose.yml` de este repositorio. Los pasos están en `docs/calidad/selenium-castigos.md` del repositorio web.

## Tiempos y memoria medidos (30/11/2026, en una Mac ARM con las imágenes ya descargadas)

| Prueba | Normal | Con el procesador limitado | Memoria máxima de los contenedores |
|---|---|---|---|
| ZAP (3 servicios) | 2 min 14 s | 7 min 50 s (0,75 procesadores para ZAP) | 1,8 GB |
| Selenium, con pausas cortas y sin ventana | 57 s | 1 min 52 s (0,2 procesadores por contenedor) | 1,1 GB, sin contar Chrome |

Selenium también pasó con las imágenes para Intel/AMD, emuladas. Las dos pruebas pasaron con finales de línea de Windows (CRLF). **No se han ejecutado en una PC con Windows.** MongoDB 4.4 se usa porque, a diferencia de las versiones 5 y posteriores, no exige un procesador con AVX.

## Si algo falla

| Mensaje o problema | Qué hacer |
|---|---|
| `Docker no responde` o `Cannot connect to the Docker daemon` | Abra Docker Desktop y espere a que termine de iniciar |
| Falta la carpeta `zap`, o npm responde `Missing script: "e2e:castigos"` | El clon está en `main`: ejecute `git switch develop` en ese repositorio |
| `No se encontró vg-ms-api-gateway` | Clónelo junto a `web`, o indique su carpeta en la variable `API_GATEWAY_DIR` |
| `Selenium necesita Node 22` | Actualice Node |
| Error al descargar una imagen | Revise Internet, el espacio en disco y que la red no bloquee Docker Hub |
| El entorno no arranca o se cierra | Cierre otros programas y apague el stack normal |
| PowerShell bloquea `npm` (`running scripts is disabled`) | Use CMD, o escriba `npm.cmd run e2e:castigos` |

**Versiones:** al publicar imágenes nuevas, cámbielas también en `zap/docker-compose.yml` y `e2e/docker-compose.yml`. Estas pruebas analizan las imágenes publicadas, no el código local.
