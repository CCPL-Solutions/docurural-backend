# Data Model: Devolución de documento con observaciones (HU-38)

**Sin cambios de esquema.** Todas las columnas y tipos existen desde V3–V7.

## Document (`documents`) — transición nueva

| Campo | Antes | Después | Nota |
|-------|-------|---------|------|
| `workflow_status` | `IN_REVIEW` | `DRAFT` | Único campo que cambia. |
| `cycle_number` | N | N | No cambia; el siguiente envío (HU-35) lo lleva a N+1. |
| archivo, `file_hash`, metadatos, `sensitivity_level`, `category_id` | — | — | Sin cambios (FR-013). |

Método de dominio: `Document.returnToAuthor(String alreadyProcessedMessage)`.
Precondición: `workflowStatus == IN_REVIEW`; si no, `ConflictException(alreadyProcessedMessage)` (409).

### Diagrama de estados (tras HU-38)

```text
           submit (HU-35, ciclo+1)
  DRAFT ───────────────────────────▶ IN_REVIEW
    ▲                                  │   │
    │      return (HU-38, mismo ciclo) │   │ approve (HU-37)
    └──────────────────────────────────┘   ▼
                                        APPROVED ──(HU-39)──▶ ARCHIVED
  NOT_REQUIRED: fuera del flujo (sin transiciones)
```

## DocumentApprovalEvent (`document_approval_events`) — nuevo tipo en uso

| Campo | Valor en una devolución |
|-------|-------------------------|
| `document_id` | documento devuelto |
| `cycle_number` | ciclo vigente (el que se cierra) |
| `event_type` | `RETURNED` |
| `user_id` | quien devolvió |
| `comment` | observaciones, sin espacios externos (10–1000 caracteres, obligatorias) |
| `file_hash_at_event` | `NULL` (solo se registra en `APPROVED`) |
| `created_at` | fecha y hora del evento |

Solo adición: nunca se edita ni se borra. Un ciclo tiene a lo sumo un evento de resolución
(`APPROVED` o `RETURNED`), garantizado por el bloqueo de fila y la regla de estado.

## ActivityLog (`activity_log`)

Acción nueva `RETURN_DOC` (enum `ActivityAction`; columna `VARCHAR(50)` sin `CHECK`).
`detail`: `"cycle_number: N"`. Las observaciones no se copian a la bitácora.

## DTOs

### `ReturnDocumentRequestDto` (entrada)

| Campo | Tipo | Validación (`@ReturnObservations`, sobre el texto sin espacios externos) |
|-------|------|------------------------------------------------------------------------|
| `comment` | `String` | `null`/blanco → "Debe indicar el motivo de la devolución"; < 10 → "Las observaciones deben tener al menos 10 caracteres"; > 1000 → "Las observaciones no pueden exceder 1000 caracteres". Una sola violación por solicitud. |

### `ReturnDocumentResponseDto` (salida)

| Campo | Tipo | Origen |
|-------|------|--------|
| `id` | `Long` | `document.id` |
| `workflowStatus` | `String` | `document.workflowStatus` (`DRAFT`) |
| `cycleNumber` | `int` | `event.cycleNumber` |
| `returnedBy` | `Long` | `event.userId` |
| `returnedAt` | `LocalDateTime` | `event.createdAt` |
| `comment` | `String` | `event.comment` |
| `message` | `String` | `document.returned.success` |

## Mensajes nuevos (`messages.properties`)

| Clave | Texto |
|-------|-------|
| `validation.document.return.comment.required` | Debe indicar el motivo de la devolución |
| `validation.document.return.comment.min` | Las observaciones deben tener al menos {min} caracteres |
| `validation.document.return.comment.max` | Las observaciones no pueden exceder {max} caracteres |
| `document.returned.success` | Documento devuelto al autor con sus observaciones |

Reutilizados de HU-37: `document.approve.forbidden`, `document.approve.own-document`,
`document.workflow.already-processed`.
