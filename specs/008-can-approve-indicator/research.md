# Research: indicador `canApprove` en la ficha del documento

No había `NEEDS CLARIFICATION` en el contexto técnico. Las decisiones siguientes salen de leer el
código actual de HU-37/HU-38 (`DocumentWorkflowServiceImpl`, `DocumentViewer`,
`DocumentViewerResolver`, `DocumentAccessValidator`, `DocumentQueryServiceImpl`, `Document`).

## R1 — Dónde vive la regla compartida

**Decision**: un predicado puro en el record `DocumentViewer`:

```text
canResolveReviewOf(Document document) =
      document.isInReview()
  &&  canSeeSensitivity(document.getSensitivityLevel())
  &&  activeApprover
  && !isAuthorOf(document)
```

Se extraen dos piezas que hoy están escritas en línea y que pasan a usar también las transiciones:

- `Document.isInReview()`: la guarda de `Document.approve()` y `Document.returnToAuthor()` pasa de
  `this.workflowStatus != IN_REVIEW` a `!isInReview()`.
- `DocumentViewer.isAuthorOf(Document)`: `assertCanResolveReview` pasa de
  `viewer.userId().equals(document.getUploadedBy().getId())` a `viewer.isAuthorOf(document)`.

Así, aprobar, devolver y el indicador consultan exactamente los mismos cuatro predicados:
`canSeeSensitivity` (vía `DocumentAccessValidator`), `activeApprover`, `isAuthorOf` e `isInReview`.
Las transiciones los evalúan uno a uno porque cada fallo tiene su propio mensaje y código (403
acceso, 403 permiso, 403 autoría, 409 estado); el indicador los combina en un `boolean`.

**Rationale**: `DocumentViewer` ya es "la regla única de visibilidad" del módulo (CLAUDE.md) y ya
contiene `canSeeSensitivity` y `activeApprover`. Es un record sin dependencias: el predicado es
puro, no lanza excepciones y no registra nada (FR-005), y se prueba sin mocks en `DocumentViewerTest`.

La condición de visibilidad por estado (`canSeeWorkflowOf`) no se repite en el predicado: para un
aprobador activo siempre es verdadera (`canSeeAllUnofficial`), así que no añade nada a la
conjunción. La prueba de coherencia de R4 lo verifica.

**Alternatives considered**:

- *Método `canResolveReview(document)` público en `DocumentWorkflowService`*: deja la regla junto a
  las transiciones, pero obliga a `DocumentQueryService` (lectura) a depender del servicio de
  escritura del flujo y añade un octavo colaborador indirecto; además el servicio tendría que
  resolver el visor otra vez. Se descarta por el reparto CQRS.
- *Reimplementar las condiciones en `DocumentQueryServiceImpl`*: es la copia que prohíbe FR-004.
- *Que `assertCanResolveReview` llame a `canResolveReviewOf` y lance un 403 genérico*: rompería los
  mensajes diferenciados de HU-37 (criterios 5 y 6) y el orden de comprobaciones (FR-009).
- *Predicado con parámetros primitivos `(status, authorId, sensitivity)`*: coherente con
  `canSeeWorkflowOf`, pero con tres argumentos que el llamador debe sacar siempre del mismo
  documento; pasar el `Document` evita mezclarlos. `DocumentViewer` y `Document` están en el mismo
  módulo, sin coste de acoplamiento.

## R2 — Dónde se calcula y con qué visor

**Decision**: en `DocumentQueryServiceImpl.findDetailById`, después de
`documentAccessValidator.validateAccess(document, audit)`:

```text
boolean canApprove = documentViewerResolver.current().canResolveReviewOf(document);
```

`DocumentViewerResolver` ya está inyectado en el servicio (lo usa el dashboard), así que no hay
colaboradores nuevos.

**Rationale**: la ficha es lectura (`DocumentQueryService`). Calcularlo después del control de
acceso garantiza que el 403 y su `ACCESS_DENIED` siguen ocurriendo antes y exactamente igual
(FR-005, FR-007): si el usuario no puede ver el documento, el indicador nunca se calcula.

`current()` consulta `users.can_approve` y el estado del usuario en la base en cada llamada para
ADMIN y EDITOR (READER no consulta), con lo que se cumple FR-003 sin tocar el JWT.

**Coste**: para ADMIN y EDITOR, la ficha pasa a resolver el visor dos veces (una en
`validateAccess`, otra aquí): una consulta `exists` adicional por clave primaria. Es el mismo patrón
que ya usan `approve` y `returnToAuthor` (validador + `assertCanResolveReview`). Se acepta por
simplicidad.

**Alternatives considered**: sobrecargar `validateAccess(document, viewer, audit)` para resolver el
visor una sola vez. Ahorra una consulta trivial a cambio de tocar el validador y sus pruebas; no
compensa en un cambio aditivo. Queda como mejora posible si se mide un problema.

## R3 — Forma del campo en la respuesta

**Decision**: componente `boolean canApprove` (primitivo) al final de `DocumentDetailResponseDto`,
con `@Schema(requiredMode = REQUIRED)`. El mapper `toDetailResponse(document, submittedAt)` pasa a
`toDetailResponse(document, submittedAt, canApprove)` con `@Mapping(target = "canApprove", source = "canApprove")`.

**Rationale**: el primitivo garantiza que nunca sea `null` (FR-006) y Jackson siempre lo serializa.
Tres parámetros respetan el límite del Principio III. El `boolean` es un dato que se copia, no un
flag que bifurque el comportamiento del mapper.

**Alternatives considered**: un record `DocumentDetailExtrasDto(submittedAt, canApprove)` para no
crecer en parámetros; prematuro con solo dos datos derivados.

## R4 — Cómo se garantiza "nunca verdadero si la acción se rechaza"

**Decision**: además de las pruebas por caso, una prueba de coherencia en
`DocumentWorkflowServiceTest`: para una matriz de visores (`viewerAdmin`, `viewerEditor`,
`viewerApprover`, `viewerAdminApprover`, `viewerReader`, autor y no autor) × documentos (los cinco
estados × INTERNAL/RESTRICTED/CONFIDENTIAL), se comprueba que
`viewer.canResolveReviewOf(document)` es verdadero si y solo si `approve` (y `returnToAuthor`) no
lanzan excepción con ese mismo visor y documento. Se usa `DocumentAccessValidator` real (con
`ActivityLogService` simulado) para que la sensibilidad y la visibilidad se evalúen de verdad.

**Rationale**: convierte FR-004 y SC-002 en algo comprobable de forma mecánica: si alguien cambia
una regla de aprobar o devolver sin pasar por los predicados compartidos, la prueba falla.

**Alternatives considered**: confiar solo en la revisión de código; no detecta divergencias futuras.

## R5 — Usuario desactivado con token vigente

**Decision**: no se cambia nada. `JwtAuthenticationFilter` ya rechaza la solicitud de un usuario
inactivo (`DisabledException`) antes de llegar a la ficha. A nivel de regla,
`UserService.isActiveApprover` exige `status = ACTIVE`, por lo que el visor de un usuario inactivo
tiene `activeApprover = false` y el indicador es falso. Se prueba en `DocumentQueryServiceTest` con
un visor `activeApprover = false` (mismo efecto que retirar el permiso) y ya está cubierto en
`UserServiceTest`/`DocumentViewerResolverTest`.

## R6 — Documentación

**Decision**: entrada `Added` en `CHANGELOG.md` bajo `[1.2.0]` (la entrega aún no liberada que
contiene HU-37/HU-38); en `docs/api-rest.md`, una viñeta en la sección de Documentos junto a la de
`submittedAt`; el `@Schema` del DTO actualiza el contrato OpenAPI; y en `CLAUDE.md` se menciona que
`DocumentViewer.canResolveReviewOf` es la regla compartida de aprobar/devolver.
