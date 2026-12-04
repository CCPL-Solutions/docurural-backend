# Research: Restricciones de edición y eliminación según el estado del flujo (HU-40)

La spec no deja `NEEDS CLARIFICATION`. Las decisiones parten del código vigente:

- `DocumentCommandServiceImpl.updateMetadata` y `deleteLogical`.
- `Document` y sus reglas de transición.
- `DocumentWorkflowServiceImpl`: el bloqueo de fila y `newEvent`.
- `FieldUpdater`.
- `DocumentApprovalEventType.METADATA_CHANGED`, que ya existe.

## R1. Dónde viven las reglas de estado

- **Decision**: tres predicados de dominio en `Document`:
  - `isMetadataLockedFor(UserRole role)`: `IN_REVIEW` y `ARCHIVED` → `true`; `APPROVED` →
    `role != ADMIN`; `DRAFT` y `NOT_REQUIRED` → `false`.
  - `requiresChangeReason()`: `true` solo en `APPROVED`.
  - `isDeletable()`: `DRAFT` o `NOT_REQUIRED`.

  `DocumentCommandServiceImpl` los consulta y lanza `ConflictException` con el mensaje resuelto.
  El mensaje de bloqueo depende del estado y se elige con un `switch` privado
  (`lockedMessageKey(status)`).
- **Rationale**:
  - La regla queda en el dominio, junto a `submitForReview`, `approve` y `returnToAuthor`.
  - Los predicados no reciben flags que bifurquen su comportamiento: el rol es un dato
    (Principio III).
  - Cada predicado se prueba con una matriz estado × rol sin servicio.
  - El servicio conserva la decisión del mensaje, como el resto de transiciones, que reciben el
    mensaje ya resuelto.
- **Alternatives considered**:
  - Un método `assertMetadataEditableBy(role, message)` con el mensaje ya resuelto. Obliga a
    resolver un mensaje distinto según el estado antes de saber si hace falta.
  - Las reglas en el enum `DocumentWorkflowStatus`. Haría que el enum dependa de `UserRole` del
    módulo `user`. `Document` ya conoce a `User`.
  - Un componente aparte `DocumentEditPolicy`. Añade un colaborador por tres condiciones.

## R2. Orden de las comprobaciones

- **Decision**:
  - **Edición** (`updateMetadata`):
    1. Rol y Bean Validation (controlador).
    2. `findForUpdateByIdAndStatus` (404).
    3. Categoría activa (404).
    4. Actor (404).
    5. Regla de HU-13 (403 `document.edit.forbidden`).
    6. `isMetadataLockedFor` (409).
    7. `requiresChangeReason` → motivo obligatorio y mínimo de 10 (400).
    8. Reglas de sensibilidad de HU-28.
    9. Aplicar y comparar.
  - **Eliminación** (`deleteLogical`):
    1. `@PreAuthorize ADMIN`.
    2. `findForUpdateByIdAndStatus` (404).
    3. `isDeletable` (409).
    4. Marcar como eliminado.
- **Rationale**:
  - El 403 de HU-13 va antes del estado para no revelar el estado a quien no puede editar.
    Así se hizo en HU-37 y HU-38, donde el permiso se evalúa antes que el estado.
  - El motivo se valida después del estado. Así el EDITOR autor de un Aprobado recibe 409 (la
    causa real) y no "motivo obligatorio".
  - El mínimo del motivo va antes de las reglas de sensibilidad. Es una validación de entrada
    condicionada al estado, y el ADMIN no debe ver un error de sensibilidad en una solicitud que
    igual será rechazada.

## R3. Concurrencia con las transiciones

- **Decision**: `updateMetadata` y `deleteLogical` cargan el documento con
  `documentRepository.findForUpdateByIdAndStatus(id, ACTIVE)`. Es el mismo
  `PESSIMISTIC_WRITE` que usan `submitForReview`, `approve` y `returnToAuthor`, en lugar de
  `findByIdAndStatus`.
- **Rationale**:
  - Serializa la edición y la eliminación con las transiciones sobre la misma fila (FR-013).
  - Si un envío a revisión llega primero, la edición lee `IN_REVIEW` y responde 409.
  - Si la edición llega primero, el envío espera y luego encuentra los metadatos ya corregidos.
  - El método no lleva `@EntityGraph`, para no bloquear categorías ni usuarios. `category` y
    `uploadedBy` se cargan de forma perezosa dentro de la misma transacción, donde también corre
    el mapper.
- **Alternatives considered**:
  - Una columna `@Version` (bloqueo optimista). Requiere migración y un manejo nuevo de
    `OptimisticLockException`.
  - Mantener `findByIdAndStatus`. Deja una ventana en la que la edición se guarda sobre un
    documento recién enviado.

## R4. Motivo del cambio: DTO y validación

- **Decision**:
  - `UpdateDocumentMetadataRequestDto` gana el componente
    `@Nullable @Size(max = 500, message = "{validation.document.change-reason.size}") String changeReason`.
    Así cumple el Principio IX: una restricción que lo acota más el marcador de nulabilidad.
  - En el servicio, solo si `document.requiresChangeReason()`:
    - Si es `null` o en blanco: `FieldValidationException("changeReason", "document.change-reason.required")`.
    - Si `strip().length() < 10`: `FieldValidationException("changeReason", "document.change-reason.min")`.
    - Ajuste del 2026-12-03, acordado con el frontend (spec `008-workflow-edit-restrictions`): los
      dos rechazos llegaban como `BusinessRuleException(INVALID_ARGUMENT)`, sin `fieldErrors`, y el
      cliente no podía distinguirlos de otros 400 de negocio ni mostrarlos bajo el campo.
  - El motivo se guarda sin espacios externos (`strip()`).
- **Rationale**:
  - La obligatoriedad depende del estado del documento, que el validador del DTO no conoce. Por
    eso no puede ser una restricción Bean.
  - La cota máxima sí es independiente del estado. Se declara en el DTO como acotación de
    entrada, válida en cualquier estado (FR-006/FR-014).
  - Se mide sobre el texto recibido. Es una diferencia despreciable frente a medir sin espacios
    y evita una restricción propia como `@ReturnObservations`.
- **Alternatives considered**:
  - Una restricción de clase sobre el DTO. No tiene acceso al estado del documento.
  - Un endpoint separado para editar Aprobados. Duplica el contrato de HU-13 y la doc de HU fija
    `PUT /api/documents/{id}` con `change_reason`.

## R5. Detalle de bitácora con valor anterior y nuevo

- **Decision**:
  - `FieldUpdater` (en `shared/util`) gana, de forma aditiva, el registro de cada cambio como
    `FieldChange(String field, Object previous, Object current)` y el método `changes()`.
    `changedFields()` sigue igual para `UserServiceImpl` y `CategoryServiceImpl`.
  - `applyMetadataUpdates` pasa a devolver `List<FieldChange>`. También registra como
    `FieldChange` la categoría (por id) y la sensibilidad.
  - El detalle se arma según el estado:
    - **No aprobado** (sin cambios respecto al MVP): `"Campos modificados: " + nombres`. Se
      conserva la forma actual `sensitivityLevel: X → Y` dentro de la lista.
    - **Aprobado**: `"motivo: <motivo>; campos: title: <anterior> → <nuevo>, …"`.
- **Rationale**: el criterio 6 de HU-40 exige anterior → nuevo. Extender `FieldUpdater` evita
  una segunda forma de detectar cambios solo para el documento, y los demás usos no cambian.
  `activity_log.detail` es `TEXT`, así que una descripción de 500 caracteres cabe.
- **Alternatives considered**:
  - Comparar dos instantáneas del documento. Duplica la detección de cambios.
  - Usar el nombre de la categoría en lugar del id. Requiere cargar la anterior y el resto del
    detalle ya usa `categoryId`.

## R6. Evento METADATA_CHANGED

- **Decision**:
  - `DocumentCommandServiceImpl` inyecta `DocumentApprovalEventRepository`, que pertenece al
    mismo módulo.
  - Tras guardar el documento Aprobado con cambios, inserta un `DocumentApprovalEvent` con los
    siguientes datos:
    - `eventType = METADATA_CHANGED`
    - `cycleNumber = document.getCycleNumber()`
    - `userId = actorId`
    - `comment = motivo`
    - `fileHashAtEvent = null`
  - La inserción va en la misma transacción `@Transactional`, sin `REQUIRES_NEW`, como los demás
    eventos del flujo.
  - Si no hay cambios, no se inserta nada.
  - El evento se inserta **antes** de `activityLogService.record`. Si el evento falla, la
    excepción se propaga antes de abrir la transacción REQUIRES_NEW de la bitácora, y no queda un
    `EDIT_DOC` de una edición revertida.
- **Rationale**:
  - Si el evento falla, la edición se revierte. Es parte del historial del trámite (FR-008).
  - `ActivityLogService` sigue en `REQUIRES_NEW` y su fallo no revierte nada (Principio VIII).
- **Alternatives considered**:
  - Delegar en `DocumentWorkflowService`. No es una transición de estado y abriría una
    dependencia cruzada entre servicios de escritura.
  - Un servicio nuevo `DocumentApprovalEventService`. Es un `save` de una línea en el mismo
    módulo.

## R7. Eliminación

- **Decision**: `deleteLogical` comprueba `document.isDeletable()` tras localizar el documento.
  Si no se puede eliminar, lanza `ConflictException(messageResolver.get("document.delete.not-allowed"))`.
  La regla de rol sigue siendo `hasRole('ADMIN')`, sin cambios.
- **Rationale**: es exactamente HU-40 criterio 8 y HU-14 queda intacta para `NOT_REQUIRED`.

## R8. Reclasificación masiva de sensibilidad (HU-28B)

- **Decision**: `raiseSensitivityForCategory` **no** se restringe por estado. Sigue subiendo la
  sensibilidad de documentos Aprobados y Archivados cuando el ADMIN eleva el mínimo de la
  categoría.
- **Rationale**:
  - Es una medida de protección de datos del sistema (Ley 1581/2012) y no una edición de
    metadatos por un usuario. Solo endurece el acceso.
  - HU-29 prevalece sobre el flujo por decisión D-07.
  - Bloquearla dejaría documentos oficiales con una sensibilidad menor que la de su categoría.
- **Alternatives considered**: excluir los Aprobados y Archivados de la reclasificación. Debilita
  HU-28B.

## R9. Archivo del documento

- **Decision**: hoy ninguna operación permite cambiar el archivo: `updateMetadata` no recibe
  archivo y `PUT /{id}/file` no existe. HU-34 aplicará la regla "solo en DRAFT" y el 409 del
  criterio 7. Esta historia solo verifica, en las pruebas de US3, que editar un Aprobado no
  cambia `filePath` ni `fileHash`.

## R10. Respuestas HTTP

- 409 con la `ConflictException` existente, ya mapeada a `CONFLICT`.
- 400 por motivo ausente o corto con la nueva `FieldValidationException` (paquete
  `shared/exception`), que `GlobalExceptionHandler` traduce al formato de validación:
  `message` "Errores de validación" y `fieldErrors.changeReason` con el texto del rechazo.
- 400 por cota máxima con Bean Validation: `fieldErrors.changeReason`.
- Así los tres rechazos del motivo llegan en el mismo campo. No se toca `BusinessErrorCode`.
- `UpdateDocumentMetadataResponseDto` no cambia: ya incluye `workflowStatus`.
