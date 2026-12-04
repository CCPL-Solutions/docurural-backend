# Data Model: indicador `canApprove`

**Sin cambios de esquema.** No hay migraciones, columnas, índices ni consultas nuevas. El indicador
se calcula en cada consulta de la ficha y no se almacena.

## Datos que intervienen (todos existentes)

| Origen | Dato | Uso en el indicador |
|--------|------|---------------------|
| `documents.workflow_status` | estado del flujo | debe ser `IN_REVIEW` |
| `documents.sensitivity_level` | sensibilidad | `RESTRICTED`/`CONFIDENTIAL` exigen ADMIN |
| `documents.uploaded_by` | autor | el usuario no puede ser el autor |
| JWT (principal) | `userId`, `role` | identidad y rol del visor (el rol ya se valida contra la base en el filtro) |
| `users.can_approve`, `users.status`, `users.role` | permiso vigente | `UserService.isActiveApprover(userId)`, leído en cada solicitud |

## Objetos de dominio afectados

### `Document` (entidad) — método nuevo

| Miembro | Cambio |
|---------|--------|
| `isInReview()` | **Nuevo**. `workflowStatus == IN_REVIEW`. |
| `approve(msg)`, `returnToAuthor(msg)` | Su guarda usa `!isInReview()`; mismo comportamiento y mismo 409. |

### `DocumentViewer` (record, regla única de visibilidad) — métodos nuevos

| Miembro | Cambio |
|---------|--------|
| `isAuthorOf(Document)` | **Nuevo**. `userId.equals(document.getUploadedBy().getId())`. Lo usa también `assertCanResolveReview`. |
| `canResolveReviewOf(Document)` | **Nuevo**. `isInReview() && canSeeSensitivity(level) && activeApprover && !isAuthorOf(document)`. Puro: no lanza, no registra. |

### `DocumentDetailResponseDto` (record de respuesta) — componente nuevo

| Componente | Tipo | Nulo | Descripción |
|------------|------|------|-------------|
| `canApprove` | `boolean` | nunca | `true` si el usuario autenticado puede aprobar o devolver el documento en este momento (HU-37/HU-38, criterio 1). |

## Tabla de verdad (FR-002)

| Estado | Sensibilidad | Visor | `canApprove` |
|--------|--------------|-------|--------------|
| `IN_REVIEW` | INTERNAL | EDITOR o ADMIN activo con permiso, no autor | `true` |
| `IN_REVIEW` | RESTRICTED / CONFIDENTIAL | ADMIN activo con permiso, no autor | `true` |
| `IN_REVIEW` | RESTRICTED / CONFIDENTIAL | EDITOR con permiso | — (403 de acceso, como hoy) |
| `IN_REVIEW` | cualquiera | autor, aunque tenga permiso | `false` |
| `IN_REVIEW` | cualquiera | ADMIN o EDITOR sin permiso, o con permiso retirado | `false` |
| cualquiera visible | cualquiera visible | READER | `false` |
| `NOT_REQUIRED`, `DRAFT`, `APPROVED`, `ARCHIVED` | cualquiera visible | cualquiera | `false` |
