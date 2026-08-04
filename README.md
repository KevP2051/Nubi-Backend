# Numi — API de finanzas personales

Backend de una aplicación de finanzas personales: registro de ingresos y gastos,
planificación mensual, presupuestos, metas de ahorro y estadísticas. Un único
balance por usuario, sin cuentas bancarias ni transferencias.

- **Diseño completo**: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)
- **Trampas del stack** (Boot 4 / PG 18): [docs/STACK-NOTES.md](docs/STACK-NOTES.md)

## Stack

Java 21 · Spring Boot 4.0.7 · Spring Security 7 · Spring Data JPA · PostgreSQL 18
· Redis 8 · Flyway · JWT (JJWT) · MapStruct · Bucket4j · ShedLock ·
springdoc-openapi · Docker

## Arrancar

Requisito único: **Docker**. No hace falta JDK ni Maven en el host — el build
ocurre dentro del contenedor.

```bash
cp .env.example .env
# Genera el secreto JWT (HS512 exige 64 bytes; una clave corta impide arrancar):
openssl rand -base64 64
# pégalo en JWT_SECRET, y pon una POSTGRES_PASSWORD

docker compose up -d --build
```

| | |
|---|---|
| API | http://localhost:8080 |
| Swagger UI | http://localhost:8080/swagger-ui.html |
| OpenAPI JSON | http://localhost:8080/v3/api-docs |
| Health | http://localhost:8080/actuator/health |
| Postgres | `localhost:5433` (5432 suele estar ocupado por otro proyecto) |
| Redis | `localhost:6379` (rate limiting) |

```bash
docker compose logs -f api     # logs
docker compose down            # parar
docker compose down -v         # parar y borrar los datos
```

## Tests

Usan Testcontainers con el **mismo Postgres 18 que producción** (no H2: no
reproduce `NUMERIC`, `jsonb`, los índices parciales ni los índices sobre
expresión que el esquema da por hechos).

Dos convenciones de nombre, y la diferencia importa:

- `*Test` → Surefire, fase `test`. Unitarios.
- `*IT` → **Failsafe**, fase `verify`. Integración.

Una clase `*IT` sin el plugin de Failsafe configurado **no se ejecuta y el build
igualmente pasa en verde**. Si añades tests de integración, corre `verify`, no
`test`, y comprueba que el número de tests ejecutados sube.

Los `*IT` de auth corren **sin `@Transactional`** a propósito: la rotación de
tokens y la detección de reuso dependen de commits reales. Envolverlos en una
transacción de test los haría pasar por caminos que no son los de producción — de
hecho así fue como se detectó que la revocación por reuso se perdía en un rollback.

```bash
docker run --rm \
  -v "$PWD:/build" -v numi-m2:/root/.m2 \
  -v /var/run/docker.sock:/var/run/docker.sock \
  -e TESTCONTAINERS_HOST_OVERRIDE=host.docker.internal \
  --add-host=host.docker.internal:host-gateway \
  -w /build eclipse-temurin:21-jdk-alpine \
  sh -c "apk add --no-cache docker-cli && ./mvnw verify"
```

Con un JDK 21 en el host, basta `./mvnw verify`.

## Estructura

```
src/main/java/com/numi/
├── common/            # shared kernel: no depende de ningún módulo
│   ├── config/        # OpenAPI, auditoría JPA, CORS
│   ├── domain/        # BaseEntity (UUID v7 + auditoría)
│   ├── exception/     # ErrorCode, GlobalExceptionHandler (RFC 7807)
│   └── security/      # AuthenticatedUser
└── modules/
    └── auth/security/ # JwtService, filtro, SecurityConfig
```

Los módulos se comunican por interfaces de servicio, nunca por repositorios o
entidades ajenas. El grafo de dependencias está en
[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md#2-grafo-de-dependencias-entre-módulos)
y es acíclico por diseño.

## Contrato de errores

Todos siguen RFC 7807 (`application/problem+json`), **sin excepción** — incluidos
los que genera Spring:

```json
{
  "type": "https://numi.app/errors/token-expired",
  "title": "Token expirado",
  "status": 401,
  "detail": "El token de acceso ha expirado",
  "instance": "/api/v1/transactions",
  "code": "TOKEN_EXPIRED",
  "timestamp": "2026-07-16T03:10:43.770910954Z"
}
```

Ramifica sobre **`code`**: es un enum estable y parte del contrato. `title` y
`detail` son prosa y pueden cambiar. Los `500` traen además un `traceId` que
localiza el stacktrace en los logs.

`401 TOKEN_EXPIRED` significa "renueva con `/auth/refresh`".
`401 TOKEN_INVALID` significa "vuelve al login".

## Autenticación

| Método | Ruta | Auth |
|---|---|---|
| POST | `/api/v1/auth/register` | pública |
| POST | `/api/v1/auth/login` | pública |
| POST | `/api/v1/auth/refresh` | pública |
| POST | `/api/v1/auth/forgot-password` | pública |
| POST | `/api/v1/auth/reset-password` | pública |
| POST | `/api/v1/auth/logout` | token |
| POST | `/api/v1/auth/change-password` | token |

**Access token**: JWT HS512, 15 minutos, sin consulta a BD en cada petición. Por
eso no se puede revocar: al cerrar sesión sigue siendo válido hasta que caduca.

**Refresh token**: opaco (256 bits aleatorios), 30 días, guardado **hasheado**
(SHA-256) en BD. Es opaco justamente para poder revocarlo.

**Rotación**: cada `/refresh` invalida el token usado y emite uno nuevo. Guarda
siempre el último.

**Detección de reuso**: reenviar un refresh ya consumido revoca **todas** las
sesiones del usuario. Si un token aparece dos veces es que existen dos copias, y
no hay forma de saber cuál es la legítima. Consecuencia práctica: al depurar, no
repitas una petición de refresh o cerrarás tu propia sesión.

**Cambiar o restablecer la contraseña** cierra todas las sesiones.

```bash
curl -X POST localhost:8080/api/v1/auth/register -H 'Content-Type: application/json' \
  -d '{"email":"tu@email.com","password":"unaClaveSegura123","fullName":"Tu Nombre"}'
```

### Rate limiting

Los endpoints de autenticación están limitados. Los contadores viven en **Redis**
(Bucket4j), no en memoria: con varias instancias un límite local significaría que
3 réplicas permiten 3× los intentos, y un reinicio regalaría cupo nuevo a todos.

**Dos capas que protegen de ataques distintos:**

| Clave | Por defecto | Frena |
|---|---|---|
| `login` **por cuenta** (email) | 5 / 15 min | Fuerza bruta contra TU cuenta, aunque venga de mil IPs |
| `login-per-ip` **por máquina** | 20 / 15 min | *Password spraying*: una contraseña común contra muchas cuentas |
| `register` por IP | 3 / 1 h | Creación masiva de cuentas |
| `password-reset` por IP y email | 3 / 1 h | Spam a un buzón ajeno |

**El límite por IP es más laxo a propósito, y no es descuido.** En una oficina
detrás de NAT decenas de personas comparten IP: con 5 intentos, cinco despistados
dejarían sin login a toda la empresa, y el que se equivoca de contraseña no es el
atacante. Cada cuenta ya está protegida por su propio cupo; el de IP solo tiene
que hacer impráctico el barrido masivo.

Al superarlo: **429** con `Retry-After` y el `code` `RATE_LIMIT_EXCEEDED`.
Las cabeceras `X-RateLimit-*` reflejan el cupo **de la IP** — el filtro no conoce
el email, así que puedes ver `Remaining: 9` y recibir 429 igualmente por haber
agotado el cupo de tu cuenta.

**Si Redis cae, se deja pasar la petición** (fail-open) y se registra un `ERROR`.
Es deliberado: rechazar todo convertiría la caída de un componente auxiliar en una
caída total del login — un DoS autoinfligido, y bastaría con atacar Redis. **Esos
`ERROR` hay que monitorizarlos**: son la única señal de que la protección está
ausente.

> **`trust-forwarded-for` está en `false`.** Si despliegas detrás de un proxy
> (nginx, ALB, Cloudflare), **actívalo** o todos los usuarios compartirán la IP del
> balanceador. Pero solo si el proxy reescribe `X-Forwarded-For` y es el único
> camino hasta la app: confiar en esa cabecera sin proxy delante permite falsearla
> en cada intento, y el límite deja de existir.

Numi **no usa Spring Data Redis**, solo Lettuce a pelo para Bucket4j. El starter
traería un health contributor que pondría `/actuator/health` en DOWN si Redis cae
— y como la app sigue funcionando (fail-open), el orquestador reiniciaría
contenedores sanos por un componente auxiliar.

### Recuperación de contraseña

`EmailSender` es el puerto; hay dos implementaciones, elegidas por
`numi.mail.provider`:

| `provider` | Implementación | Cuándo |
|---|---|---|
| `log` (default) | `LoggingEmailSender` — **escribe el código en el log** en vez de enviarlo (`docker compose logs api \| grep -A4 "EMAIL SIMULADO"`) | dev y tests, siempre. **No apto para producción**: cualquiera con acceso a los logs podría cambiar contraseñas ajenas. |
| `resend` (default en el perfil `prod`) | `ResendEmailSender` — `POST /emails` a la API de Resend con un `RestClient`, sin SDK | producción, o para probar el envío real en local |
| `smtp` | `SmtpEmailSender` — vía `spring-boot-starter-mail` | un entorno con servidor de correo propio |

El correo no lleva un enlace clicable — la app no tiene sitio web público donde
aterrizar — sino un **código de 6 dígitos** que el usuario teclea en la pantalla
"Nueva contraseña". Las plantillas HTML viven en `resources/email/` y se abren en
el navegador tal cual para iterar el diseño.

Variables (ver `.env.example` para dev, `.env.production` para el panel del proveedor):

```
MAIL_PROVIDER=resend
MAIL_FROM=Nubi <no-reply@tudominio.com>
RESEND_API_KEY=re_...
```

Mientras el dominio no esté verificado en `resend.com/domains`, el único remitente
que Resend acepta es `onboarding@resend.dev`, y solo deja enviar al email de la
propia cuenta.

## Entornos

Un perfil, un entorno. **`application.yml` no decide a qué base de datos ni a qué
Redis se conecta nadie**: eso lo pone cada perfil, porque es justo lo que los
distingue.

| | dev (`application-dev.yml`) | prod (`application-prod.yml`) |
|---|---|---|
| Postgres | contenedor de `docker-compose`, `sslmode=disable` | Neon, `sslmode=require` |
| Redis | contenedor de `docker-compose`, sin credenciales | Upstash, `REDIS_URL=rediss://...` |
| Correo | `log` — no sale nada | `resend` |
| Si falta una variable | arranca igual: todo tiene default local | **no arranca** |

Esa última fila es la que importa. En prod ninguna credencial tiene valor por
defecto, así que un despliegue con una variable mal escrita falla al iniciar en
vez de levantar contra localhost —o contra otro entorno— y descubrirse cuando
falten datos. `EnvironmentSeparationTest` lo vigila.

Redis acepta dos formas y usa la URL si está presente: en local hay un contenedor
en `localhost:6379` sin nada, y un Redis gestionado entrega una URL con TLS y
contraseña dentro, que no caben en un par host/puerto.

**Los `.env` no los lee la app**, no hay librería dotenv en el proyecto:

- `.env` — lo lee `docker compose` para rellenar sus `${...}` y pasar variables al
  servicio `api`. Solo desarrollo.
- `.env.production` — no lo lee nadie. Es la lista para copiar al panel del
  proveedor donde se despliegue. Está en `.gitignore`.

## Users

| Método | Ruta | |
|---|---|---|
| GET | `/api/v1/users/me` | Perfil |
| PATCH | `/api/v1/users/me` | Actualizar nombre |
| GET | `/api/v1/users/me/preferences` | Configuración |
| PUT | `/api/v1/users/me/preferences` | Reemplazar configuración |

Todo cuelga de `/me`: **no existe `/users/{id}`**. El userId sale siempre del
token, nunca de la URL, así que pedir el perfil de otro no es que esté prohibido
— es que no se puede expresar.

**El email no se cambia por `PATCH`.** Es la identidad de login y el canal de
recuperación: cambiarlo sin verificar la dirección nueva convierte un typo en una
pérdida de cuenta irreversible. Mandarlo en el cuerpo se ignora en silencio.
Cuando exista verificación (el estado `PENDING_VERIFICATION` está reservado para
eso), irá en su propio endpoint. La contraseña se cambia en
`/api/v1/auth/change-password`.

**Preferencias con `PUT`, no `PATCH`**: hay que enviar los seis campos. Dos no
son cosméticos:

- `timezone` decide qué es "hoy" y "esta semana" en dashboard y reports. El
  servidor va en UTC.
- `monthStartDay` (1–28) decide qué es "este mes": 1 = mes natural, 15 = ciclo de
  quincena a quincena. El tope es 28 porque un ciclo que empiece el 30 no existe
  en febrero.

Se validan contra la realidad, no solo contra un patrón: `timezone` contra los
IDs IANA de la JVM (un offset crudo como `+05:00` se rechaza — no tiene reglas de
horario de verano) y `currency` contra ISO 4217 (`XYZ` cumpliría el `^[A-Z]{3}$`
de la BD y entraría).

## Categories

| Método | Ruta | |
|---|---|---|
| GET | `/api/v1/categories?type=&includeArchived=` | Listar |
| GET | `/api/v1/categories/{id}` | Consultar |
| POST | `/api/v1/categories` | Crear |
| PUT | `/api/v1/categories/{id}` | Actualizar nombre, icono, color |
| DELETE | `/api/v1/categories/{id}` | **Archivar** |
| POST | `/api/v1/categories/{id}/restore` | Restaurar |

**Al registrarse, cada usuario recibe una copia** de las 17 categorías por
defecto (12 de gasto, 5 de ingreso). Son suyas: puede renombrarlas, recolorearlas
y archivarlas. Editar el catálogo (`V4__default_categories.sql`) **no afecta a los
usuarios ya registrados** — nadie quiere que le renombren sus categorías por un
deploy.

**`DELETE` archiva, no borra.** Desaparece de los selectores pero sigue
resolviendo en el historial: borrarla dejaría movimientos pasados sin clasificar.
Su nombre queda libre para reutilizarse, así que restaurarla puede dar 409 si otra
lo tomó entretanto.

**El tipo no se puede cambiar.** Convertiría los movimientos ya clasificados en lo
contrario de lo que son: un gasto de 200k en "Mercado" pasaría a sumar al balance.
Si el tipo es erróneo, archiva y crea la correcta.

Unicidad por `(usuario, nombre, tipo)` ignorando mayúsculas, solo entre las
activas. Tener "Otros" de gasto y "Otros" de ingreso es legítimo y viene así de
fábrica.

**La categoría de Ahorro** lleva `systemKey = SAVINGS`. Se puede renombrar
("Guardadito") pero **no archivar**: la fase 6 la necesita para materializar los
aportes a metas como gasto real (decisión #3 del diseño), y la busca por
`systemKey` justamente porque el nombre puede cambiar.

## Transactions

| Método | Ruta | |
|---|---|---|
| GET | `/api/v1/transactions` | Listar (paginado y filtrable) |
| GET | `/api/v1/transactions/summary` | Totales de un rango |
| GET | `/api/v1/transactions/{id}` | Consultar |
| POST | `/api/v1/transactions` | Registrar |
| PUT | `/api/v1/transactions/{id}` | Editar |
| DELETE | `/api/v1/transactions/{id}` | Eliminar (borrado real) |

**El tipo no se envía: lo determina la categoría.** Elegir "Mercado" ya significa
que es un gasto. Aceptarlo por separado solo crearía una forma de contradecirse.
Tampoco se envían `currency` (sale de tus preferencias y queda congelada) ni
`source` (los movimientos creados por esta vía son `MANUAL` por definición).

**El importe siempre es positivo**; el signo lo aporta el tipo. Así ninguna
consulta depende de que quien insertó recordara poner el menos.

**Se admiten fechas futuras** para agendar, pero no cuentan para el *balance
actual* (fase 7). `/summary` en cambio es literal: suma lo que haya en el rango.

Filtros combinables con AND: `from`, `to`, `type`, `categoryId`, `minAmount`,
`maxAmount`, `source`, `search`. Ordenable solo por `transactionDate`, `amount`,
`createdAt` y `description` — cualquier otro campo da 422, no un JOIN inesperado.
Tamaño de página topado a 100.

```bash
curl -H "Authorization: Bearer $TOKEN" \
  'localhost:8080/api/v1/transactions?type=EXPENSE&from=2026-07-01&search=mercado&sort=amount,desc'
```

### Integridad garantizada por el motor, no por el servicio

El tipo está denormalizado en `transactions` (los reportes filtran por él en cada
consulta y el join saldría caro). Para que no pueda desincronizarse, hay una **FK
compuesta** `(category_id, type) → categories(id, type)`: es *imposible* insertar
una transacción cuyo tipo contradiga al de su categoría, venga de JPA, de un
script o de un `psql`. La FK a categoría es `ON DELETE RESTRICT`, así que borrar
una categoría nunca puede llevarse por delante el historial.

Los importes son `NUMERIC(19,4)` con `CHECK (amount > 0)`. Nunca `float`: `0.1 +
0.2` en binario no da `0.3`, y ese error se acumula movimiento a movimiento.

## Monthly Planning y Budgets

Son **dos cosas distintas** (decisión #4 del diseño):

| | Monthly Plan | Budget |
|---|---|---|
| Naturaleza | Pronóstico | Límite |
| Momento | Antes del mes | Durante el mes |
| Pregunta | "¿Cuánto espero?" | "¿Cuánto me permito?" |
| Efecto | Ninguno | Genera estados y alertas |

| Método | Ruta | |
|---|---|---|
| GET | `/api/v1/monthly-plans?year=` | Listar |
| GET/POST/PUT/DELETE | `/api/v1/monthly-plans[/{id}]` | CRUD |
| GET | `/api/v1/monthly-plans/{year}/{month}` | Detalle con ítems |
| GET | `/api/v1/monthly-plans/{year}/{month}/execution` | **Plan vs realidad** |
| POST/PUT/DELETE | `/api/v1/monthly-plans/{id}/items[/{itemId}]` | Líneas por categoría |
| GET/POST/PUT/DELETE | `/api/v1/budgets[/{id}]` | CRUD |
| GET | `/api/v1/budgets/{year}/{month}/tracking` | **Seguimiento en vivo** |
| POST/PUT/DELETE | `/api/v1/budgets/{id}/categories[/{limitId}]` | Límites |
| POST | `/api/v1/budgets/from-plan/{year}/{month}` | Plan → presupuesto |
| POST | `/api/v1/budgets/{id}/copy-from/{year}/{month}` | Clonar otro mes |

**El gasto consumido no se almacena en ninguna parte.** No hay `spent_amount` ni
contadores: cada consulta de `tracking` lo suma en Postgres. Un contador habría
que mantenerlo al crear, editar, borrar y recategorizar cada movimiento, y a la
primera que se escapara un camino el presupuesto mentiría en silencio. Borra un
movimiento y el seguimiento lo refleja al instante, sin nada que recalcular.

**Exceder un límite no bloquea nada.** El estado pasa a `EXCEEDED` y ya: el
dinero se gastó, y no dejarte anotarlo haría que la app mintiera sobre tu
balance. Estados: `OK` (< umbral), `WARNING` (umbral–límite), `EXCEEDED` (≥ 100%).

**`unbudgetedSpending`** es lo gastado en categorías sin límite. Se expone aparte
porque no cuenta para ningún estado — sin ese dato, tener todos los límites en OK
no significaría que vas bien.

**Solo se pueden limitar categorías de gasto**, y es imposible a nivel de motor:
`budget_category_limits` tiene una columna fija a `'EXPENSE'` que forma una FK
compuesta contra `categories(id, type)`. Limitar cuánto ingresas no significa nada.

**Un plan `CLOSED` es inmutable** — un pronóstico reescribible una vez conoces el
resultado no sirve para aprender nada. Su única operación permitida es reabrirse.

`POST /budgets/from-plan/{year}/{month}` vive en budgets y no en planning
(el diseño lo situaba en `/monthly-plans/{id}/generate-budget`) porque el grafo de
dependencias va `budget → planning`: al revés lo invertiría.

### Qué significa "un mes"

Hoy, **el mes natural**: julio es del 1 al 31. El campo `monthStartDay` (1–28)
existe en preferencias y se puede leer y escribir, pero **los cálculos aún no lo
respetan**. Todo rango de período se resuelve en `common/util/PeriodUtils`, que es
el único sitio donde habrá que tocarlo para activarlo — budgets, planning,
dashboard y reports lo heredarán sin cambios.

## Savings Goals

Con un **único balance**, una meta de ahorro no es una cuenta: es un apartado
contable. Sin `current_amount`: el progreso se suma desde las contribuciones.

**El ciclo del dinero** (decisión #3). Con `createTransaction: true`:

| | Movimiento | Categoría | Balance |
|---|---|---|---|
| `DEPOSIT` | gasto | `Ahorro` (`SAVINGS`) | baja |
| `WITHDRAWAL` | ingreso | `Retiro de ahorro` (`SAVINGS_WITHDRAWAL`) | sube |

Las dos son **una pareja**, y ahí el diseño tenía un hueco: la decisión #3 solo
contemplaba la de gasto. Sin la de ingreso, el ciclo no cuadra:

```
Aparto 500k  → EXPENSE "Ahorro"   → −500k
Compro vuelo → EXPENSE "Viajes"   → −500k      total −1M por un viaje de 500k ❌
```
```
Aparto 500k  → EXPENSE "Ahorro"            → −500k
Retiro 500k  → INCOME  "Retiro de ahorro"  → +500k
Compro vuelo → EXPENSE "Viajes"            → −500k      total −500k ✅
```

Con `createTransaction: false` solo se apunta el apartado y el balance no cambia:
sirve para cargar ahorro que ya tenías antes de usar Numi.

Ninguna de las dos categorías se puede archivar. `COMPLETED` no se puede fijar a
mano: se alcanza aportando, y se revierte solo si retiras por debajo del objetivo.

## Templates

Una plantilla es una **colección** (decisión #2): "Netflix" tiene un ítem,
"Gastos fijos" puede tener cuatro. Un ítem sin `amount` es un gasto de importe
variable (la factura de la luz): se pide al aplicar.

**`POST /templates/{id}/apply` con `dryRun: true` no escribe nada** y devuelve
exactamente lo que crearía — es lo que permite confirmar antes de tocar el
balance. `target` elige entre `TRANSACTIONS` (movimientos reales) y
`MONTHLY_PLAN` (rellenar la planificación).

Los ítems que no se pueden aplicar (sin importe, categoría archivada, categoría
ya en el plan) se **omiten** y salen en `skipped` con el motivo, en vez de
abortar toda la operación.

## Recurring Transactions

**`autoPost: false` por defecto**: el scheduler deja una ocurrencia `PENDING` que
confirmas tú. Un movimiento que aparece solo en tu balance sin que lo autorices es
dinero que la app se inventa; actívalo para lo que de verdad es fijo (el arriendo),
no para lo que puede variar de precio.

**El recorte de día no salta meses.** Una regla mensual del 31:

```
31-ene → 28-feb (recortado) → 31-mar (¡recuperado!) → 30-abr → 31-may
```

El día original sobrevive a los meses cortos porque todo se calcula desde
`startDate`, nunca encadenando sumas sobre el resultado anterior — eso perdería
el 31 para siempre en cuanto pasara por febrero.

**Borrar una regla NO borra sus movimientos**: fueron gastos reales. Borras la
regla para dejar de pagar, no para fingir que nunca pagaste.

Una regla vieja genera como máximo **24 ocurrencias por ejecución**: reactivar
una de hace tres años no puede desplomar el balance de golpe.

### Scheduler

| Job | Cron (UTC) | |
|---|---|---|
| `recurringGeneration` | 00:15 | Genera las ocurrencias vencidas |
| `tokenCleanup` | 03:00 | Purga refresh y reset tokens caducados |

Configurables por entorno (`SCHEDULER_RECURRING_CRON`, `SCHEDULER_ENABLED`).

**Idempotente por diseño.** La restricción única `(recurring_transaction_id,
scheduled_date)` hace que correr el job dos veces —un reintento, un reinicio, dos
instancias— no pueda duplicar el arriendo de nadie. No depende de que el código
recuerde lo que hizo: lo garantiza Postgres.

**ShedLock** (sobre la misma base de datos, sin Redis) evita además el trabajo
duplicado: con N instancias, solo una ejecuta. `usingDbTime()` usa el reloj de
Postgres, no el de cada contenedor, para que dos relojes desincronizados no se
pisen el lock. Las dos capas se complementan: **ShedLock evita el trabajo, la
restricción única evita el daño.**

## Dashboard

`GET /api/v1/dashboard` devuelve **todo lo que necesita la home en una sola
petición**: balance, mes, semana, categorías, presupuesto, metas, próximos
vencimientos, actividad reciente y notificaciones sin leer. Los endpoints
granulares (`/balance`, `/weekly-summary`, `/spending-by-category`,
`/monthly-summary`, `/upcoming`, `/recent-activity`) existen para refrescar un
widget suelto.

### El balance actual

```
current          = ingresos − gastos, contando SOLO hasta hoy
scheduledFuture  = lo que ya agendaste con fecha posterior
projected        = current + scheduledFuture
```

Agendar el arriendo del mes que viene **no descuadra el dinero que tienes esta
tarde**. Es la regla §5.4 del diseño, y aquí es donde se vuelve real.

Todo se calcula en **tu zona horaria**, no en la del servidor: a las 20:00 del 31
en Bogotá ya es día 1 en UTC. Y "esta semana" respeta tu `weekStartDay`: con
`SUNDAY` el rango es otro, verificado.

`percentOfTotal` en el desglose se calcula sobre el gasto **total** del período,
no sobre lo que devuelve `limit`: si se calculara sobre el top 5, sumarían 100%
entre ellas y parecería que ahí se te va todo.

## Reports

| Método | Ruta | |
|---|---|---|
| GET | `/reports/expenses-by-category` | Reparto de gastos |
| GET | `/reports/income-by-category` | Reparto de ingresos |
| GET | `/reports/balance-evolution` | Serie temporal (`DAY`/`WEEK`/`MONTH`) |
| GET | `/reports/monthly-comparison` | Meses lado a lado + medias |
| GET | `/reports/trends` | Tendencia de ingresos o gastos |
| GET | `/reports/plan-vs-actual/{year}/{month}` | Alias del `execution` de planning |

**`openingBalance`** en la evolución es lo que tenías **antes** del rango: la
curva parte de ahí, no de cero. Sin ese dato, un informe de los últimos 3 meses
tendría la forma correcta y la altura falsa.

**`direction`** de la tendencia compara la media de la primera mitad con la de la
segunda, con un umbral del 5% para `STABLE`. Es deliberadamente simple: comparar
solo el primer punto con el último dejaría que un mes atípico decidiera la
tendencia de un año, y por debajo del 5% se estaría anunciando ruido.

Los rangos están topados a 5 años: un `?from=1970-01-01&granularity=DAY`
generaría 20.000 puntos que ningún cliente puede pintar.

## Notifications

| Método | Ruta | |
|---|---|---|
| GET | `/notifications?read=` | Listar |
| GET | `/notifications/unread-count` | El contador de la campana |
| PATCH | `/notifications/{id}/read` | Marcar leída |
| POST | `/notifications/read-all` | Marcar todas |
| DELETE | `/notifications/{id}` | Eliminar |
| GET/PUT | `/notifications/preferences` | Activar o desactivar tipos |

**El `dedupeKey` es lo que evita el spam.** Incluye el período, así que el job
puede correr a diario sin repetir "llevas el 80% en Restaurantes" hasta fin de
mes. Lo garantiza un índice único `(user_id, dedupe_key)`, no que el job recuerde
lo que hizo — la misma técnica que las ocurrencias recurrentes.

`WARNING` y `EXCEEDED` usan claves distintas a propósito: si el usuario se pasa
después de recibir el aviso del 80%, recibe también el de "te pasaste". Con una
sola clave, el segundo —el que de verdad importa— se perdería.

Las preferencias **solo guardan lo que apagas**: la ausencia de fila significa
activado, así que un usuario nuevo no arranca con siete filas que nunca leerá.

### Jobs añadidos

| Job | Cron (UTC) | |
|---|---|---|
| `budgetAlert` | 08:00 | Umbral y exceso de presupuesto |
| `upcomingExpenses` | 08:30 | Recurrentes que vencen en ≤3 días |

A las 08:00 y no de madrugada: un aviso que llega a las 3 AM se ve entre veinte
notificaciones y no es accionable.

## Estado

| Fase | Estado |
|---|---|
| 1 — Proyecto, Docker, Flyway, config, Swagger, excepciones, JWT | ✅ |
| 2 — Authentication + entidades de user | ✅ |
| 3 — Users: perfil y configuración | ✅ |
| 3b — Categories | ✅ |
| 4 — Transactions | ✅ |
| 5 — Budgets, Monthly Planning | ✅ |
| 6 — Savings, Templates, Recurring + scheduler | ✅ |
| 7 — Dashboard, Reports, Notifications | ✅ |

**Los 13 módulos de la spec están implementados.** El módulo `ai` sigue siendo un
punto de extensión, no código: ver [ARCHITECTURE.md §9](docs/ARCHITECTURE.md).
`transactions` ya tiene `source` y `sourceReferenceId` reservados desde el día
uno, así que añadirlo no exigirá migrar nada.

Pendientes conocidos, por orden de importancia:

1. ~~Rate limiting~~ — hecho: Bucket4j sobre Redis, dos capas (por cuenta y por
   IP). Ver [Rate limiting](#rate-limiting).
2. ~~SMTP real~~ — hecho: `SmtpEmailSender` sobre `spring-boot-starter-mail`, activable
   con `numi.mail.provider=smtp` (default en el perfil `prod`). Ver
   [Recuperación de contraseña](#recuperación-de-contraseña).
3. ~~Job de limpieza de tokens caducados~~ — hecho en la fase 6 (`TokenCleanupJob`).
4. El **catálogo por defecto está pensado para Colombia** (COP, `es-CO`, nombres en
   español). Si Numi sale de ahí, hará falta un catálogo por locale.
5. **`monthStartDay` no se respeta todavía** en los cálculos de período: el mes es
   siempre natural. Ver `PeriodUtils`.
6. **`DELETE /users/me` sigue sin implementarse** (está en la spec). El borrado en
   cascada ya funciona a nivel de BD desde la V9; falta el endpoint.
