# Contrato: devolución de documento con observaciones (HU-38)

Rutas con el `context-path` `/api`. Solo se describe lo nuevo.

## `POST /api/documents/{id}/return` (ADMIN, EDITOR) — NUEVO

Autorización: `@PreAuthorize("hasAnyRole('ADMIN', 'EDITOR')")`. Además, en el servicio y en este
orden: el actor debe poder ver el documento (HU-29 + HU-42), ser aprobador activo (`can_approve`,
`ACTIVE`, leído de la base en cada solicitud) y no ser su autor; el documento debe estar
`IN_REVIEW`. La validación del cuerpo ocurre antes que todo lo anterior.

**Cuerpo** (`application/json`, **obligatorio**):

```json
{ "comment": "Falta la firma del rector en la página 2 y la fecha del acta no coincide." }
```

| Campo | Tipo | Reglas (sobre el texto sin espacios al inicio/final) |
|-------|------|-----------------------------------------------------|
| `comment` | string | obligatorio; mínimo 10 y máximo 1000 caracteres; se guarda sin espacios externos |

**200 OK** — `ReturnDocumentResponseDto`:

```json
{
  "id": 48,
  "workflowStatus": "DRAFT",
  "cycleNumber": 1,
  "returnedBy": 7,
  "returnedAt": "2026-12-03T10:15:42",
  "comment": "Falta la firma del rector en la página 2 y la fecha del acta no coincide.",
  "message": "Documento devuelto al autor con sus observaciones"
}
```

**Errores** (formato estándar `ApiErrorResponseDto`):

| Código | Cuándo | Mensaje |
|--------|--------|---------|
| 400 | Sin cuerpo o JSON mal formado | mensaje genérico `error.bad-request-body` |
| 400 | `comment` ausente, `null`, vacío o en blanco | `fieldErrors.comment`: "Debe indicar el motivo de la devolución" |
| 400 | `comment` con menos de 10 caracteres | `fieldErrors.comment`: "Las observaciones deben tener al menos 10 caracteres" |
| 400 | `comment` con más de 1000 caracteres | `fieldErrors.comment`: "Las observaciones no pueden exceder 1000 caracteres" |
| 401 | Token ausente o expirado | — |
| 403 | READER (regla de rol) | denegación por rol vigente |
| 403 | El actor no puede ver el documento (sensibilidad o estado) — registra `ACCESS_DENIED` | "No tiene permisos para acceder a este documento" |
| 403 | Sin permiso de aprobar vigente (incluye ADMIN sin la casilla, permiso retirado, usuario desactivado) | "No tiene permisos para aprobar documentos" |
| 403 | El actor cargó el documento | "No puede aprobar un documento que usted mismo cargó" |
| 404 | No existe un documento activo con ese id | "Documento no encontrado con id {id}" |
| 409 | El documento no está `IN_REVIEW` (aprobado o devuelto por otro, borrador, sin flujo, archivado) | "El documento ya fue procesado por otro usuario. Actualice la pantalla" |

**Efectos** (todo en una transacción; la bitácora en la suya propia):

- `documents.workflow_status = 'DRAFT'` (`cycle_number`, archivo, huella y metadatos sin cambios).
- Un `document_approval_events` con `event_type = 'RETURNED'`, ciclo vigente, usuario y
  observaciones.
- `activity_log`: `RETURN_DOC` con detail `cycle_number: N` (un fallo aquí no revierte la devolución).

## Endpoints existentes

Sin cambios de contrato. Efectos indirectos:

- `POST /api/documents/{id}/submit` (HU-35) vuelve a aceptar el documento devuelto y abre el ciclo
  N+1.
- `POST /api/documents/{id}/approve` (HU-37) sobre un documento ya devuelto responde 409.
- El documento devuelto sigue siendo visible solo para su autor, los aprobadores activos y los ADMIN
  (HU-42).
