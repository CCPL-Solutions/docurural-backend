# Data Model: Visibilidad de documentos según el estado del flujo (HU-42)

No se añaden tablas, columnas ni índices. Cambian los datos de `documents.workflow_status`
(migración correctiva) y aparecen tipos de dominio en memoria.

## Persistencia

### `documents` (sin cambios de esquema)

| Columna | Uso en HU-42 |
|---------|--------------|
| `status` | Solo `ACTIVE` es visible (sin cambios). |
| `sensitivity_level` | `INTERNAL` visible para todos; `RESTRICTED`/`CONFIDENTIAL` solo ADMIN (HU-29). |
| `workflow_status` | `NOT_REQUIRED`, `APPROVED`, `ARCHIVED` = oficiales (visibles para todos); `DRAFT`, `IN_REVIEW` = no oficiales. Índice `idx_documents_workflow_status` (V5). |
| `uploaded_by` | Autor: ve sus propios no oficiales INTERNAL. Índice `idx_documents_uploaded_by` (V1). |

### `users` (sin cambios de esquema)

`role`, `status` y `can_approve` se leen en cada solicitud vía `UserService.isActiveApprover`
(activo + `can_approve` + rol ≠ READER).

### Migración `V6__reset_migrated_documents_to_not_required.sql`

```text
UPDATE documents SET workflow_status = 'NOT_REQUIRED' WHERE workflow_status = 'APPROVED';
```

- Corrige V5 (D-08 v1.1). V5 no se modifica.
- Válida solo mientras no exista HU-37 (todo `APPROVED` proviene de V5).
- Idempotente: una segunda ejecución no encuentra filas.

### `activity_log` — nueva variante de detalle de `ACCESS_DENIED`

| Motivo | `detail` |
|--------|----------|
| Sensibilidad (HU-29, sin cambios) | `document_id: 47, sensitivity_level: RESTRICTED, user_role: EDITOR` |
| Estado del flujo (nuevo) | `document_id: 48, workflow_status: DRAFT, user_role: READER` |

El detalle de `SEARCH` añade `estado=DRAFT` a la lista de filtros cuando se usa el filtro.

## Tipos de dominio (memoria)

### `DocumentWorkflowStatus` (enum existente)

- Nuevo `Set<DocumentWorkflowStatus> OFFICIAL = {NOT_REQUIRED, APPROVED, ARCHIVED}`.
- Nuevo `boolean isOfficial()`.
- Nuevo `static Optional<DocumentWorkflowStatus> parse(String)` (sin distinguir mayúsculas;
  `Optional.empty()` si no es válido).

### `DocumentViewer` (record nuevo, `document.service`)

| Componente | Tipo | Origen |
|------------|------|--------|
| `userId` | `Long` | `CustomUserPrincipal.id` (JWT) |
| `role` | `UserRole` | `CustomUserPrincipal.role` (JWT) |
| `activeApprover` | `boolean` | `UserService.isActiveApprover(userId)`; solo se consulta para EDITOR |

| Método | Regla |
|--------|-------|
| `isAdmin()` | `role == ADMIN` |
| `canSeeSensitivity(level)` | `isAdmin() \|\| level == INTERNAL` |
| `canSeeAllUnofficial()` | `isAdmin() \|\| activeApprover` |
| `canSeeWorkflowOf(status, authorId)` | `status.isOfficial() \|\| canSeeAllUnofficial() \|\| userId.equals(authorId)` |
| `visibleWorkflowStatuses()` | `role == READER ? OFFICIAL : todos` (opciones del panel, FR-010) |

Matriz resultante (documento activo):

| Viewer | INTERNAL oficial | INTERNAL no oficial propio | INTERNAL no oficial ajeno | RESTRICTED/CONFIDENTIAL |
|--------|:-:|:-:|:-:|:-:|
| ADMIN (con o sin `can_approve`) | ✅ | ✅ | ✅ | ✅ |
| EDITOR aprobador activo | ✅ | ✅ | ✅ | ❌ |
| EDITOR | ✅ | ✅ | ❌ | ❌ |
| READER | ✅ | — | ❌ | ❌ |

### `DocumentSpecifications.visibleTo(DocumentViewer)` (nuevo)

Cláusulas añadidas a `isActive()` según el viewer:

| Viewer | Cláusulas |
|--------|-----------|
| ADMIN | ninguna |
| aprobador no ADMIN | `sensitivity_level = 'INTERNAL'` |
| resto | `sensitivity_level = 'INTERNAL' AND (workflow_status IN OFFICIAL OR uploaded_by = :userId)` |

También nuevo `workflowStatusEquals(DocumentWorkflowStatus)` (`null` si el filtro no se usa).

### DTO

| DTO | Cambio |
|-----|--------|
| `DocumentSummaryResponseDto` | + `String workflowStatus` |
| `ActiveFiltersResponseDto` | + `String workflowStatus` (`null` si no se filtra) |
| `FilterOptionsResponseDto` | + `List<String> workflowStatuses` |
| `DocumentSearchFiltersDto` (nuevo) | `q, categoryId, responsibleArea, dateFrom, dateTo, uploadedBy, workflowStatus` |
| `DocumentPageRequestDto` (nuevo) | `page, size, sortBy, sortDir` |

`RecentDocumentResponseDto` y los demás DTO del dashboard no cambian de forma; cambian sus valores.
