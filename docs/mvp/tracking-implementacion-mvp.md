# Tracking de Implementacion Backend MVP

Actualizado: 2026-10-16

## Proposito

Este documento resume el avance real mergeado en `develop` contra el plan de migracion backend MVP.

No reemplaza:

- `plan-migracion-backend-mvp.md`
- Jira bajo la epica `TURN-1`
- Los criterios de aceptacion de cada subtarea

Sirve para saber rapidamente que ya esta implementado, que sigue y que no debe asumirse como completo todavia.

## Estado general

El backend ya avanzo desde la base single-business/H2 hacia la base MVP con PostgreSQL, Flyway, schema MVP, errores, request id/health, recursos admin v1 y autenticacion Google con sesion propia. El contexto de business normal ya sale del usuario autenticado.

Appointments admin ya tiene creacion, listado base, detalle, edicion y transiciones de estado. Las brechas de lectura, escritura y availability se cerraran mediante TURN-90, TURN-105, TURN-109 y TURN-92 antes de conectar definitivamente el frontend.

La base histórica de este estado es `develop` en el commit `8b29021` (2026-09-25). La entrega TURN-76 está integrada en `a734b63` (2026-10-02). Las ramas remotas sin merge no se consideran implementadas en este tracking.

## PRs completados y avances en develop

| Plan | Jira | Estado | Evidencia en develop |
| --- | --- | --- | --- |
| PR A1 | TURN-33 | Completado | PostgreSQL local, Docker Compose, Flyway, schema inicial, entidades/repositories, seed dev e infrastructure tests mergeados entre PRs #31-#35 |
| PR A2 | TURN-34 | Completado | `CurrentBusinessContext` y contexto dev/test mergeados en PR #36 |
| PR A3 | TURN-35 | Completado | Contrato de errores MVP mergeado en PR #37 |
| PR A4 | TURN-36 | Completado | Request id, logging y health checks mergeados en PR #38 |
| PR 1 | TURN-37 | Completado | Service offerings admin v1 mergeado en PR #39 |
| PR 2 | TURN-38 | Completado | Staff members admin v1 mergeado en PR #40 |
| PR 3 | TURN-39 | Completado | Staff-service offerings v1 mergeado en PR #41 |
| PR 4 | TURN-40 | Completado | Customers admin v1 mergeado en PR #42 |
| PR 5 | TURN-41 | Parcial | Appointments admin movido a `/api/v1/appointments` y creacion/listado base mergeados en PR #43 |
| PR 6 | TURN-42 | Implementado; pendiente validar alcance MVP | Detalle y actualizacion parcial de appointments mergeados en PR #44 |
| PR 7 | TURN-43 | Implementado; pendiente validar alcance MVP | Acciones de confirmar y cancelar appointments mergeadas en PR #45 |
| PR 7b | TURN-44 | Implementado; pendiente validar alcance MVP | Acciones de completar y marcar no-show mergeadas en PR #46 |
| PR 8 | - | Implementado; pendiente validar contrato MVP | `GET /api/v1/availability/slots` y `AvailabilityService` ya usan horarios de negocio/profesional, excepciones y appointments bloqueantes |
| PR 9 | - | Implementado; pendiente validar alcance MVP | Detalle y edicion de service offerings en `/api/v1/service-offerings/{id}` |
| PR 10 | - | Implementado; pendiente validar alcance MVP | Baja de service offerings en `/api/v1/service-offerings/{id}` |
| PR 11 | - | Implementado; pendiente validar alcance MVP | Detalle y edicion de staff members en `/api/v1/staff-members/{id}` |
| PR 12 | - | Implementado; pendiente validar alcance MVP | Baja de staff members en `/api/v1/staff-members/{id}` |
| PR 13 | - | Implementado; pendiente validar alcance MVP | Lectura y reemplazo de `staff_working_hours` por profesional |
| PR 14 | - | Implementado; pendiente validar alcance MVP | Detalle y edicion de customers en `/api/v1/customers/{id}` |
| PR 15 | - | Implementado; pendiente validar alcance MVP | Baja de customers en `/api/v1/customers/{id}` |
| PR 16 | TURN-53 | Completado | Datos base del negocio actual en `GET/PATCH /api/v1/business` mergeados en PR #54 |
| PR 17 | TURN-54 | Completado | Booking settings en `GET/PATCH /api/v1/booking-settings` mergeados en PR #59 |
| PR 18 | TURN-55 | Completado | Horarios semanales del negocio en `GET/PUT /api/v1/business-hours` mergeados en PR #60 |
| PR 19 | TURN-88 | Completado | Login Google, sesión propia y `/auth/me` mergeados en PR #61; contrato canónico alineado en `3533fe7` y aprovisionamiento local repetible mergeado en PR #65 |
| PR 20 | TURN-89 | Completado | Logout, interceptor admin y business desde usuario autenticado mergeados en PR #62; `business-hours` atraviesa la protección admin y tiene cobertura de sesión, rol y scoping |
| PR 21 | TURN-58 | Completado | Perfil público y servicios reservables expuestos en PR #63 |
| Fix horarios | TURN-82 / TURN-55 | Completado | PR #69 actualiza los días existentes en el lugar, crea solo los faltantes y conserva IDs; cubre persistencia real en PostgreSQL sin violar `uq_business_hours_day` |
| Listado real de servicios | TURN-76 | Entregado; cierre Jira a cargo del usuario | [PR #72](https://github.com/Candela-98/Turnero-api/pull/72), merge `a734b63`: filtros, paginación, categorías y política de ordenamiento |

## Proximo foco recomendado

### Dependencias Jira creadas para integracion frontend

La reorganizacion de TURN-68 registro las brechas backend como trabajo separado bajo la epica TURN-1:

| Jira | Tipo | Objetivo | Bloquea |
| --- | --- | --- | --- |
| TURN-88 | Completado | Converger auth/sesion con el contrato MVP | TURN-69 |
| TURN-89 | Completado | Proteger business-hours con autenticacion admin | TURN-82 |
| TURN-90 | Bug | Completar lectura de agenda y DTO enriquecido | TURN-70 y TURN-73 |
| TURN-91 | Bug contenedor | Asegurar invariantes de escritura mediante TURN-105 y TURN-109 | TURN-72 y TURN-74 |
| TURN-92 | Bug | Converger availability admin con el contrato | TURN-71, TURN-72 y TURN-74 |
| TURN-93 | Story contenedora | Entregar dashboard mediante TURN-106, TURN-108 y TURN-107 | TURN-87 |

Los tickets terminados TURN-41, TURN-55, TURN-56 y TURN-57 conservan su historial y estan relacionados con los bugs que completan sus criterios pendientes.

### Integracion frontend de auth y horarios

TURN-88 alineó request, responses, cookie y roles con el contrato canónico. El aprovisionamiento local de un OWNER real quedó mergeado en PR #65; la branch revisada para TURN-62 ya contiene logout idempotente en AuthController. Esta observación de la branch no acredita un merge adicional ni un cierre en Jira; la mitigación de procedencia del BFF sigue pendiente.

TURN-89 incorporó `/api/v1/business-hours/**` a la protección admin y verifica sesión, rol OWNER y scoping entre negocios. Con PR #69, el `PUT` de semana completa de TURN-82 actualiza filas existentes en lugar de reinsertarlas; TURN-82 y su historia padre TURN-85 ya están en Done en Jira.

### Cerrar brechas de appointments admin

Jira ejecutable:

- `TURN-90`: lectura de agenda y DTO enriquecido.
- `TURN-105`: invariantes al crear turnos admin.
- `TURN-109`: invariantes al editar o reprogramar.
- `TURN-92`: contrato de availability admin.

Avance ya mergeado:

- Migrar appointments admin a `/api/v1/appointments`.
- Permitir crear turno manual.
- Validar customer, service y staff dentro del negocio.
- Validar no solapamiento base.
- Obtener detalle y actualizar parcialmente un turno.
- Confirmar, cancelar, completar y marcar un turno como no-show, con transiciones de estado validadas.

Pendiente para considerar el flujo admin completo:

- Permitir listar agenda diaria con filtros del contrato (`date` o `from/to`, `status`, `staff_member_id`, etc.).
- Aceptar cliente existente o cliente rapido segun contrato.
- Calcular `ends_at`, `duration_minutes` y `price_cents` en backend.
- Validar staff-service.
- Validar no solapamiento solo para estados bloqueantes segun reglas MVP.
- Persistir/default `source = ADMIN` para creacion admin.
- Alinear response de appointment con el contrato MVP si frontend necesita datos embebidos de cliente, servicio y profesional.

El detalle, la edicion y las transiciones ya existen en `develop`, pero deben revisarse contra TURN-109 y los criterios de los PRs 6, 7 y 7b antes de marcarlos como completados en Jira.

### Hardening operativo final

TURN-32 es la historia contenedora y permanece `To Do`. No representa un unico PR. Su secuencia ejecutable es:

| Jira | Unidad de entrega | Puede comenzar cuando |
| --- | --- | --- |
| TURN-62 | Decision documental de boundary BFF, CORS y CSRF | Alcance aprobado; entrega y cierre pendientes |
| TURN-110 | Cleanup de sesiones | TURN-88 cerrado |
| TURN-111 | Cleanup de tokens publicos | TURN-61 cerrado |
| TURN-112 | Rate limiting publico | TURN-58 a TURN-61 cerrados |
| TURN-113 | Concurrencia real de reservas | TURN-105, TURN-109 y TURN-60 cerrados |
| TURN-114 | Auditoria de indices | Agenda, availability, dashboard y booking estabilizados |
| TURN-116 | Auditoria de datos sensibles en logs | TURN-88, TURN-60 y TURN-61 cerrados |
| TURN-115 | Runbook operativo final | Las otras subtareas de TURN-32 cerradas |

Cada subtarea corresponde, en lo posible, a un PR. Los criterios detallados y el estado de asignacion viven en Jira.

TURN-62 tiene alcance documental aprobado; todavia no esta mergeado ni cerrado. La decision vive en [el contrato canonico](api-contracts-mvp.md#frontera-http-bff-cors-y-csrf-turn-62). La mitigacion explicita de procedencia/CSRF del BFF todavia NO esta implementada y requiere una subtarea frontend/BFF pendiente de crear/vincular, sin ID confirmado. El cierre documental no completa esa implementacion ni TURN-32. Actualizar el estado de entrega al mergearse el PR y verificar el cierre en Jira.

## No asumir todavia como completo

No marcar como completos sin revisar sus criterios de aceptacion:

- TURN-90, TURN-105, TURN-109 y TURN-92 - Agenda, escritura y availability contra el contrato MVP.
- PR 6 - Appointments admin: detalle y edicion.
- PR 7 - Appointments admin: confirmar y cancelar.
- PR 7b - Appointments admin: completar y marcar no-show.

Pendiente de implementar:

- TURN-59 a TURN-61 - Availability, creación y cancelación de booking público.
- Mitigacion de procedencia/CSRF en BFF - Subtarea frontend/BFF pendiente de crear/vincular.
- TURN-32 - Decision documental TURN-62 pendiente de entrega/cierre, implementacion BFF separada y hardening TURN-110 a TURN-116.

PRs 19-20 ya estan mergeados; TURN-88 y TURN-89 figuran completados en este tracking. El hardening HTTP y la implementacion de mitigacion en el BFF se siguen por separado segun lo indicado arriba. El codigo de PRs 8-15 esta presente en `develop`, pero debe revisarse contra su contrato y criterios Jira antes de marcar cada ticket como completado. PRs 16-18 ya estan mergeados y no deben figurar como pendientes de implementacion.

## Ramas remotas pendientes de integrar

Las ramas funcionales que antes se registraban para availability y detalle/edicion de services ya no estan pendientes: sus implementaciones estan presentes en `develop`.

Las ramas remotas de tests o documentacion no cambian el estado funcional del MVP hasta que se integren.

## Verificacion tecnica observada

- `./gradlew test` compila el proyecto y ejecuta la suite.
- Los tests de aplicacion pasan; `FlywayMigrationTest` requiere un daemon Docker disponible para iniciar PostgreSQL con Testcontainers.
- En el entorno de esta revision no habia Docker disponible, por lo que ese test no pudo completarse. Antes de marcar la base tecnica como verificada localmente o en CI, debe ejecutarse la suite con Docker activo.

## Pendientes importantes en paralelo

- Plan AWS (`plan-deploy-aws-mvp.md`) antes de preparar `desa`/`prod`.
- Validar el contrato definitivo de Availability: el endpoint existe, pero su response y casos de rango deben revisarse contra `api-contracts-mvp.md` antes de dar PR 8 por cerrado.

## Nota para frontend

Frontend ya puede preparar UI y mocks contra:

- service offerings admin v1;
- staff members admin v1;
- staff-service offerings v1;
- customers admin v1;
- business y booking settings;
- horarios del negocio y de profesionales;
- availability admin, sujeto a la validacion pendiente de su contrato;
- appointments admin create/list base.

Para conectar agenda diaria real, esperar a TURN-90; para crear o editar con invariantes completas, esperar a TURN-105, TURN-109 y TURN-92.

## Comandos de referencia

Para verificar base local:

```bash
make db-up
make run
make test
make db-down
```

Suite general:

```bash
./gradlew test
```

## TURN-76 integrada — listado real de servicios

Integrada el 2026-10-02 en `develop` mediante [PR #72](https://github.com/Candela-98/Turnero-api/pull/72), merge `a734b63`. El frontend dependiente quedó integrado en `dev` mediante [PR #9](https://github.com/Candela-98/Turnero-frontend/pull/9), merge `70df540`.

- Listado paginado real `{ data, page }`, búsqueda por nombre/categoría y filtros combinados por categoría y estado.
- Parámetros validados, orden estable con desempate por ID y aislamiento por negocio autenticado.
- Endpoint de categorías distintas para el negocio actual.
- `ServiceOfferingSort` centraliza campos permitidos, traducción a propiedades Java, direcciones y orden predeterminado; el servicio recibe un `Sort` resuelto.
- Contrato documentado y cobertura de controller/integración para filtros, paginación, categorías y aislamiento.
- Verificación local inicial: 354 tests pasaron; `BusinessHoursPostgresIT` y `FlywayMigrationTest` no pudieron iniciar por falta de Docker. Después del refactor pasaron los 58 tests afectados, incluidos los nuevos de ordenamiento.
- CI del PR #72 completado correctamente antes del merge. La limitación de Docker registrada arriba corresponde al entorno local, no a un fallo pendiente de CI.
- Entrega técnica completada y validación local aprobada por el usuario. El usuario realiza el cierre de TURN-76 en Jira.

## Correcciones backend para TURN-96 (2026-10-12)

Pendientes de integración; no cambian el estado mergeado del tracking:

- `ServOfferingServiceImpl` asigna `createdAt`/`updatedAt` al crear y actualiza `updatedAt` al editar/desactivar. Prueba de persistencia con timestamps NOT NULL.
- `V1001__sync_seed_sequences.sql`, exclusivamente en seeds locales, sincroniza las secuencias de las cuatro tablas con IDs explícitos de V1000. Preserva filas y contadores adelantados; no modifica el seed ya aplicado. Probado en PostgreSQL con bases nuevas y existentes y aplicado en la base local de esta sesión.
- Suite completa con `make test`: 440 tests aprobados sin omisiones. Pruebas manuales de alta/edición aprobadas por el usuario en desktop y mobile; PR backend [#75](https://github.com/Candela-98/Turnero-api/pull/75) abierto hacia `develop`, relacionado con frontend [#10](https://github.com/Candela-98/Turnero-frontend/pull/10). Pendiente de merge.


## TURN-98 — eliminación del catálogo (2026-10-13)

Implementación local en `feature/TURN-98-service-removal`, basada en TURN-96. QA manual aprobado por el usuario el 2026-10-16. Preparada para PR sobre `fix/TURN-96-service-persistence` mientras #75 siga abierto; cambiar la base a `develop` después de integrar TURN-96. Integrar backend TURN-98 antes del frontend que utiliza la eliminación.

- `DELETE /api/v1/service-offerings/{id}/catalog` permite borrado lógico solo de servicios inactivos; devuelve 409 para activos y 404 para eliminados/otro negocio. DELETE existente conserva su función de desactivar.
- Migración `V1002__service_offering_logical_removal.sql` agrega `deleted_at` nullable sin modificar filas ni referencias. La versión posterior a V1001 permite actualizar bases locales con seeds ya aplicados; también pertenece a las migraciones de producción.
- Listados, categorías, edición/restauración, booking público, availability y selección/asociaciones nuevas excluyen eliminados. Lookup histórico conserva la fila para turnos y cancelaciones existentes.
- Bloqueo de fila en transacciones de editar/desactivar/eliminar evita restauración concurrente del servicio eliminado.
- Pruebas de API/persistencia para activos, eliminación, invisibilidad, restauración prohibida y aislamiento; prueba PostgreSQL de migración sobre seed existente y conservación de referencia de un turno.
- Reiniciar API local para aplicar Flyway antes de probar Eliminar. No se eliminan físicamente servicios ni se cambian datos históricos.
- Verificación final mediante `make test`: 443 aprobados sin errores ni omisiones, incluyendo migraciones PostgreSQL y el caso con un turno asociado. Frontend: 64 unitarios, 81 E2E afectados, lint, TypeScript y build correctos.

- PR backend [#76](https://github.com/Candela-98/Turnero-api/pull/76) creado el 2026-10-16 sobre la rama de #75; frontend relacionado [#11](https://github.com/Candela-98/Turnero-frontend/pull/11), sobre #10. Ambos abiertos para revisión del usuario; sin merge. Tras integrar TURN-96, cambiar bases a `develop`/`dev` e integrar TURN-98 backend antes que frontend.
- Actualización del PR #75 (2026-10-16): incorporado `develop` y resuelto el conflicto de Flyway conservando cobertura de limpieza de sesiones y reparación de secuencias. Ajustadas versiones esperadas para V1001. Suite completa mediante `make test`: 477 aprobados, 0 fallos, 0 omisiones. Pendiente de merge por el usuario.

- TURN-96 backend integrado mediante #75. PR #76 actualizado a base `develop` tras ese merge; incorporada la cobertura vigente de Flyway y ajustadas versiones esperadas para V1002. TURN-98 continúa pendiente de revisión e integración.
- Validación de #76 contra `develop` actualizado: `make test`, 480 aprobados sin fallos ni omisiones. Conflicto documental resuelto conservando ambos registros y cobertura de V3/V1001/V1002 reconciliada.

## TURN-77 — Listado real de profesionales

- Implementación local: rama `feature/TURN-77-staff-list`, basada en TURN-98. GET `/api/v1/staff-members` pasa de array a `{ data, page }`; búsqueda parcial por nombre/rol/especialidad, estado, paginación y orden estable por nombre e ID, siempre en el negocio autenticado. Validación central de orden y límites; sin migraciones. Consulta interna anterior conservada.
- Contrato y OpenAPI actualizados; cobertura de filtros combinados, campos opcionales nulos, duplicados, aislamiento, vacíos y parámetros inválidos. Validación automatizada: ver resultados finales en la guía frontend `docs/qa-turn-77.md`.
- QA manual aprobada por el usuario; paginación cubierta por automatización por disponer de menos de 20 profesionales. Integración: pendiente. PR backend separado autorizado; integrar antes del frontend por el cambio de formato HTTP. Ajustar base cuando se integren las dependencias TURN-98.
- Verificación final backend: suite completa aprobada, 484 tests sin fallos ni omisiones, incluyendo PostgreSQL/Testcontainers en Colima. QA manual aprobada; integración pendiente.

- PRs TURN-77 creados: [backend #77](https://github.com/Candela-98/Turnero-api/pull/77) sobre TURN-98 y [frontend #12](https://github.com/Candela-98/Turnero-frontend/pull/12) sobre TURN-98. Sin revisión de CI ni merge por instrucción del usuario. Ajustar bases al integrar dependencias; backend primero.

## TURN-99 — Prerrequisito para crear/editar profesionales

- Implementación local en `feature/TURN-99-staff-form`, sobre TURN-77: validación de rol alineada con columna de 80 caracteres en POST/PATCH, sin migraciones. Contrato y OpenAPI actualizados.
- Alta transaccional junto con horarios; bloqueo pesimista del usuario antes de comprobar vinculación. Usuario fuera del negocio devuelve 404; duplicado, incluso inactivo, devuelve `409 STAFF_USER_ALREADY_LINKED`. El controller responde con la entidad persistida.
- Suite backend completa: 492 aprobadas, sin fallos ni omisiones. Cobertura de límites 80/81, conflicto HTTP y PostgreSQL real: copia semanal, altas con/sin usuario, aislamiento, duplicados, concurrencia y rollback.
- QA manual aprobada por el usuario el 2026-10-17; guía en frontend `docs/pruebas-locales-turn-99.md`. PR backend previo separado del frontend, tras aceptación del usuario; integrar antes de frontend. Bases dependientes de TURN-77. Sin revisión de CI ni merge automático.

- QA de vinculación: nuevo GET `/api/v1/staff-members/me`, limitado al usuario de sesión y negocio; devuelve `staff_member` o null, incluidos inactivos. Permite bloquear preventivamente una segunda vinculación sin recorrer páginas ni depender de filtros. Sin migraciones; requiere reiniciar API. Pruebas de sesión, negocio y consulta sin vínculo añadidas.

- Verificación de la consulta de vinculación: suite backend completa 495 aprobadas, sin fallos ni omisiones; incluye aislamiento por sesión/negocio, usuario sin vínculo, profesional inactivo y rechazo sin sesión.

- PRs TURN-99 creados el 2026-10-17: [backend #78](https://github.com/Candela-98/Turnero-api/pull/78) y [frontend #13](https://github.com/Candela-98/Turnero-frontend/pull/13), ambos sobre sus ramas de TURN-77. QA manual aprobada. Sin revisión de CI ni merge; ajustar bases al integrar dependencias y entregar backend primero.

## TURN-78 — Servicios por profesional (2026-10-17)

- Implementación local en `feature/TURN-78-staff-services`, basada en TURN-99. GET mantiene array de DTOs de servicios y PUT mantiene 204; corregidos contrato y OpenAPI. Lista vacía quita todas las asociaciones, IDs inválidos devuelven 400, duplicados se normalizan, recursos ajenos/inexistentes/eliminados devuelven 404. Inactivos existentes se conservan o quitan; nuevas asociaciones inactivas devuelven 409.
- Reemplazo transaccional: bloqueo del profesional, servicios solicitados bloqueados por ID, validación previa y actualización por diferencia. Conserva filas sin cambios, serializa escrituras concurrentes y revierte todas las modificaciones ante errores. Sin migraciones ni cambios a turnos futuros/históricos.
- QA automática: suite completa final de Gradle: 510 tests aprobados, sin errores ni omisiones; rollback comprobado con DELETE efectivamente enviado a PostgreSQL. Cobertura de controller, dominio y PostgreSQL: varios/uno/ninguno, normalización, validación, aislamiento, inactivos, eliminados, filas retenidas, concurrencia, rollback y turnos intactos.
- QA manual aprobada por el usuario el 2026-10-17; guía frontend `docs/pruebas-locales-turn-78.md`. Creación de PR backend separado autorizada, con base TURN-99 mientras no esté integrado; integración pendiente y backend antes que frontend. Sin revisión de CI ni merge automático.
- Decisión de alcance: formularios de turnos y agenda siguen demo. Su criterio de refresco de servicios queda diferido hasta integración real; el frontend invalida solo consultas reales de asociaciones/profesionales/servicios afectados.

- Mejora de visibilidad TURN-78: GET de profesionales incluye `service_count`, agregado para los IDs de la página en una única consulta limitada al negocio. Cuenta inactivos asignados y excluye eliminados/ajenos; profesionales sin asignaciones devuelven 0. No introduce consultas por fila ni carga del catálogo. DTO/contrato/OpenAPI actualizados; detalle y escrituras mantienen su formato. Suite backend actualizada: 513 pruebas aprobadas, sin fallos ni omisiones, con cobertura PostgreSQL de conteo/aislamiento y pruebas del contrato HTTP.

- PRs TURN-78 creados el 2026-10-17: [backend #79](https://github.com/Candela-98/Turnero-api/pull/79) y [frontend #14](https://github.com/Candela-98/Turnero-frontend/pull/14), ambos sobre `feature/TURN-99-staff-form`. QA manual aprobada. Sin revisión de CI ni merge; ajustar bases al integrar TURN-99 y entregar backend primero.

- Integración de dependencias autorizada por el usuario el 2026-10-17 sin esperar approvals: TURN-98 [#76](https://github.com/Candela-98/Turnero-api/pull/76), TURN-77 [#77](https://github.com/Candela-98/Turnero-api/pull/77) y TURN-99 [#78](https://github.com/Candela-98/Turnero-api/pull/78) mergeados, en ese orden, a `develop` con commits de merge. TURN-78 [#79](https://github.com/Candela-98/Turnero-api/pull/79) queda abierto sobre `develop`, sin conflictos; frontend relacionado [#14](https://github.com/Candela-98/Turnero-frontend/pull/14) sobre `dev`. Sin consultar CI. Integrar TURN-78 backend antes del frontend.


## TURN-79 — Horarios semanales por profesional (2026-10-17)

- Implementación en `feature/TURN-79-staff-hours`, basada en TURN-78. GET normaliza siete días sin escribir; PUT valida semana completa y conserva IDs, normaliza no disponibles a horas nulas y usa el bloqueo del profesional compartido con reservas públicas. Contrato y OpenAPI reflejan arrays directos y respuesta 200. Sin migraciones.
- QA automatizada: suite Gradle completa aprobada; pruebas PostgreSQL de lectura sin escrituras, semana parcial/vacía, IDs estables, inactivos, aislamiento, rollback, concurrencia, disponibilidad efectiva y turnos intactos. Validación HTTP y servicio incluyen cuerpos mal formados y valores nulos.
- QA manual pendiente: ver la [guía local TURN-79](../../../turnero-frontend/docs/pruebas-locales-turn-79.md). Reiniciar backend antes de probar.
- Integración pendiente: TURN-78 backend #79 y frontend #14 siguen como dependencias. Preparar PRs separados después de la aprobación manual e integrar backend primero. No revisar CI ni mergear automáticamente. Agenda y formularios de turnos permanecen demo.

- Verificación backend final: 527 pruebas aprobadas, sin errores, fallos ni omisiones, incluida validación estricta HH:mm (24:00 rechazada) y seis pruebas de integración PostgreSQL de horarios. Frontend completo: lint/TypeScript/119 unitarios/build y 307 E2E aprobados con 14 omisiones preexistentes. QA manual e integración siguen pendientes.

- QA manual final aprobada por el usuario el 2026-10-17, incluidos los avisos informativos sobre límites del negocio en frontend. Creación de PRs separados autorizada; TURN-79 se entrega sobre las ramas de TURN-78 mientras #79/#14 permanezcan abiertos. Integrar backend antes que frontend y ajustar bases a develop/dev al integrar TURN-78. Sin revisión de CI ni merge automático.

- PRs TURN-79 creados el 2026-10-17: [backend #80](https://github.com/Candela-98/Turnero-api/pull/80) y [frontend #15](https://github.com/Candela-98/Turnero-frontend/pull/15), ambos sobre feature/TURN-78-staff-services. QA manual aprobada; abiertos para revisión. Sin consultar CI ni mergear. Tras integrar TURN-78, ajustar bases a develop/dev e integrar TURN-79 backend primero.



## TURN-101 — Detalle y estado de profesionales (2026-10-17)

- Implementación local en `feature/TURN-101-staff-status`, sobre TURN-79. Alcance ampliado por decisión del usuario: reactivar además de desactivar y conservar contexto de navegación del listado.
- DELETE/PATCH transaccionales y con bloqueo; validación común de futuros PENDING/CONFIRMED en zona del negocio, `409 STAFF_HAS_FUTURE_APPOINTMENTS`, idempotencia y relaciones/historial intactos. Reserva pública refresca la entidad tras el bloqueo; API administrativa valida estado activo y coordina altas/reprogramaciones/reasignaciones. Las notas históricas siguen permitidas.
- Contrato/OpenAPI actualizados. Sin migraciones. QA automática en curso; QA manual pendiente. Guía frontend: `../../../turnero-frontend/docs/pruebas-locales-turn-101.md`.
- Integración pendiente: PRs separados solo después de QA manual aprobada; backend antes que frontend. Base TURN-79 mientras backend #80/frontend #15 sigan abiertos, luego develop/dev. Sin revisión de CI ni merge automático. Agenda y flujos de turnos frontend siguen demo.

- QA backend final: 544 pruebas aprobadas, sin fallos, errores ni omisiones. Incluye 15 casos PostgreSQL nuevos de estado, conflictos en ambos caminos, rollback, conservación de relaciones/historial, zona horaria, notas históricas, reasignación inválida y carreras con reservas públicas/administrativas en ambos órdenes. Validación HTTP del código de conflicto añadida. QA manual e integración pendientes.

### Extensión TURN-101 — Eliminar profesionales inactivos (2026-10-17)

- Detalle y cambios de estado aprobados manualmente por el usuario. Nueva solicitud: ocultar definitivamente del listado los profesionales previamente desactivados mediante borrado lógico.
- Implementación local: DELETE `staff-members/{id}/catalog`, solo INACTIVE, scoping por negocio y bloqueo compartido con reactivación/reservas. Conserva historial y relaciones; excluye eliminados de listados y operaciones, sin restauración desde la app. Libera el vínculo operativo de cuenta para otro perfil, conservando `user_id` histórico y la cuenta.
- Nueva migración Flyway V1003: `deleted_at`, índice único parcial de usuario no eliminado y restricción de eliminado inactivo. Reiniciar backend antes de probar frontend.
- UI reutiliza menú/confirmación/avisos; eliminación desde listado o detalle, filtros y página conservados, caché limpiada tras éxito y reintento solo de lecturas. BFF probado mediante handler real, errores y cookie.
- QA manual de esta extensión e integración pendientes. Guía local `docs/pruebas-locales-turn-101.md` en frontend. PRs separados después de aprobación manual; backend primero. Sin revisar CI ni mergear automáticamente.

- QA final de la extensión: backend 550 pruebas aprobadas, sin fallos ni omisiones; frontend lint/TypeScript, 145 unitarios, build y suite E2E completa correctos (361 aprobados / 14 omisiones preexistentes). Los 45 recorridos de detalle/estado/eliminación pasan en desktop 1440×900 y mobile 390×844 / 412×915. Capturas de eliminación revisadas y axe básico sin infracciones en los recorridos cubiertos. QA manual de eliminación e integración pendientes.

### Integración de dependencias TURN-101 (2026-10-19)

- Por instrucción del usuario, TURN-78 [#79](https://github.com/Candela-98/Turnero-api/pull/79) y TURN-79 [#80](https://github.com/Candela-98/Turnero-api/pull/80) se integraron a `develop`, sin esperar approvals y sin consultar CI. Commits de merge: `336455f` y `ee0804c`.
- Frontend relacionado: TURN-78 #14 y TURN-79 #15 integrados a `dev`, después de sus respectivos backends.
- Solo permanece abierto TURN-101 backend [#81](https://github.com/Candela-98/Turnero-api/pull/81), con base `develop`. Frontend [#16](https://github.com/Candela-98/Turnero-frontend/pull/16) permanece abierto sobre `dev`; integrar backend antes que frontend. El usuario aprobó la entrega y pidió conservar estos últimos PRs abiertos.

## TURN-100 — Crear y editar clientes (2026-10-19)

- Implementación local en `feature/TURN-100-customer-form`, sobre TURN-80. Alta canónica con phone_number (alias phone compatible), email opcional y notas persistidas. PATCH parcial valida blancos, normaliza opcionales y permite editar registros antiguos sin teléfono; conserva estado y aislamiento por negocio. Sin migraciones ni cambios al booking público.
- Contrato y OpenAPI actualizados. Pruebas de escritura con sesión real y PostgreSQL para alta, alias, notas, límites, normalización, limpieza de opcionales y aislamiento.
- QA backend completada: suite completa con 572 pruebas aprobadas, sin fallos ni omisiones; incluye 24 casos nuevos PostgreSQL de escritura de clientes. QA manual e integración pendientes. Guía frontend: `docs/pruebas-locales-turn-100.md`. Preparar PRs separados después de aprobación manual; mientras TURN-80 esté abierto, bases en su rama, luego develop/dev. Backend primero. Sin consultar CI ni mergear automáticamente.

- Validación frontend TURN-100: lint final sin advertencias, TypeScript, 156 unitarios y build aprobados. Suite E2E completa con 376 aprobados y 14 omisiones preexistentes; 39 recorridos finales del formulario aprobados después de añadir dos casos y reforzar respuesta tardía. QA manual e integración pendientes.

- QA manual TURN-100 aprobada por el usuario el 2026-10-19. Autorizada la integración de los PRs anteriores y la creación de los PRs de esta entrega contra develop/dev. Sin consultar CI.

### Integración previa a TURN-100 (2026-10-19)

- Por autorización del usuario, TURN-101 backend [#81](https://github.com/Candela-98/Turnero-api/pull/81) y frontend [#16](https://github.com/Candela-98/Turnero-frontend/pull/16) se integraron a develop/dev, seguidos de TURN-80 backend [#82](https://github.com/Candela-98/Turnero-api/pull/82) y frontend [#17](https://github.com/Candela-98/Turnero-frontend/pull/17). Backend antes que frontend en cada entrega, sin esperar approvals ni consultar CI.
- Conflictos de documentación resueltos conservando las dos entregas; en el BFF se conservaron las pruebas de Clientes y Profesionales (53 pruebas locales aprobadas). TURN-100 actualizado sobre las bases integradas develop/dev. QA manual aprobada; abrir ambos PRs y mantenerlos sin mergear.

- PRs TURN-100 creados y abiertos: [backend #83](https://github.com/Candela-98/Turnero-api/pull/83), base `develop`, y [frontend #18](https://github.com/Candela-98/Turnero-frontend/pull/18), base `dev`. Integrar backend primero. Comprobación local tras integrar dependencias: 24 casos PostgreSQL de escritura aprobados, 179 unitarios frontend, lint y TypeScript aprobados. Sin consultar CI.

## TURN-102 — Detalle, archivo y bloqueo público de clientes (2026-10-19)

- Implementación en feature/TURN-102-customer-archive-block, basada en TURN-100. Jira actualizado a alcance Fullstack, dos PRs backend/frontend después de QA manual. Mantiene estado In Progress.
- DELETE archiva, PATCH status ACTIVE restaura. Bloqueo y motivo privados independientes por PATCH; listado por defecto sin archivar, filtros combinados y motivo excluido del resumen. V1004 conserva registros e historial y habilita bloqueo false inicial.
- Reserva pública compara email o teléfono por negocio, bloquea cualquier coincidencia restringida, reutiliza ficha única y restaura al archivado en la misma transacción. Errores públicos genéricos y sin motivo privado. Locks/refresh evitan restaurar por encima de un bloqueo concurrente. Asignación administrativa permitida y turnos existentes conservados.
- QA automática final: suite backend completa con 609 pruebas aprobadas, 0 errores/omisiones. Incluye migración desde registros anteriores, coincidencias y bloqueo público por contactos, restauración/rollback, bloqueo concurrente y reserva administrativa permitida. Frontend: lint, TypeScript, build, 222 unitarios y 490 E2E aprobados; 14 omisiones preexistentes. Capturas revisadas en los tres viewports. QA manual e integración pendientes. Contrato en api-contracts-mvp.md, guía compartida en frontend docs/pruebas-locales-turn-102.md. Backend antes de frontend; no se consulta CI.

- QA manual TURN-102 aprobada por el usuario y creación de ambos PRs autorizada el 2026-10-20. TURN-100 continúa abierto (#83 API / #18 frontend): base inmediata feature/TURN-100-customer-form en ambos repos; retarget a develop/dev tras integrar la dependencia. Integración pendiente, backend primero. Sin consultar CI.

- PRs TURN-102 creados: [backend #84](https://github.com/Candela-98/Turnero-api/pull/84) y [frontend #19](https://github.com/Candela-98/Turnero-frontend/pull/19), ambos con base feature/TURN-100-customer-form mientras #83/#18 sigan abiertos. Retarget a develop/dev al integrar TURN-100. QA manual aprobada; integración pendiente y backend primero. Sin consultar CI.

## TURN-90 + TURN-70 — Agenda administrativa real (2026-10-20)

- Implementación local en `feature/TURN-90-agenda-read` (backend, base `develop` 75fdcbc) y `feature/TURN-70-real-agenda` (frontend, base `dev` 87cbb44). PR #85 fuera de alcance.
- Backend: DTO de lectura común a GET colección/detalle, envelope `{data,page}`, validación fuera del controller, día/rango con offsets y hasta 31 días calendario, filtros combinados, orden estable, referencias históricas con joins limitados al negocio, 404 y referencias inconsistentes sin exposición cruzada. Horarios locales históricos conservados; política de primer offset/reparación de huecos documentada y aplicada también a rangos. Escrituras, transiciones, disponibilidad y esquema permanecen en sus tareas.
- Frontend: adapter/modelo/queries independientes de demo, zona de GET business, fecha y filtros exclusivos de URL, catálogo completo con búsqueda/inactivos y referencias históricas, lectura de todas las páginas, rechazo de colecciones parciales/inconsistentes, grilla sin recorte horario ni pérdida de turnos por hora, lista mobile cronológica y estados recuperables. 401 recupera auth; 403 conserva sesión. Retiro temporal de crear/editar/confirmar/mensajería/detalle, Nuevo turno del shell/dashboard, Semana, disponibilidad ficticia y paneles demo.
- QA automática: suite backend completa con 630 aprobados, cero errores/omisiones; verificación final focalizada de appointments tras añadir 7 casos HTTP 400 y documentación OpenAPI aprobada; 5 casos PostgreSQL de lectura/benchmark/fixture aprobados al cierre. Frontend: lint, TypeScript, 236 unitarios y build aprobados. E2E completo: 506 aprobados y 7 omisiones preexistentes; agenda final: 30/30 en 1440×900, 390×844 y 412×915, incluido axe con contraste, teclado, textos largos y navegación mobile.
- Performance: PostgreSQL 16 descartable, 100.000 turnos en 2 negocios y 365 fechas; EXPLAIN ANALYZE BUFFERS del SQL exacto para día, rango filtrado y descendente. Dos statements JDBC por página a tamaños 1/50/100, más una lectura fija de zona en servicio. Índices existentes, sin migraciones. Informe `Turnero-api/docs/qa/turn-90/agenda-performance.txt`. No se usó la DB local del usuario.
- Revisión visual del agente con capturas contra Stitch, conservadas en `turnero-frontend/docs/qa/turn-70/`. Browser sin navegadores disponibles; sesión local autenticada contra ambos procesos y aprobación manual del usuario pendientes. Guía frontend `docs/pruebas-locales-turn-70.md`; guía backend `docs/referencias/agenda-lectura.md`. Fixture de 106 turnos fechado validado únicamente en PostgreSQL descartable, no cargado en DB del usuario.
- Entrega: PRs pendientes de aprobación manual, uno contra `develop` y otro contra `dev`; integrar TURN-90 antes de TURN-70. No se consultó CI ni se creó/mergeó ningún PR.

- Preparación de QA manual (2026-10-20): a raíz de la agenda vacía observada por el usuario, se ejecutó `scripts/seed-local-agenda.sql` una vez en el contenedor local `turnero-postgres`, DB `turnero_dev`, negocio 1 (Barber Studio San Miguel), fecha 2026-10-20. Se verificaron 106 turnos: 22 PENDING y 21 por cada otro estado; final máximo 2026-10-21 00:30. No se cargó el benchmark. Aprobación manual y PRs siguen pendientes.

- Ajuste de QA manual (2026-10-20): por pedido del usuario, los 106 fixtures del 20/10 se reasignaron al catálogo existente del negocio local 1: 31 clientes, Mateo Ruiz/Lucas Fernández/Can Legui/Xavi y Xavier como referencia eliminada. Servicios asignados con precio/duración reales; solo se modificaron fixtures identificados por customer_notes. Profesional QA sintético sin turnos retirado lógicamente del catálogo. Script reproducible `scripts/reuse-local-agenda-catalog.sql`, ejecutado y verificado en PostgreSQL local.

- Normalización de QA manual (2026-10-20): por pedido del usuario, los 106 fixtures locales se reprogramaron con `scripts/schedule-local-agenda.sql`, manteniendo catálogo existente, horarios de negocio/profesional, asociaciones, duración/precio y excepciones. Cero solapamientos por profesional o cliente de cualquier estado; pendientes/confirmados futuros en profesionales activos; estados terminales en pasado. Distribución: 13/10=4, 17/10=13, 20/10=53, 21/10=32, 22/10=4. La lectura conserva historial. Se constató que admin valida cruces contra todos los estados y reserva pública solo PENDING/CONFIRMED; escrituras sin modificaciones.

### Refinamiento de producto — agenda temporal (2026-10-20)

- Implementadas las seis mejoras aprobadas por el usuario: escala de 30 minutos con alturas proporcionales y carriles para cruces, cabeceras profesionales/eje horario fijos dentro del scroll, condición Inactivo/Eliminado/No disponible, fecha legible con día de semana y Hoy, orden alfabético estable y línea de hora actual reactiva solo en el día del negocio. Desktop omite profesional redundante en tarjetas; mobile conserva nombre/condición y marcador Ahora.
- Backend agrega únicamente `staff_member.deleted_at` al DTO enriquecido de GET colección/detalle y su proyección SQL, incluyendo aislamiento de ese campo; escrituras sin cambios. Permite distinguir eliminados de inactivos sin inferencias por catálogo. Contrato y OpenAPI actualizados y campo comprobado en el servidor local.
- QA: suite backend completa 638/638, cero omisiones; frontend lint, TypeScript, 241 unitarios y build aprobados. Agenda E2E 33/33 en los tres tamaños, más 6 verificaciones finales de geometría/scroll/textos largos con la densidad final. Cobertura de proporcionalidad, adyacencia/solapamientos, orden/condiciones, reloj por minuto, cambios estacionales y medianoche; axe incluye contraste. Capturas vigentes actualizadas en docs/qa/turn-70 del frontend.
- Backend local reiniciado con make run en 8080; frontend conserva hot reload. Sin cambios en datos de turnos durante este refinamiento. QA manual del usuario y creación de los dos PRs siguen pendientes; sin consultar CI ni mergear.

### Script reutilizable de agenda local (2026-10-23)

- Agregado `Turnero-api/scripts/seed-local-appointments.py`, complemento opcional del aprovisionamiento: objetivo 106 turnos totales entre hoy del negocio y dos días más, catálogo existente activo, servicios asignados con duración/precio reales, disponibilidad del backend y altas mediante POST administrativo. Solo PENDING/CONFIRMED futuros; sin modificar backend, reglas ni históricos.
- Simulación por defecto, perfil dev/URL local/negocio esperado, paginación completa, protección contra cruces de cualquier estado por profesional y cliente (incluido día anterior), revalidación antes de POST, verificación final, lote por fecha para reanudación sin duplicar. Si no alcanza capacidad completa, falla antes de altas; no abre días ni reactiva personas ni extiende fechas.
- Targets `make seed-local-appointments` / `make test-local-appointments`; guía `docs/referencias/seed-agenda-local.md`. Cookie local del OWNER por prompt oculto o entorno; no se guardan credenciales. 15 pruebas Python aprobadas sobre API simulada, CLI/help y diff-check verificados. Ejecución autenticada real/QA manual pendiente: no se cargaron turnos ni se tocó la DB local en esta mejora. Sin PR ni integración.

### Aprobación y preparación de PRs (2026-10-23)

- El usuario confirmó «Veo todo ok, armá el PR»: aprobación manual de la agenda y autorización de publicación de los dos PRs acordados. Bases remotas verificadas: backend develop 75fdcbc; frontend dev 87cbb44, ambas sin avances adicionales. Mantener orden de integración TURN-90 → TURN-70; PR #85 excluido.
- QA acumulada: backend 638 tests y benchmark PostgreSQL descartable de 100.000 filas; frontend lint/TypeScript/271 unitarios/build, suite completa previa 506 aprobados/7 omisiones y recorridos afectados finales 72 de agenda + 9 de navegación/Hoy, en los tres tamaños. Script reutilizable: 15 tests Python con API simulada; su ejecución autenticada contra DB local sigue pendiente y no se presenta como aprobada. No se consultó CI ni se integró automáticamente.

### PRs publicados (2026-10-23)

- Backend TURN-90: [PR #87](https://github.com/Candela-98/Turnero-api/pull/87), `feature/TURN-90-agenda-read` → `develop`.
- Frontend TURN-70: [PR #20](https://github.com/Candela-98/Turnero-frontend/pull/20), `feature/TURN-70-real-agenda` → `dev`.
- Aprobación manual y publicación autorizadas por el usuario. Integrar backend #87 antes de frontend #20. El script local conserva pendiente su ejecución autenticada real; 15 pruebas simuladas aprobadas. PR #85 excluido. Sin consultar CI ni realizar merge automático.

### Días disponibles y carga autenticada local (2026-10-24)

- Ajuste en `fix/local-agenda-available-days`: por defecto el script elige los próximos tres días con huecos futuros realmente utilizables, con búsqueda máxima de 31 días. Omite cierres, jornada ya terminada y días sin capacidad de profesional/cliente; mantiene un lote estable al reejecutar. Modo calendario anterior mediante --calendar-days / AGENDA_CALENDAR=1. Si tres días no alcanzan el objetivo completo, sigue sin forzar más fechas ni realizar altas parciales iniciales.
- Simulación y aplicación reales autorizadas por el usuario: 106 turnos creados para 27/10 (36), 28/10 (35), 29/10 (35); 53 pendientes/53 confirmados. Auditoría API de catálogo/asignaciones, duración/precio, futuro y cero cruces aprobada. Reejecución sin duplicados (106 existentes/0 nuevos). Cookie temporal eliminada. Históricos intactos.
- 18 tests del script aprobados; evidencia docs/qa/turn-90/local-seed-verification.md. Verificación visual del usuario y PR del ajuste pendientes. Esta ejecución cierra la verificación autenticada que había quedado pendiente al integrar #87.

- Publicación directa del ajuste en develop autorizada por el usuario el 2026-10-24 («subilo directo a develop»), reemplazando el PR pendiente. Base remota ffccca4 sin avances adicionales; 18 pruebas Python repetidas y aprobadas. Sin consulta de CI ni cambios adicionales en la DB.

## TURN-92 — Contrato de disponibilidad administrativa (2026-12-15)

- `GET /api/v1/availability/slots` devuelve el contrato diario o por rango documentado en `api-contracts-mvp.md`, con zona IANA del negocio y offsets por slot. Los días sin disponibilidad se devuelven con un arreglo vacío.
- La disponibilidad administrativa reutiliza el cálculo existente de horarios, excepciones, duración, intervalo y bloqueos. Las consultas de rango incluyen hasta 31 días calendario y la exclusión de un turno se aplica a los bloqueos de la selección vigente.
- El script de turnos locales usa el rango al planificar y la respuesta diaria antes de cada alta. Public booking conserva su contrato.
- Para TURN-71, enviar `date` con servicio y profesional en la vista diaria. Usar `from`/`to` para rango y enviar `exclude_appointment_id` al reprogramar. Conservar los offsets y distinguir el arreglo vacío de una respuesta de error.
- QA local: `make test` aprobó 807 pruebas, con 5 omitidas por la suite y sin fallas. La prueba HTTP de TURN-92 sobre PostgreSQL verificó rango, offsets, aislamiento entre negocios y exclusión del turno al editar. `make test-local-appointments` aprobó las 18 pruebas del script, con simulación, aplicación y reejecución.

## TURN-105 — Alta administrativa de turnos

El alta recibe cliente existente o rápido y un horario con offset. El backend valida el negocio, la asignación y la disponibilidad bajo el bloqueo del profesional. Persiste duración, precio, fin y origen calculados. El cliente rápido se guarda en la misma transacción. El script local usa el contrato de alta actualizado.

## TURN-109 — Edición administrativa de turnos

PATCH valida las referencias del negocio dentro de la transacción. La reprogramación comparte las reglas de alta, bloquea al profesional de destino, excluye el turno actual y recalcula precio, duración y fin. Cambiar notas o cliente mantiene los valores del turno. Las pruebas cubren el contrato HTTP, el aislamiento por negocio, el rollback ante conflictos y la competencia entre alta y edición en PostgreSQL. Integrar antes del frontend de TURN-74.

## TURN-134 — Transiciones de estado para TURN-75

Las cuatro acciones administrativas validan el estado bajo el mismo bloqueo que la edición. La cancelación acepta `cancellation_reason`, el alias anterior `cancellationReason` y un objeto vacío. El flujo público bloquea el turno tras validar el token y conserva sus reglas de cancelación. Las pruebas de PostgreSQL cubren la persistencia del motivo, la liberación del horario, el aislamiento entre negocios y los conflictos con edición, otras transiciones y cancelación pública. Integrar antes del frontend de TURN-75.
