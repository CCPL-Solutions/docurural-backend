# Data Model: Restricciones de edición y eliminación según el estado (HU-40)

**Sin migraciones.** Se reutilizan:

- `documents.workflow_status` y `documents.cycle_number` (V5).
- `document_approval_events` (V7), con el tipo `METADATA_CHANGED` ya previsto.
- `activity_log` con las acciones existentes `EDIT_DOC` y `DELETE_DOC`.

## Documento (`documents`): reglas por estado

| workflow_status | Editar metadatos | Motivo exigido | Eliminar (ADMIN) |
|-----------------|------------------|----------------|------------------|
| `NOT_REQUIRED` | Regla HU-13 (autor EDITOR o ADMIN) | No | Sí |
| `DRAFT` | Regla HU-13 (autor EDITOR o ADMIN) | No | Sí |
| `IN_REVIEW` | Nadie → 409 "en revisión" | — | No → 409 |
| `APPROVED` | Solo ADMIN. EDITOR autor → 409 "aprobado" | Sí (10–500) | No → 409 |
| `ARCHIVED` | Nadie → 409 "archivado" | — | No → 409 |

Predicados de dominio nuevos en `Document` (R1):

- `isMetadataLockedFor(UserRole role)`.
- `requiresChangeReason()`.
- `isDeletable()`.

Ninguna operación de esta historia cambia `workflow_status`, `cycle_number`, `file_path` ni
`file_hash`.

## Solicitud de edición (`UpdateDocumentMetadataRequestDto`)

| Componente | Cambio | Reglas |
|------------|--------|--------|
| `changeReason` | **nuevo** | `@Nullable`, `@Size(max = 500)` siempre. Si el documento está `APPROVED`: obligatorio y mínimo 10 caracteres sin espacios externos (servicio). Se guarda con `strip()`. Se ignora en los demás estados. |

Los demás componentes no cambian.

## Evento del flujo (`document_approval_events`): nuevo uso

| Campo | Valor para METADATA_CHANGED |
|-------|-----------------------------|
| `document_id` | documento editado |
| `cycle_number` | ciclo vigente del documento (no cambia) |
| `event_type` | `METADATA_CHANGED` |
| `user_id` | ADMIN que editó |
| `comment` | motivo del cambio (sin espacios externos) |
| `file_hash_at_event` | `NULL` |
| `created_at` | ahora |

Solo se inserta cuando un documento `APPROVED` se edita con al menos un cambio. Es solo de adición
y se confirma en la misma transacción que la edición.

## Bitácora (`activity_log.detail`)

| Caso | Acción | Detalle |
|------|--------|---------|
| Edición en `NOT_REQUIRED` / `DRAFT` | `EDIT_DOC` | sin cambios: `Campos modificados: [title, sensitivityLevel: INTERNAL → RESTRICTED]` |
| Edición en `APPROVED` | `EDIT_DOC` | `motivo: <texto>; campos: title: <anterior> → <nuevo>, categoryId: 3 → 5, …` |
| Eliminación | `DELETE_DOC` | sin cambios: `Título: <título>` |
| Rechazos 400/403/409 | — | no se registra nada |

## Registro de cambio (`shared/util/FieldChange`)

`record FieldChange(String field, Object previous, Object current)` es nuevo y aditivo (R5).
Lo produce `FieldUpdater.changes()`. `changedFields()` conserva su contrato.
