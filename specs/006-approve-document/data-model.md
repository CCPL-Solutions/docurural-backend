# Data Model: Aprobación de documento (HU-37)

**Sin cambios de esquema.** No hay migración nueva: todas las columnas y tablas que usa esta
historia ya existen (V3, V5, V7).

## Document (`documents`) — sin columnas nuevas

| Campo | Uso en HU-37 |
|-------|--------------|
| `workflow_status` | `IN_REVIEW → APPROVED` |
| `cycle_number` | se lee para el evento; **no cambia** |
| `uploaded_by` | regla de autoría (FR-004) |
| `sensitivity_level` | regla de acceso (HU-29, vía `DocumentAccessValidator`) |
| `file_hash` | se copia al evento; puede ser `NULL` (documentos previos a HU-30) |
| `status` | solo `ACTIVE`; otro valor → 404 |

Método de dominio nuevo: `approve(String alreadyProcessedMessage)`.

### Transición

```text
IN_REVIEW ──approve──▶ APPROVED
DRAFT | NOT_REQUIRED | APPROVED | ARCHIVED ──approve──▶ 409 (sin cambios)
```

## DocumentApprovalEvent (`document_approval_events`) — sin cambios de estructura

Esta historia empieza a insertar el tipo `APPROVED` (el visto bueno):

| Campo | Valor |
|-------|-------|
| `document_id` | id del documento |
| `cycle_number` | ciclo vigente del documento (el del último envío) |
| `event_type` | `APPROVED` |
| `user_id` | id del aprobador |
| `comment` | comentario normalizado (`NULL` si vacío o en blanco) |
| `file_hash_at_event` | `documents.file_hash` en ese momento (`NULL` si no hay) |
| `created_at` | fecha y hora de la aprobación |

Solo adición: ninguna columna actualizable. Retirar después el permiso al aprobador no lo altera.

## User (`users`) — solo lectura, vía `UserService.isActiveApprover`

`can_approve = true`, `status = ACTIVE` y `role <> 'READER'`, consultado en cada solicitud
(`DocumentViewerResolver`, ahora también para ADMIN).

## activity_log

Acción nueva `APPROVE_DOC` (enum `ActivityAction`; columna `VARCHAR(50)` sin `CHECK`). Detail:
`cycle_number: N; file_hash: <hash|none>`.

## DTO

| DTO | Campos | Validación |
|-----|--------|------------|
| `ApproveDocumentRequestDto` (opcional) | `comment` | `@Nullable @Size(max = 1000)`; en blanco → ausente |
| `ApproveDocumentResponseDto` | `id`, `workflowStatus`, `cycleNumber`, `approvedBy`, `approvedAt`, `comment`, `fileHash`, `fileHashNote`, `message` | — |
