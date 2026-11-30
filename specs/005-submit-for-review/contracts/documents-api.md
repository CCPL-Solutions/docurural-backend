# Contrato: envío de documento a revisión (HU-35)

Rutas con el `context-path` `/api`. Solo se describe lo nuevo o lo que cambia.

## `POST /api/documents/{id}/submit` (ADMIN, EDITOR) — NUEVO

Autorización: `@PreAuthorize("hasAnyRole('ADMIN', 'EDITOR')")`. Además, en el servicio: el actor
debe poder ver el documento (HU-29 + HU-42) y ser ADMIN o su autor.

**Cuerpo** (`application/json`, opcional; puede omitirse por completo):

```json
{ "note": "Revisar la lista de asistentes de la página 2." }
```

| Campo | Tipo | Reglas |
|-------|------|--------|
| `note` | string, nullable | máx. 500 caracteres; vacío o en blanco se guarda como ausente |

**200 OK** — `SubmitDocumentResponseDto`:

```json
{
  "id": 48,
  "workflowStatus": "IN_REVIEW",
  "cycleNumber": 1,
  "submittedAt": "2026-11-29T10:15:30",
  "message": "Documento enviado a revisión"
}
```

**Errores** (formato estándar `ApiErrorResponseDto`):

| Código | Cuándo | Mensaje |
|--------|--------|---------|
| 400 | `note` supera 500 caracteres | mensaje de validación de `@Size` |
| 401 | Token ausente o expirado | — |
| 403 | READER (regla de rol) | denegación por rol vigente |
| 403 | El actor no puede ver el documento (sensibilidad o estado) — registra `ACCESS_DENIED` | "No tiene permisos para acceder a este documento" |
| 403 | EDITOR que no es el autor | "No tiene permisos para enviar este documento" |
| 404 | Documento inexistente o eliminado | "Documento no encontrado con id {id}" |
| 409 | El documento no está en `DRAFT` (incluido el envío concurrente perdedor) | "El documento ya no está en borrador. Actualice la pantalla" |

**Efectos de un 200**: `workflowStatus` → `IN_REVIEW`; `cycleNumber` + 1; un evento `SUBMITTED`
en `document_approval_events`; una entrada `SUBMIT_DOC` en `activity_log` (detalle
`cycle_number: N`). Ningún efecto en los códigos de error.

## `GET /api/documents/{id}` (ADMIN, EDITOR, READER) — CAMBIA

Campo nuevo en `DocumentDetailResponseDto`:

| Campo | Tipo | Valor |
|-------|------|-------|
| `submittedAt` | string (fecha-hora ISO), nullable | Fecha y hora del envío del ciclo en curso si `workflowStatus = IN_REVIEW`; `null` en cualquier otro estado |

```json
{ "id": 48, "workflowStatus": "IN_REVIEW", "submittedAt": "2026-11-29T10:15:30" }
```

Sin cambios en reglas de acceso ni en el resto de campos. La nota del autor no se expone (HU-41).

## Claves i18n nuevas (`messages.properties`)

| Clave | Texto |
|-------|-------|
| `document.submit.forbidden` | No tiene permisos para enviar este documento |
| `document.workflow.not-draft` | El documento ya no está en borrador. Actualice la pantalla |
| `document.submitted.success` | Documento enviado a revisión |
