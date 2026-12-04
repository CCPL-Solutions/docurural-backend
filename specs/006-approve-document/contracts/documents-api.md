# Contrato: aprobación de documento (HU-37)

Rutas con el `context-path` `/api`. Solo se describe lo nuevo.

## `POST /api/documents/{id}/approve` (ADMIN, EDITOR) — NUEVO

Autorización: `@PreAuthorize("hasAnyRole('ADMIN', 'EDITOR')")`. Además, en el servicio y en este
orden: el actor debe poder ver el documento (HU-29 + HU-42), ser aprobador activo (`can_approve`,
`ACTIVE`, leído de la base en cada solicitud) y no ser su autor; el documento debe estar
`IN_REVIEW`.

**Cuerpo** (`application/json`, opcional; puede omitirse por completo):

```json
{ "comment": "Revisado contra el acta física. Conforme." }
```

| Campo | Tipo | Reglas |
|-------|------|--------|
| `comment` | string, nullable | máx. 1000 caracteres; vacío o en blanco se guarda como ausente |

**200 OK** — `ApproveDocumentResponseDto`:

```json
{
  "id": 48,
  "workflowStatus": "APPROVED",
  "cycleNumber": 1,
  "approvedBy": 7,
  "approvedAt": "2026-12-02T09:40:12",
  "comment": "Revisado contra el acta física. Conforme.",
  "fileHash": "9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08",
  "fileHashNote": null,
  "message": "Documento aprobado"
}
```

Sin huella registrada: `"fileHash": null, "fileHashNote": "Sin hash disponible"`.

**Errores** (formato estándar `ApiErrorResponseDto`):

| Código | Cuándo | Mensaje |
|--------|--------|---------|
| 400 | `comment` supera 1000 caracteres | "El comentario no puede exceder 1000 caracteres" |
| 401 | Token ausente o expirado | — |
| 403 | READER (regla de rol) | denegación por rol vigente |
| 403 | El actor no puede ver el documento (sensibilidad o estado) — registra `ACCESS_DENIED` | "No tiene permisos para acceder a este documento" |
| 403 | Sin permiso de aprobar vigente (incluye ADMIN sin la casilla, permiso retirado, usuario desactivado) | "No tiene permisos para aprobar documentos" |
| 403 | El actor cargó el documento | "No puede aprobar un documento que usted mismo cargó" |
| 404 | No existe un documento activo con ese id | "Documento no encontrado con id {id}" |
| 409 | El documento no está `IN_REVIEW` (aprobado o devuelto por otro, borrador, sin flujo, archivado) | "El documento ya fue procesado por otro usuario. Actualice la pantalla" |

**Efectos** (todo en una transacción; la bitácora en la suya propia):

- `documents.workflow_status = 'APPROVED'` (`cycle_number`, archivo, huella y metadatos sin cambios).
- Un `document_approval_events` con `event_type = 'APPROVED'`, ciclo vigente, aprobador,
  comentario y `file_hash_at_event`.
- `activity_log`: `APPROVE_DOC` (un fallo aquí no revierte la aprobación).

## Endpoints existentes

Sin cambios de contrato. Efecto indirecto: un documento aprobado pasa a ser oficial y lo ven todos
los roles según HU-29 (HU-42); la ficha deja de informar `submittedAt` (HU-35).
