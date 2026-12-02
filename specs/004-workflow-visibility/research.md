# Research: Visibilidad de documentos según el estado del flujo (HU-42)

Sin `NEEDS CLARIFICATION` abiertos tras la sesión de aclaraciones del 2026-11-28. Este documento
registra las decisiones técnicas tomadas al diseñar.

## R1 — Dónde vive la regla de visibilidad

- **Decision**: la regla "quién ve qué" vive en un único `record DocumentViewer` (paquete
  `document.service`) con dos predicados: `canSeeSensitivity(SensitivityLevel)` y
  `canSeeWorkflowOf(DocumentWorkflowStatus, Long authorId)`. `DocumentSpecifications.visibleTo(viewer)`
  traduce esos mismos predicados a SQL **decidiendo en Java qué cláusulas añadir según el
  viewer** (ADMIN: ninguna; aprobador no ADMIN: solo `sensitivity = INTERNAL`; resto: además
  `workflow_status IN oficiales OR uploaded_by = :userId`). `DocumentAccessValidator` usa los
  predicados del record para el acceso directo. El conjunto de estados oficiales es
  `DocumentWorkflowStatus.OFFICIAL` (NOT_REQUIRED, APPROVED, ARCHIVED), compartido por ambos.
- **Rationale**: la nota técnica de HU-42 pide un predicado único para que HU-29 y HU-42 no se
  apliquen en lugares distintos. Hoy la sensibilidad está duplicada (ternario `actorIsAdmin` en la
  búsqueda y `if` en el validador) y el dashboard no la aplica. Concentrar la decisión en el
  viewer deja una sola fuente de verdad y una sola matriz de pruebas (`DocumentViewerTest`).
- **Alternatives considered**: (a) verificar el acceso directo con
  `repository.exists(idEquals(id).and(visibleTo(viewer)))`: una sola expresión, pero no permite
  distinguir el motivo (sensibilidad vs estado) que exige el detalle de ACCESS_DENIED, y añade un
  SQL por consulta. (b) JPQL `@Query` con parámetros booleanos (`:allStatuses = true OR ...`):
  duplica la regla en un string JPQL, y Postgres planifica peor los `OR` con parámetros.

## R2 — Resolución del usuario que consulta

- **Decision**: componente `DocumentViewerResolver` (`@Component`, paquete `document.service`)
  con `DocumentViewer current()`. Lee `CustomUserPrincipal` del `SecurityContext` (id y rol del
  JWT) y, **solo para EDITOR**, consulta `UserService.isActiveApprover(userId)` (HU-32). Para
  ADMIN no hace falta (ve todo) y un READER nunca puede aprobar (`CHECK` de V3). Sin principal
  autenticado lanza `IllegalStateException` (todos los endpoints afectados son autenticados).
- **Rationale**: FR-002 exige leer `can_approve` en cada solicitud, no del token. El módulo
  `user` no depende de `document`, así que no hay ciclo. Consultar solo para EDITOR evita un SQL
  por solicitud a ADMIN y READER.
- **Alternatives considered**: resolver el viewer en el controlador: obligaría al controlador a
  inyectar `UserService` y no cubriría el dashboard ni el validador. Incluir `can_approve` en el
  JWT: descartado por la nota técnica de HU-32.

## R3 — Firma de la búsqueda

- **Decision**: `DocumentSearchService.search(DocumentSearchFiltersDto filters,
  DocumentPageRequestDto paging, AuditContext audit)` y `getFilterOptions()` sin parámetros. El
  `boolean actorIsAdmin` desaparece: la regla de `uploadedBy` solo-ADMIN y la visibilidad salen
  del viewer.
- **Rationale**: la firma actual tiene 12 parámetros y un flag booleano que bifurca el
  comportamiento (Principio III). Añadir `workflowStatus` como parámetro 13 empeoraría el
  incumplimiento; como la historia obliga a tocar la firma, se corrige aquí.
- **Alternatives considered**: añadir el parámetro 13 y dejar el refactor: deja un incumplimiento
  mayor en un archivo que esta historia ya cambia.

## R4 — Validación del filtro `workflowStatus`

- **Decision**: el controlador recibe `workflowStatus` como `String`; el servicio lo convierte con
  `DocumentWorkflowStatus` y, si no es un valor válido (comparación sin distinguir mayúsculas),
  lanza `BusinessRuleException(INVALID_ARGUMENT)` con la clave nueva
  `document.search.workflow-status.invalid` → 400.
- **Rationale**: un `@RequestParam` de tipo enum con valor inválido produce
  `MethodArgumentTypeMismatchException`, que hoy cae en el manejador genérico (500), y el
  Principio VIII prohíbe tocar `GlobalExceptionHandler`. Es el mismo patrón que `sortBy`/`sortDir`.
- **Alternatives considered**: `@RequestParam DocumentWorkflowStatus`: 500 ante valores inválidos.

## R5 — Dashboard sobre el predicado único (y fuera de `DocumentRepository`)

- **Decision**: `DashboardServiceImpl` deja de inyectar `DocumentRepository` y usa cuatro métodos
  nuevos de `DocumentQueryService`, todos calculados con `visibleTo(viewer)`:
  `countVisible()`, `countVisibleUploadedSince(LocalDateTime)`,
  `countVisibleByCategory(Collection<Long> categoryIds)` y `findRecentVisible(int limit)`
  (→ `List<DocumentSummaryResponseDto>`). La distribución por categoría se calcula con un
  `count(spec.and(categoryIdEquals(id)))` por categoría devuelta por
  `CategoryService.findAllCategoryNames` (hoy 8), omitiendo las de conteo 0 como ya se hace.
- **Rationale**: FR-008 con Q2 = A exige el predicado completo en el dashboard.
  `JpaSpecificationExecutor` no admite `GROUP BY`; ~10 `COUNT` indexados sobre ≤10.000 filas son
  despreciables y no requieren código de repositorio sin pruebas. De paso se elimina la mitad
  `dashboard` de la desviación D-4 (Principio I) y el dashboard ya no recibe entidades de otro
  módulo.
- **Alternatives considered**: (a) fragmento de repositorio con Criteria API y `GROUP BY` sobre la
  `Specification`: una sola consulta, pero ~40 líneas de Criteria sin cobertura posible (no hay
  pruebas de integración). (b) Consulta `@Query` agrupada con parámetros de visibilidad: duplica la
  regla (R1). (c) Mantener `DocumentRepository` en el dashboard y pasarle la `Specification`:
  profundiza D-4.

## R6 — Corrección del estado de los documentos preexistentes

- **Decision**: migración nueva `V6__reset_migrated_documents_to_not_required.sql` con
  `UPDATE documents SET workflow_status = 'NOT_REQUIRED' WHERE workflow_status = 'APPROVED';`.
- **Rationale**: Q1 = A y Principio VI (V5 es inmutable). Mientras no exista HU-37 nadie puede
  aprobar, así que todo `APPROVED` proviene de V5. Es idempotente por construcción. **Condición**:
  V6 debe desplegarse antes que HU-37; si HU-37 llegara antes, el `UPDATE` revertiría
  aprobaciones reales.
- **Alternatives considered**: restringir el `UPDATE` a `created_at` anterior a la fecha de V5:
  innecesario hoy y frágil (depende del reloj del despliegue).

## R7 — Rendimiento (FR-012)

- **Decision**: no se añaden índices. El predicado añade `sensitivity_level = 'INTERNAL'` (ya
  presente hoy para no ADMIN) y `(workflow_status IN (...) OR uploaded_by = ?)`; existe
  `idx_documents_workflow_status` (V5) y el índice de `uploaded_by` de V1.
- **Rationale**: con ≤10.000 filas Postgres resuelve el `OR` con un seq scan o un BitmapOr en
  milisegundos; el límite de 3 s está muy lejos. La verificación queda en el quickstart
  (`EXPLAIN ANALYZE`).
- **Alternatives considered**: índice compuesto `(status, workflow_status, sensitivity_level)`:
  prematuro para el volumen.

## R8 — Orden de las comprobaciones en el acceso directo

- **Decision**: (1) documento activo o 404; (2) sensibilidad (detalle actual con
  `sensitivity_level`); (3) estado del flujo (detalle nuevo con `workflow_status`). Mismo
  mensaje `document.access.forbidden` y mismo `BusinessErrorCode.FORBIDDEN` (403) en ambos casos.
- **Rationale**: FR-005. Un documento RESTRICTED en Borrador mantiene el registro de HU-29 que ya
  consultan los reportes de auditoría.
