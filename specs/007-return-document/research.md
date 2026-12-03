# Research: Devolución de documento con observaciones (HU-38)

No había `NEEDS CLARIFICATION` en la spec. Las decisiones se toman sobre el código de HU-35 y
HU-37 (`DocumentWorkflowServiceImpl`, `Document.submitForReview/approve`, `DocumentApprovalEvent`,
`DocumentViewerResolver`) y la validación existente (`GlobalExceptionHandler`,
`PasswordsMatchValidator`).

## R1. Dónde vive la transición

- **Decision**: método nuevo `returnToAuthor(Long id, ReturnDocumentRequestDto request, AuditContext audit)`
  en `DocumentWorkflowService` / `DocumentWorkflowServiceImpl`. El nombre ya lo anuncia el Javadoc
  de la interfaz ("HU-38/HU-39 añadirán returnToAuthor y archive").
- **Rationale**: la constitución 1.1.0 asigna a esa interfaz todas las transiciones del flujo; no hace
  falta enmienda. `return` es palabra reservada en Java, por eso `returnToAuthor`.
- **Alternatives considered**: `reject` (sugiere rechazo definitivo, descartado por D-03).

## R2. Permiso, autoría y acceso: reutilizar lo de HU-37

- **Decision**: misma secuencia que `approve`: `findForUpdateByIdAndStatus(id, ACTIVE)` (404) →
  `documentAccessValidator.validateAccess` (403 + `ACCESS_DENIED`) → comprobación de aprobador
  activo y no autor (403) → método de dominio (409). El helper privado `assertCanApprove` se
  renombra a `assertCanResolveReview` y lo usan las dos transiciones, con los mismos mensajes
  (`document.approve.forbidden`, `document.approve.own-document`), como exige HU-38 criterio 6.
- **Rationale**: el permiso ya se lee de la base en cada solicitud para ADMIN y EDITOR
  (`DocumentViewer.activeApprover`, R2 de HU-37). No se añade ningún colaborador.
- **Alternatives considered**: duplicar la comprobación con mensajes propios de devolución (la HU
  pide expresamente los mismos mensajes).

## R3. Concurrencia entre aprobar y devolver

- **Decision**: el bloqueo `PESSIMISTIC_WRITE` de `findForUpdateByIdAndStatus` ya serializa todas
  las transiciones sobre la misma fila. La segunda solicitud (aprobar o devolver) lee el estado
  confirmado y el método de dominio lanza 409 con `document.workflow.already-processed`, clave ya
  creada en HU-37 para este fin.
- **Rationale**: cubre FR-007/FR-008 y SC-004 sin columna `@Version` ni SQL condicional.

## R4. Regla de estado en el dominio

- **Decision**: `Document.returnToAuthor(String alreadyProcessedMessage)`: si
  `workflowStatus != IN_REVIEW` lanza `ConflictException`; si no, `workflowStatus = DRAFT`. No toca
  `cycleNumber`: el siguiente `submitForReview` lo incrementa (HU-35 criterio 4).
- **Rationale**: mismo patrón que `approve`. El evento RETURNED queda en el ciclo que cierra.

## R5. Validación de las observaciones

- **Decision**: restricción propia `@ReturnObservations` sobre el campo `comment` de
  `ReturnDocumentRequestDto`, con `ReturnObservationsValidator` en `document/dto/validation`
  (mismo lugar y patrón que `PasswordsMatch` en `user`). El validador trabaja sobre el texto sin
  espacios externos y emite **una sola** violación, la primera que aplique:
  1. `null` o en blanco → `{validation.document.return.comment.required}` "Debe indicar el motivo de la devolución"
  2. menos de 10 caracteres → `{validation.document.return.comment.min}` "Las observaciones deben tener al menos {min} caracteres"
  3. más de 1000 caracteres → `{validation.document.return.comment.max}` "Las observaciones no pueden exceder {max} caracteres"
- **Rationale**: con `@NotBlank` + `@Size(min = 10, max = 1000)` estándar, (a) `@Size` cuenta los
  espacios externos, así que `"   corto     "` pasaría, y (b) un texto en blanco de 10+ caracteres
  dispara las dos y `GlobalExceptionHandler` conserva la primera de un orden no determinista. El
  validador propio da el mensaje exacto de la HU en cada caso y se prueba unitariamente.
- **Cuerpo ausente**: el cuerpo es obligatorio (`@RequestBody` sin `required = false`). Sin cuerpo,
  Spring lanza `HttpMessageNotReadableException` → 400 con `error.bad-request-body`, como cualquier
  otro endpoint con cuerpo obligatorio. `{}` o `{"comment": null}` sí dan "Debe indicar el motivo de
  la devolución". El cliente web siempre envía el cuerpo.
- **Orden**: la validación de entrada ocurre en el controlador (`@Valid`), antes de cualquier
  comprobación del servicio, como en el resto del API.
- **Alternatives considered**: validar en el servicio (mezcla 400 de entrada con reglas de negocio y
  rompe el orden habitual); `@Pattern` (no resuelve los tres mensajes).

## R6. Forma de la respuesta

- **Decision**: `ReturnDocumentResponseDto(id, workflowStatus, cycleNumber, returnedBy, returnedAt,
  comment, message)`; `returnedBy` es el id del usuario (`Long`), igual que `approvedBy`. Mapper
  `toReturnResponse(Document, DocumentApprovalEvent, String message)` (3 parámetros).
- **Rationale**: simétrico a HU-37. El nombre de quien devolvió se mostrará con el historial (HU-41).

## R7. Registro del evento (DRY)

- **Decision**: helper privado `newEvent(Document document, DocumentApprovalEventType type, Long actorId)`
  que devuelve el builder de `DocumentApprovalEvent` ya con documento, ciclo vigente, tipo y usuario.
  Cada transición añade `comment` (y `fileHashAtEvent` en la aprobación), llama `build()` y lo guarda.
  Se aplica a `submitForReview`, `approve` y `returnToAuthor`.
- **Rationale**: regla DRY de `CLAUDE.md` (sería la tercera copia del builder) respetando el máximo de
  3 parámetros de la constitución.
- **Alternatives considered**: `recordEvent(document, type, actorId, comment, fileHash)` (5
  parámetros); dejar el builder copiado en cada método.

## R8. Bitácora, logs y mensajes

- **Decision**: `ActivityAction.RETURN_DOC` (`action` es `VARCHAR(50)` sin `CHECK`, sin migración).
  Detail: `"cycle_number: N"`. Las observaciones no se escriben en la bitácora técnica (`log`) ni en
  `detail`: viven en `document_approval_events`. Claves nuevas: las tres de validación de R5 y
  `document.returned.success` = "Documento devuelto al autor con sus observaciones".
- **Rationale**: excepciones ya mapeadas (`BusinessRuleException(FORBIDDEN)`, `ConflictException`,
  `ResourceNotFoundException`); sin tocar `GlobalExceptionHandler` ni `BusinessErrorCode`.

## R9. Ficha del documento y reenvío

- **Decision**: sin cambios. La ficha ya solo informa `submittedAt` en `IN_REVIEW`. Las observaciones
  destacadas en la ficha son de HU-41. El reenvío (HU-35) ya funciona desde DRAFT e incrementa el
  ciclo; se cubre con una prueba de servicio que encadena devolver → enviar.
