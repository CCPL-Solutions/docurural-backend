# Data Model: Envío de documento a revisión (HU-35)

## Documento (`documents`) — sin cambios de esquema

Campos que esta historia modifica (ya existen desde HU-33, `V5`):

| Campo | Cambio en el envío |
|-------|--------------------|
| `workflow_status` | `DRAFT` → `IN_REVIEW` |
| `cycle_number` | `N` → `N + 1` (primer envío: 0 → 1) |

Nada más cambia (FR-015): archivo, `file_hash`, metadatos, sensibilidad, categoría y `status`.

**Método de dominio** `Document.submitForReview()`:

- Precondición: `workflowStatus == DRAFT`; si no, lanza la señal de conflicto (409).
- Efecto: `workflowStatus = IN_REVIEW`; `cycleNumber += 1`.
- La validación de autoría y acceso no vive en la entidad (es del servicio).

### Transiciones del flujo (contexto)

| Transición | Origen | Destino | HU | En esta historia |
|------------|--------|---------|----|------------------|
| Enviar a revisión | DRAFT | IN_REVIEW | HU-35 | **Sí** |
| Aprobar | IN_REVIEW | APPROVED | HU-37 | No |
| Devolver | IN_REVIEW | DRAFT | HU-38 | No |
| Archivar | APPROVED | ARCHIVED | HU-39 | No |

Desde `NOT_REQUIRED`, `IN_REVIEW`, `APPROVED` o `ARCHIVED`, el envío responde 409.

## Evento del flujo de aprobación (`document_approval_events`) — NUEVA (`V7`)

| Columna | Tipo | Restricciones | Notas |
|---------|------|---------------|-------|
| `id` | BIGSERIAL | PK | |
| `document_id` | BIGINT | NOT NULL, FK → `documents.id` | |
| `cycle_number` | INT | NOT NULL, `CHECK (cycle_number >= 1)` | Ciclo resultante del envío |
| `event_type` | VARCHAR(30) | NOT NULL, `CHECK IN ('SUBMITTED','RETURNED','APPROVED','ARCHIVED','METADATA_CHANGED')` | HU-35 solo genera `SUBMITTED` |
| `user_id` | BIGINT | NOT NULL, FK → `users.id` | Quien ejecutó la acción |
| `comment` | TEXT | NULL | Nota del autor (≤ 500, validada en la API) |
| `file_hash_at_event` | VARCHAR(64) | NULL | Se usará en `APPROVED` (HU-37); `NULL` en `SUBMITTED` |
| `created_at` | TIMESTAMP | NOT NULL, DEFAULT NOW() | Fecha y hora del evento |

Índices: `idx_document_approval_events_document_id`, `idx_document_approval_events_event_type`,
`idx_document_approval_events_document_id_cycle_number (document_id, cycle_number)`.

**Entidad JPA** `DocumentApprovalEvent` (`document/entity`):

- `documentId` y `userId` como `Long` planos (sin `@ManyToOne`, ver research R5).
- `eventType` como `@Enumerated(STRING)` de `DocumentApprovalEventType`.
- Sin setters; todas las columnas `updatable = false`; `createdAt` asignado en `@PrePersist`.
- Solo adición: ningún servicio modifica ni elimina eventos (FR-010).

**Enum** `DocumentApprovalEventType` (`document/enums`): `SUBMITTED`, `RETURNED`, `APPROVED`,
`ARCHIVED`, `METADATA_CHANGED`.

**Repositorio** `DocumentApprovalEventRepository`:

- `save` (inserción del evento).
- `findFirstByDocumentIdAndCycleNumberAndEventType(Long, int, DocumentApprovalEventType)` →
  `Optional`, para la fecha del envío en curso en la ficha (R7).

## Bitácora de actividad (`activity_log`) — sin cambios de esquema

- Nuevo valor de `ActivityAction`: `SUBMIT_DOC` (columna `VARCHAR(50)` sin `CHECK`).
- Detalle: `cycle_number: N`.

## Validaciones

| Regla | Dónde | Resultado |
|-------|-------|-----------|
| Nota ≤ 500 caracteres | `SubmitDocumentRequestDto` (`@Size`) | 400 |
| Nota vacía o en blanco | Servicio | se guarda `NULL` |
| Documento activo | Repositorio (`status = ACTIVE`) | 404 |
| Visible para el actor (HU-29 + HU-42) | `DocumentAccessValidator` | 403 + `ACCESS_DENIED` |
| Actor ADMIN o autor | Servicio | 403 `document.submit.forbidden` |
| Estado `DRAFT` | `Document.submitForReview()` | 409 `document.workflow.not-draft` |
