# Research: Envío de documento a revisión (HU-35)

Sin `NEEDS CLARIFICATION` abiertos: las tres aclaraciones de la spec (sesión 2026-11-29) y la
decisión de arquitectura R1 (validada con el responsable del proyecto) cierran lo que el documento
de HU deja abierto.

## R1. Dónde vive la transición: nueva interfaz `DocumentWorkflowService`

- **Decision**: crear `DocumentWorkflowService` / `DocumentWorkflowServiceImpl` en
  `document/service`, responsable de las transiciones del flujo de aprobación. HU-35 añade
  `submitForReview`; HU-37, HU-38 y HU-39 añadirán `approve`, `returnToAuthor` y `archive`.
- **Rationale**: es escritura, pero `DocumentCommandServiceImpl` ya tiene 11 colaboradores y cada
  historia del flujo le sumaría más. Las transiciones comparten precondiciones propias (bloqueo de
  fila, estado de origen, registro de eventos) que no tienen nada que ver con carga, edición o
  borrado.
- **Consecuencia de gobernanza**: la restricción técnica "Módulo `document` — CQRS" enumera cinco
  interfaces; añadir una sexta amplía materialmente esa guía → **enmienda MINOR 1.0.1 → 1.1.0**
  de la constitución, en un commit propio que solo toque `.specify/memory/constitution.md`
  (procedimiento de enmienda, paso 1). `CLAUDE.md` actualiza su tabla de reparto CQRS.
- **Alternatives considered**: añadir `submitForReview` a `DocumentCommandService` (sin enmienda,
  13 colaboradores y crecimiento continuo) — descartada por el usuario.

## R2. Concurrencia: bloqueo pesimista de la fila del documento

- **Decision**: nuevo método de repositorio `findForUpdateByIdAndStatus(Long id, DocumentStatus
  status)` con `@Lock(LockModeType.PESSIMISTIC_WRITE)` (`SELECT … FOR UPDATE` en PostgreSQL). La
  transición se valida y aplica sobre la entidad bloqueada, dentro de la misma transacción que
  inserta el evento.
- **Rationale**: la segunda solicitud concurrente espera al commit de la primera, relee la fila ya
  en `IN_REVIEW` y recibe 409 (FR-004/FR-005). La regla de estado queda en un método de dominio
  `Document.submitForReview()` probado en unitarias, no escondida en SQL. HU-37/HU-38/HU-39
  reutilizan el mismo método de repositorio. Método derivado de Spring Data, sin `@Query`.
- **Alternatives considered**: `UPDATE … WHERE workflow_status = 'DRAFT'` con `@Modifying` y
  conteo de filas (regla en SQL, sin pruebas: no hay pruebas de integración); `@Version` para
  bloqueo optimista (columna y migración extra, y un `ObjectOptimisticLockingFailureException` que
  habría que traducir a 409 sin tocar `GlobalExceptionHandler`).

## R3. Orden de validaciones y códigos HTTP

- **Decision**, en este orden dentro de `submitForReview`:
  1. Documento `ACTIVE` bloqueado → si no existe, `ResourceNotFoundException` (404, FR-006).
  2. `DocumentAccessValidator.validateAccess` → 403 `document.access.forbidden` + `ACCESS_DENIED`
     (FR-003). Reutiliza la regla única de HU-42; no se duplica.
  3. Autoría: el viewer es ADMIN o `viewer.userId() == uploadedBy.id` → si no, `BusinessRuleException
     (FORBIDDEN, document.submit.forbidden)` (FR-002).
  4. Estado: `Document.submitForReview()` exige `DRAFT` → si no, `ConflictException`
     (`document.workflow.not-draft`, 409) (FR-004).
- El READER se rechaza antes, en `@PreAuthorize("hasAnyRole('ADMIN', 'EDITOR')")` (403 por rol).
- **Rationale**: permiso antes que estado, para que un EDITOR ajeno nunca obtenga información del
  estado (recibe siempre 403). Acceso antes que autoría, como en la ficha (HU-42). `ConflictException`
  ya mapea a 409 en `GlobalExceptionHandler`, que no se toca (Principio VIII).
- **Alternatives considered**: añadir `BusinessErrorCode.CONFLICT` — innecesario porque
  `ConflictException` ya existe para "estado irreconciliable del recurso".

## R4. Identidad del actor: `DocumentViewerResolver`

- **Decision**: el servicio obtiene id y rol del actor con `DocumentViewerResolver.current()` (ya
  usado por el validador de acceso). No inyecta `UserRepository`.
- **Rationale**: evita agravar la desviación D-4 (dependencias cruzadas de repositorio). El rol del
  JWT es el mismo que usa `@PreAuthorize` y el validador de acceso; mantener una sola fuente evita
  decisiones contradictorias dentro de la misma solicitud.
- **Alternatives considered**: `UserRepository.findById` como `updateMetadata` (otro repositorio
  cruzado); `UserService` (no aporta nada que el viewer no tenga).

## R5. Registro de eventos del flujo: tabla `document_approval_events`

- **Decision**: entidad `DocumentApprovalEvent` en `document/entity`, enum
  `DocumentApprovalEventType` (SUBMITTED, RETURNED, APPROVED, ARCHIVED, METADATA_CHANGED) y
  `DocumentApprovalEventRepository`, todo en el módulo `document`. El autor del evento se guarda como
  `Long userId` (columna `user_id` con FK a `users`), **sin** `@ManyToOne` a `User`.
- **Rationale**: el evento es parte del trámite del documento (módulo `document`). Guardar el id
  plano evita `userRepository.getReferenceById` (otra dependencia cruzada, D-4); HU-41 resolverá
  nombres por `UserService`. La entidad no expone setters y todas sus columnas son
  `updatable = false`: solo adición (FR-010). Se inserta en la misma transacción que la transición
  (FR-009), no con `REQUIRES_NEW`: no es auditoría accesoria.
- **Alternatives considered**: reutilizar `activity_log` (mezcla trazabilidad del trámite con la
  bitácora técnica y no tiene ciclo ni hash); `@ManyToOne User` (dependencia cruzada).

## R6. Migración `V7__create_document_approval_events.sql`

- **Decision**: siguiente versión libre (V6 ya existe). `CREATE TABLE IF NOT EXISTS`, FK a
  `documents` y `users`, `CHECK` de `event_type` (VARCHAR + CHECK, restricción técnica), `CHECK
  (cycle_number >= 1)`, `file_hash_at_event VARCHAR(64) NULL`, `created_at TIMESTAMP NOT NULL DEFAULT
  NOW()` e índices `idx_document_approval_events_document_id`, `idx_document_approval_events_event_type`
  e `idx_document_approval_events_document_id_cycle_number`. Sin datos iniciales.
- **Rationale**: todo evento pertenece a un ciclo abierto por un envío, así que el ciclo mínimo es 1
  (coherente con la aclaración Q1). `activity_log.action` es `VARCHAR(50)` sin `CHECK`: `SUBMIT_DOC`
  no requiere migración.

## R7. Fecha del último envío en la ficha

- **Decision**: `DocumentDetailResponseDto` añade `submittedAt` (`LocalDateTime`, nullable).
  `DocumentQueryServiceImpl.findDetailById`, solo si el documento está `IN_REVIEW`, busca
  `findFirstByDocumentIdAndCycleNumberAndEventType(id, cycleNumber, SUBMITTED)` y pasa la fecha al
  mapper (`toDetailResponse(document, submittedAt)`); en otro estado, `null` (FR-013).
- **Rationale**: el ciclo vigente identifica sin ambigüedad el envío en curso; una consulta extra
  indexada solo para documentos en revisión. `DocumentApprovalEventRepository` es del mismo módulo,
  así que no hay dependencia cruzada.
- **Alternatives considered**: columna `submitted_at` en `documents` (dato duplicado del evento);
  `DocumentWorkflowService` expuesto a `DocumentQueryService` (acoplaría lectura a escritura).

## R8. Contrato del endpoint

- **Decision**: `POST /api/documents/{id}/submit`, cuerpo JSON opcional
  `SubmitDocumentRequestDto(@Nullable @Size(max = 500) String note)` con `@RequestBody(required =
  false)` y `@Valid`. Respuesta 200 `SubmitDocumentResponseDto(id, workflowStatus, cycleNumber,
  submittedAt, message)`. El servicio normaliza la nota: `null` o en blanco → `null`; si no, `trim()`.
- **Rationale**: nombre del endpoint fijado por la HU. 200 (no 201) porque no se crea un recurso
  direccionable; coherente con la edición y el borrado.

## R9. Bitácora y logging

- **Decision**: `ActivityAction.SUBMIT_DOC`, registrado con `ActivityLogService.record(SUBMIT_DOC,
  audit, documentId, "cycle_number: N")` tras guardar (REQUIRES_NEW intacto, FR-011). Un
  `log.info` por envío con `documentId`, `cycleNumber` y `submittedBy`; la nota no se escribe en el
  log (puede contener datos personales, Principio IX).
