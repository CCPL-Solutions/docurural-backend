[← Volver al README](../README.md)

# Modelo de datos

Flyway gestiona el versionado del esquema. Las migraciones se encuentran en:

```
src/main/resources/db/migration/
├── V1__init_schema.sql                          # Esquema consolidado: users, categories, documents, activity_log
├── V2__seed_categories.sql                      # Carga las 8 categorías documentales predefinidas
├── V3__add_can_approve_to_users.sql             # users.can_approve + CHECK que lo prohíbe en READER (HU-32)
├── V4__add_requires_approval_to_categories.sql  # categories.requires_approval, false por defecto (HU-31)
├── V5__add_workflow_status_to_documents.sql     # documents.workflow_status + cycle_number; activos → APPROVED (HU-33)
├── V6__reset_migrated_documents_to_not_required.sql  # APPROVED → NOT_REQUIRED: corrige V5 según D-08 v1.1 (HU-42)
└── V7__create_document_approval_events.sql      # document_approval_events: eventos del flujo, solo adición (HU-35)
```

El modo DDL de Hibernate es `validate`: **nunca crea ni modifica tablas automáticamente**. Cualquier cambio de
esquema se hace en una nueva migración `V{n}__descripcion.sql`; las migraciones existentes nunca se modifican.

## Entidades y relaciones

| Entidad       | Tabla            |
|---------------|--------------------|
| `User`        | `users`              |
| `Category`    | `categories`           |
| `Document`    | `documents`               |
| `ActivityLog` | `activity_log`               |
| `DocumentApprovalEvent` | `document_approval_events` |

`DocumentApprovalEvent` guarda `documentId` y `userId` como identificadores planos (FK en la base, sin
`@ManyToOne`), para que el módulo `document` no dependa del repositorio de `user`.

En las demás entidades, todas las relaciones son `@ManyToOne(fetch = LAZY)` y unidireccionales (no hay colecciones `@OneToMany`):

- `Document.category` → `Category` (obligatoria)
- `Document.uploadedBy` → `User` (obligatoria)
- `Category.createdBy` → `User` (opcional, para permitir el seed de categorías por Flyway)
- `ActivityLog.user` → `User` (obligatoria)
- `ActivityLog.document` → `Document` (opcional; acciones como `LOGIN`/`LOGOUT`/`CREATE_USER` no tienen documento asociado)

## Indicadores del flujo de aprobación

| Tabla.columna                  | Tipo                             | Significado                                                                                              |
|--------------------------------|----------------------------------|----------------------------------------------------------------------------------------------------------|
| `users.can_approve`            | `BOOLEAN NOT NULL DEFAULT FALSE` | El usuario puede aprobar documentos. `CHECK ck_users_can_approve_not_reader`: nunca `true` en `READER`. |
| `categories.requires_approval` | `BOOLEAN NOT NULL DEFAULT FALSE` | Los documentos cargados en la categoría deben pasar por el flujo de aprobación.                         |

Los cambios de ambos indicadores quedan en `activity_log.detail` con el formato `can_approve: a → b` (`EDIT_USER`)
y `requires_approval: a → b` (`EDIT_CATEGORY`).

## Estado del flujo de aprobación de documentos

| Tabla.columna               | Tipo                                         | Significado                                                                                          |
|-----------------------------|----------------------------------------------|------------------------------------------------------------------------------------------------------|
| `documents.workflow_status` | `VARCHAR(20) NOT NULL DEFAULT 'NOT_REQUIRED'` | Estado en el flujo (`CHECK ck_documents_workflow_status`). Independiente de `status` (vigente/eliminado). Índice `idx_documents_workflow_status`. |
| `documents.cycle_number`    | `INT NOT NULL DEFAULT 0`                     | Ciclos de envío a revisión (`CHECK ck_documents_cycle_number`, `>= 0`).                              |

Al cargar, el backend fija `DRAFT` si la categoría tiene `requires_approval = true` en ese momento y `NOT_REQUIRED`
en caso contrario (HU-33); el cliente no puede enviarlo y editar la categoría del documento no lo recalcula. La
entrada `UPLOAD` de `activity_log.detail` añade `; workflow_status: X`. La migración `V5` dejó los documentos activos
existentes en `APPROVED`; `V6` los devuelve a `NOT_REQUIRED` (D-08 v1.1), de modo que todos los documentos previos al
flujo quedan Sin flujo. Solo es válida mientras no exista la aprobación (HU-37).

El `ACCESS_DENIED` por estado del flujo (HU-42) usa el detalle `document_id: X, workflow_status: Y, user_role: Z`; el
de sensibilidad conserva `document_id: X, sensitivity_level: Y, user_role: Z`.

## Eventos del flujo de aprobación

`document_approval_events` (`V7`, HU-35) registra cada paso del trámite y es la fuente del historial (HU-41). Es
solo de adición: ningún evento se modifica ni se elimina. Se inserta en la misma transacción que la transición.

| Columna              | Tipo                     | Restricciones                                                                                  |
|----------------------|--------------------------|------------------------------------------------------------------------------------------------|
| `id`                 | `BIGSERIAL`              | PK                                                                                             |
| `document_id`        | `BIGINT NOT NULL`        | FK → `documents.id`                                                                            |
| `cycle_number`       | `INT NOT NULL`           | `CHECK ck_document_approval_events_cycle_number` (`>= 1`)                                      |
| `event_type`         | `VARCHAR(30) NOT NULL`   | `CHECK ck_document_approval_events_event_type`: `SUBMITTED`, `RETURNED`, `APPROVED`, `ARCHIVED`, `METADATA_CHANGED` |
| `user_id`            | `BIGINT NOT NULL`        | FK → `users.id`                                                                                |
| `comment`            | `TEXT`                   | Nota del autor, comentario u observaciones                                                     |
| `file_hash_at_event` | `VARCHAR(64)`            | Hash vigente al aprobar (HU-37)                                                                |
| `created_at`         | `TIMESTAMP NOT NULL`     | `DEFAULT NOW()`                                                                                |

Índices: `idx_document_approval_events_document_id`, `idx_document_approval_events_event_type` e
`idx_document_approval_events_document_id_cycle_number (document_id, cycle_number)`.

El envío a revisión (HU-35) pasa `documents.workflow_status` de `DRAFT` a `IN_REVIEW`, incrementa
`documents.cycle_number` (el primer envío abre el ciclo 1) e inserta un evento `SUBMITTED` con la nota opcional.
La acción `SUBMIT_DOC` de `activity_log` lleva el detalle `cycle_number: N`.

Al corregir los metadatos de un documento `APPROVED` (HU-40), solo un ADMIN y con motivo, se inserta un evento
`METADATA_CHANGED` en el ciclo vigente, con el motivo en `comment` y `file_hash_at_event` nulo, en la misma
transacción que la edición. La acción `EDIT_DOC` de `activity_log` lleva entonces el detalle
`motivo: <texto>; campos: <campo>: <anterior> → <nuevo>, …`; en los demás estados conserva el formato
`Campos modificados: [...]`.

La aprobación (HU-37) pasa `documents.workflow_status` de `IN_REVIEW` a `APPROVED` sin cambiar `cycle_number` e
inserta un evento `APPROVED` (el visto bueno) con el comentario opcional y, en `file_hash_at_event`, la huella
`documents.file_hash` vigente (`NULL` si el documento no la tiene). La acción `APPROVE_DOC` de `activity_log` lleva
el detalle `cycle_number: N; file_hash: <hash|none>`.

La devolución (HU-38) pasa `documents.workflow_status` de `IN_REVIEW` a `DRAFT` sin cambiar `cycle_number` (el
siguiente envío abre el ciclo N+1) e inserta un evento `RETURNED` con las observaciones obligatorias en `comment` y
`file_hash_at_event` en `NULL`. La acción `RETURN_DOC` de `activity_log` lleva el detalle `cycle_number: N`; las
observaciones no se copian a la bitácora. Cada ciclo tiene a lo sumo un evento de resolución (`APPROVED` o
`RETURNED`).

## Enums de dominio

| Enum                | Valores                                                                                                                                                |
|----------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------|
| `UserRole`            | `ADMIN`, `EDITOR`, `READER`                                                                                                                              |
| `UserStatus`           | `ACTIVE`, `INACTIVE`                                                                                                                                       |
| `DocumentStatus`        | `ACTIVE`, `DELETED`                                                                                                                                          |
| `DocumentWorkflowStatus` | `NOT_REQUIRED`, `DRAFT`, `IN_REVIEW`, `APPROVED`, `ARCHIVED`                                                                                                |
| `DocumentApprovalEventType` | `SUBMITTED`, `RETURNED`, `APPROVED`, `ARCHIVED`, `METADATA_CHANGED`                                                                                       |
| `DocumentFormat`         | `PDF`, `DOCX`, `XLSX`, `JPG`, `PNG`                                                                                                                             |
| `CategoryStatus`          | `ACTIVE`, `INACTIVE`                                                                                                                                               |
| `SensitivityLevel`         | `INTERNAL`, `RESTRICTED`, `CONFIDENTIAL` (jerárquico)                                                                                                                 |
| `ActivityAction`            | `LOGIN`, `LOGOUT`, `UPLOAD`, `DOWNLOAD`, `VIEW`, `EDIT_DOC`, `DELETE_DOC`, `CREATE_USER`, `EDIT_USER`, `ACTIVATE_USER`, `DEACTIVATE_USER`, `CREATE_CATEGORY`, `EDIT_CATEGORY`, `ACTIVATE_CATEGORY`, `DEACTIVATE_CATEGORY`, `SEARCH`, `ACCESS_DENIED`, `SUBMIT_DOC`, `APPROVE_DOC`, `RETURN_DOC` |
| `BusinessErrorCode`          | `INVALID_ARGUMENT` (400), `FORBIDDEN` (403), `PAYLOAD_TOO_LARGE` (413), `UNSUPPORTED_MEDIA_TYPE` (415)                                                                  |

## Categorías predefinidas

| Categoría        | Descripción                                                               | Sensibilidad por defecto |
|-------------------|--------------------------------------------------------------------------------|-----------------------------|
| Actas               | Actas de reuniones, consejos directivos, comités                                  | INTERNAL                     |
| Resoluciones          | Resoluciones rectorales y administrativas                                            | INTERNAL                     |
| Matrículas              | Documentos de inscripción y registro de estudiantes                                    | RESTRICTED                   |
| Certificados               | Constancias de estudio, certificados de notas, diplomas                                  | RESTRICTED                   |
| Correspondencia                | Comunicados oficiales enviados y recibidos                                                  | INTERNAL                     |
| Informes                          | Informes pedagógicos, académicos, de gestión y del programa de biotecnología                   | INTERNAL                     |
| Normatividad                         | Manuales de convivencia, PEI, planes de área, protocolos del laboratorio de biotecnología          | INTERNAL                     |
| Otro                                    | Documentos que no corresponden a ninguna categoría anterior                                        | INTERNAL                     |

Tras la migración `V4`, las 8 categorías quedan con `requires_approval = false`; el `ADMIN` decide cuáles activar.
