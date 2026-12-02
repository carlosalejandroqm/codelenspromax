# CodeLens: analizador de código basado en microservicios

Primer previo, Microservicios (UFPS 2026). Carlos Alejandro Quiñones Martínez (1151805).

**Documentación:** la presentación del proyecto (análisis del sistema, arquitectura y
microservicios) está en [`docs/CodeLensProMax_Primer_Previo_Microservicios.pdf`](docs/CodeLensProMax_Primer_Previo_Microservicios.pdf).

CodeLens es una plataforma web que analiza el código de un proyecto, detecta fallos y
vulnerabilidades y muestra dónde mejorar. El código entra por tres vías: un **.zip**, una
**carpeta local** o un **repositorio Git**. El resultado es un panel con la nota, los puntajes,
los hallazgos (archivo y línea) y un plan de acción priorizado.

## Arquitectura

```
                    ┌──────────────────────────┐
  Navegador ───────▶│ Frontend Angular (:4200) │  SPA; en Docker la sirve nginx
                    └────────────┬─────────────┘
                                 │ /api/**  (Bearer JWT)
                    ┌────────────▼─────────────┐
                    │   API Gateway (:8080)    │  Spring Cloud Gateway
                    │ ruteo · JWT · CORS       │  valida el token y agrega X-User-Id
                    └──┬──────┬──────┬──────┬──┘
          /auth,/users │      │      │      │ /reports
          ┌────────────▼┐ ┌───▼────┐ │ ┌────▼──────────┐
          │ user-service│ │ source │ │ │ report-service│
          │   :8084     │ │ :8081  │ │ │    :8083      │
          └─────┬───────┘ └───▲────┘ │ └──────┬────────┘
                │   /analyses │  ┌───▼────────▼──┐
              H2 (users)      └──┤analysis :8082 │  (report → analysis → source
                                 └───────────────┘   se llaman directo, sin gateway)
```

| Servicio | Puerto | Responsabilidad | Base de datos |
|---|---|---|---|
| `gateway` | 8080 | Punto único de entrada. Enruta, valida el JWT y centraliza CORS. | — |
| `user-service` | 8084 | Registro, login (BCrypt) y emisión del token JWT. | H2 `user-db` |
| `source-service` | 8081 | Ingesta: clona el repo git (JGit), descomprime el .zip o la carpeta y hace el inventario de archivos. | H2 `source-db` + workspaces |
| `analysis-service` | 8082 | Motor de reglas: seguridad (inyección, secretos, criptografía), dependencias vulnerables, complejidad, duplicación y deuda técnica. | H2 `analysis-db` |
| `report-service` | 8083 | Veredicto, resumen ejecutivo y recomendaciones priorizadas (P0–P3). Exporta a Markdown y HTML. | H2 `report-db` |

El `analysis-service` puede además pedirle a **Claude** (API de Anthropic) que revise el código: ver
[Revisión con IA](#revisión-con-ia-claude).

- Hay **una base de datos por servicio** y ninguna tabla es compartida.
- Cada servicio tiene su propio `Dockerfile`.
- Todos los errores usan el mismo formato: `{timestamp, status, error, message, path}`.
- **Seguridad:** el gateway es el único que ve el token. Borra cualquier `X-User-Id` que mande el
  cliente y lo reemplaza por el del token, así que nadie puede suplantar a otro usuario. Cada
  servicio guarda el `ownerId` y el historial solo muestra lo del usuario autenticado.

**Stack:** Java 21, Spring Boot 3.3, Spring Cloud Gateway, JPA/H2, JGit, jjwt y Angular 18 (standalone + signals).

## Requisitos

| Herramienta | Versión | Instalar (macOS) |
|---|---|---|
| Java | **21** (Spring Boot 3.3 no arranca bien con JDKs más nuevos) | `brew install openjdk@21` |
| Maven | 3.9+ | `brew install maven` |
| Node.js | 20+ | `brew install node@20` |
| Docker | opcional | Docker Desktop o `brew install colima docker docker-compose` |

## Correr en local

### Opción A: con scripts (recomendada)

```bash
# 1) Backend: compila y levanta los 5 microservicios en segundo plano (usa Java 21 automáticamente)
#    Opcional, para activar la revisión con IA:  export ANTHROPIC_API_KEY=sk-ant-...
./scripts/run-local.sh            # la primera vez tarda en bajar dependencias
#    ./scripts/run-local.sh --skip-build   para arrancar sin recompilar

# 2) Frontend (otra terminal)
cd frontend
npm install
npm start                         # http://localhost:4200  (proxy /api -> gateway :8080)
```

Abre <http://localhost:4200>, crea una cuenta y analiza un proyecto.

- Logs: `logs/<servicio>.log`.
- Datos: `data/` (las bases H2 y el código importado).
- Para detener: `./scripts/stop-local.sh` y `Ctrl+C` en la terminal del frontend.

### Opción B: servicio por servicio (una terminal por cada uno)

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 21)   # o /opt/homebrew/opt/openjdk@21
mvn -DskipTests package
java -jar user-service/target/user-service.jar
java -jar source-service/target/source-service.jar
java -jar analysis-service/target/analysis-service.jar
java -jar report-service/target/report-service.jar
java -jar gateway/target/gateway.jar
```

### Opción C: Docker Compose (un contenedor por servicio)

```bash
cp .env.example .env              # cambia JWT_SECRET (y opcionalmente ANTHROPIC_API_KEY)
docker compose up --build         # frontend http://localhost:4200 · gateway http://localhost:8080
docker compose down               # (agrega -v para borrar los volúmenes de datos)
```

## Revisión con IA (Claude)

Las reglas estáticas son rápidas pero no entienden el código: no siguen el flujo de datos ni ven
errores de lógica. Si defines `ANTHROPIC_API_KEY`, el `analysis-service` agrega una etapa después
de las reglas en la que Claude revisa los archivos más relevantes y:

1. **Juzga cada hallazgo estático.** Si es real, sube su confianza; si es un falso positivo, lo baja
   a `INFO` con confianza 0.15 y queda marcado como *(Descartado por IA)*. Así deja de restar nota
   y de aparecer en el plan de acción, pero sigue visible.
2. **Encuentra errores nuevos** que las reglas no ven (nulos, recursos sin cerrar, concurrencia,
   control de acceso, validación, errores de lógica…). Entran como reglas `AI-*`
   (`AI-NULL-DEREFERENCE`, `AI-INJECTION`…) con su línea, evidencia y cómo corregirlo, y en la
   interfaz llevan la etiqueta **IA**.

Los de seguridad cuentan para la nota de seguridad; los bugs de lógica alimentan un sub-puntaje nuevo
de salud, **Fiabilidad**, que solo aparece cuando la IA revisó el proyecto.

En el reporte, la sección **Cómo intervino la IA** lo explica con los datos de cada análisis: qué
archivos revisó, cuántos hallazgos confirmó o descartó (y por qué), qué errores nuevos encontró, cuántos
tokens y segundos usó y cómo cambió la nota frente al resultado "solo reglas". Desde ahí se puede filtrar
la tabla de hallazgos por origen (reglas, nuevos de IA, confirmados, descartados).

Cómo está hecho (`analysis-service/src/main/java/com/codelens/analysis/ai/`):

- SDK oficial `com.anthropic:anthropic-java` con **salida estructurada**: Claude responde siempre un
  JSON con la forma de `FileReview` (no se parsea texto libre).
- Cada archivo va numerado junto con sus hallazgos estáticos; las peticiones salen en paralelo con un
  presupuesto de tiempo total (150 s) para no superar el timeout del gateway.
- **Las líneas donde las reglas vieron un posible secreto se omiten** antes de enviar el archivo, y
  los `.env` no se envían nunca.
- Si la IA falla (sin saldo, clave inválida, red), el análisis termina igual con los hallazgos de
  las reglas. Sin clave, la etapa ni se registra.

| Variable | Por defecto | Qué hace |
|---|---|---|
| `ANTHROPIC_API_KEY` | vacía (IA apagada) | Clave de la API. Se crea en <https://platform.claude.com>. |
| `CODELENS_AI_MODEL` | `claude-opus-5-5` | `claude-sonnet-5-5` o `claude-haiku-5-5` cuestan menos. |
| `CODELENS_AI_EFFORT` | `high` | `low`, `medium`, `high`, `xhigh`, `max`. Más esfuerzo = más preciso y más lento. |
| `CODELENS_AI_MAX_FILES` | `15` | Archivos revisados por análisis (los de hallazgos más graves primero). |
| `CODELENS_AI_TIME_BUDGET` | `150` | Segundos máximos de la etapa de IA. |
| `CODELENS_AI_ENABLED` | `true` | Interruptor general. |
| `ANTHROPIC_BASE_URL` | vacía (API oficial) | URL alternativa: un proxy corporativo o un simulador local para pruebas. |

> El código de los proyectos analizados se envía a la API de Anthropic. No actives la revisión con
> IA sobre código que no tengas permiso de compartir con un tercero.

Pruebas: `mvn -pl analysis-service test` (no llaman a la API: usan un cliente simulado y un servidor
HTTP local que imita a Anthropic).

## Despliegue en producción

Toda la plataforma corre en **un servidor con Docker** (6 contenedores + Caddy para HTTPS automático).
Se recomienda Ubuntu 24.04 con **4 GB de RAM** y 2 vCPU (las cinco JVM ocupan ~2.5 GB).

```bash
# 1) Una sola vez: preparar el servidor (Docker, swap, firewall)
ssh usuario@IP 'sudo bash -s' < deploy/setup-server.sh

# 2) Primer despliegue: copia el código y crea /opt/codelens/.env con un JWT_SECRET aleatorio
./deploy/deploy.sh usuario@IP
ssh usuario@IP nano /opt/codelens/.env      # completa DOMAIN y, si quieres IA, ANTHROPIC_API_KEY

# 3) Construye y levanta todo; Caddy saca el certificado HTTPS solo
./deploy/deploy.sh usuario@IP               # repetir este comando para cada actualización
```

- **Dominio:** sirve uno propio (registro `A` apuntando a la IP) o, sin dominio, `IP-con-guiones.sslip.io`
  (por ejemplo `203-0-113-10.sslip.io`), que funciona con HTTPS sin comprar nada.
- `docker-compose.prod.yml` solo publica los puertos 80/443 de Caddy, exige `JWT_SECRET` y `DOMAIN`,
  apaga la consola H2 y rota los logs.
- Los datos (bases H2, código importado, certificados) viven en volúmenes de Docker y sobreviven a
  cada despliegue. Copia de seguridad: `docker run --rm -v codelens_analysis-data:/d -v $PWD:/b alpine tar czf /b/analysis.tgz -C /d .`

## Cómo probar

### 1. Prueba automática de punta a punta

Con los servicios arriba:

```bash
./scripts/smoke-test.sh
SMOKE_GIT_URL=https://github.com/octocat/Hello-World ./scripts/smoke-test.sh   # incluye clonado git
```

La prueba recorre todo a través del gateway:

1. `401` sin token o con token falso.
2. Registro, `409` si el usuario ya existe y `401` con la contraseña incorrecta.
3. Login y `/users/me`.
4. Importa un proyecto de ejemplo con fallos conocidos, como `.zip` y como carpeta.
5. Lo analiza (nota F, hallazgos de SQLi, `eval`, secretos, MD5, `shell=True` y lodash vulnerable).
6. Genera el reporte (JSON, Markdown y HTML).
7. Verifica que otro usuario no ve ese historial, ni aunque falsifique `X-User-Id`.

### 2. En la interfaz

1. Crea una cuenta en `/register`.
2. **Nuevo análisis**, en cualquiera de las tres pestañas:
   - **Archivo .zip:** arrastra o elige un zip.
   - **Carpeta local:** elige una carpeta. El navegador la empaqueta y deja fuera `node_modules`, `.git`, `target`, `dist`…
   - **Repositorio Git:** pega la URL pública, por ejemplo `https://github.com/octocat/Hello-World`.
3. Mira el pipeline: cada paso muestra qué microservicio está trabajando.
4. En el reporte revisa la nota, los puntajes, el resumen, el plan de acción y los hallazgos
   (filtrables). Puedes descargar el `.md` o abrir el HTML imprimible.
5. En **Historial** aparecen solo tus reportes. **Salir** cierra la sesión.

### 3. A mano con curl

```bash
API=http://localhost:8080/api/v1
TOKEN=$(curl -s -X POST $API/auth/register -H 'Content-Type: application/json' \
  -d '{"username":"alejo","email":"alejo@ufps.edu.co","fullName":"Alejo","password":"secreto123"}' | jq -r .token)
# si ya existe: curl -s -X POST $API/auth/login -H 'Content-Type: application/json' -d '{"username":"alejo","password":"secreto123"}'

SRC=$(curl -s -X POST $API/sources/git -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"repositoryUrl":"https://github.com/octocat/Hello-World"}' | jq -r .id)
AN=$(curl -s -X POST $API/analyses -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d "{\"sourceId\":\"$SRC\"}" | jq -r .id)
curl -s -X POST $API/reports -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d "{\"analysisId\":\"$AN\"}" | jq '{verdict, grade, overallScore}'
```

## API (a través del gateway, `http://localhost:8080/api/v1`)

Todo exige `Authorization: Bearer <token>`, excepto `/auth/**`.

| Método | Ruta | Servicio | Descripción |
|---|---|---|---|
| POST | `/auth/register` | user | Crea la cuenta. Responde `201 {token, user}`. |
| POST | `/auth/login` | user | Acepta usuario o correo. Responde `{token, expiresAt, user}`. |
| GET | `/users/me` | user | Usuario autenticado. |
| POST | `/sources/git` | source | `{repositoryUrl, branch?, accessToken?}` |
| POST | `/sources/zip` | source | multipart `file` (.zip, hasta 200 MB) |
| POST | `/sources/folder` | source | multipart `file` (carpeta empaquetada) + `name` |
| GET | `/sources`, `/sources/{id}`, `/sources/{id}/files` | source | Snapshots del usuario e inventario de archivos. |
| POST | `/analyses` | analysis | `{sourceId}`. Ejecuta el análisis y lo devuelve completo. |
| GET | `/analyses`, `/analyses/{id}`, `/analyses/{id}/findings`, `/analyses/{id}/detail` | analysis | Análisis y hallazgos. |
| GET | `/rules`, `/rules/info`, `/languages` | analysis | Catálogo del motor. |
| POST | `/reports` | report | `{analysisId}`. Genera veredicto y recomendaciones. |
| GET | `/reports`, `/reports/{id}`, `/reports/{id}/markdown`, `/reports/{id}/html` | report | Historial y exportaciones. |

Cada servicio expone `GET /actuator/health` y una consola H2 en `/h2-console` (solo en desarrollo; en producción está apagada).

## Configuración (variables de entorno)

| Variable | Dónde | Por defecto |
|---|---|---|
| `JWT_SECRET` | gateway y user-service (debe ser el mismo, 32+ caracteres) | secreto de desarrollo |
| `JWT_TTL` | user-service | `8h` |
| `CORS_ALLOWED_ORIGINS` | gateway (un origen fuera de la lista recibe **403** sin cuerpo) | `http://localhost:*,http://127.0.0.1:*` |
| `USER_SERVICE_URI`, `SOURCE_SERVICE_URI`, `ANALYSIS_SERVICE_URI`, `REPORT_SERVICE_URI` | gateway | `http://localhost:808x` |
| `SOURCE_SERVICE_URL` | analysis-service | `http://localhost:8081` |
| `ANALYSIS_SERVICE_URL` | report-service | `http://localhost:8082` |
| `GATEWAY_URL` | frontend (nginx en Docker) | `http://gateway:8080` |
| `ANTHROPIC_API_KEY`, `CODELENS_AI_*` | analysis-service | IA apagada (ver [Revisión con IA](#revisión-con-ia-claude)) |
| `DOMAIN` | Caddy y gateway (solo producción) | — |

## Estructura

```
primer-previo-microserv/
├── pom.xml                 # POM padre (Spring Boot 3.3 + Spring Cloud 2023)
├── gateway/                # API Gateway + filtro JWT
├── user-service/           # usuarios y tokens
├── source-service/         # ingesta git / zip / carpeta
├── analysis-service/       # motor de reglas (resources/rules/*.json) + revisión con Claude (ai/)
├── report-service/         # reportes y playbooks de recomendaciones
├── frontend/               # Angular 18 (pages/, core/, shared/) + Dockerfile nginx
├── docs/                   # presentación del proyecto (PDF)
├── docker-compose.yml      # + .override.yml (local) y .prod.yml (servidor)
├── deploy/                 # setup-server.sh · deploy.sh · Caddyfile
└── scripts/                # run-local.sh · stop-local.sh · smoke-test.sh
```
