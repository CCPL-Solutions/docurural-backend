---

description: "Lista de tareas para HU-40, restricciones de edición y eliminación según el estado del flujo"
---

# Tasks: Restricciones de edición y eliminación según el estado del flujo (HU-40)

**Input**: Documentos de diseño en `/specs/009-workflow-edit-restrictions/`

**Prerequisites**: plan.md, spec.md, research.md, data-model.md, contracts/documents-api.md, quickstart.md

**Tests**: INCLUIDAS. La constitución (Principios IV y V) exige pruebas por capa, fixtures de
`TestFixtures` y cobertura JaCoCo ≥80% líneas / ≥65% ramas.

**Organization**: tareas agrupadas por historia de usuario.

- **Endpoints**: no hay nuevos. Se modifican `PUT /documents/{id}` y `DELETE /documents/{id}`
  (con el context-path `/api`).
- **Migraciones**: ninguna.
- **Clase de producción nueva**: solo `FieldChange` (`shared/util`).
- **Clases de producción modificadas**:
  - `Document`
  - `DocumentCommandServiceImpl`
  - `UpdateDocumentMetadataRequestDto`
  - `FieldUpdater`
  - `DocumentController` (solo OpenAPI)
  - `messages.properties`

## Format: `[ID] [P?] [Story] Description`

- **[P]**: se puede ejecutar en paralelo (archivos distintos, sin dependencias pendientes)
- **[Story]**: historia a la que pertenece (US1..US4)
- Nombres de prueba: `<accion>_<contexto>_<resultado>`. Los objetos de dominio se construyen solo con los builders de `TestFixtures`.

## Path Conventions

- Producción: `src/main/java/co/edu/docurural/{document,shared}/...`
- Recursos: `src/main/resources/`
- Pruebas: `src/test/java/co/edu/docurural/{document,shared}/...`; fixtures en `src/test/java/co/edu/docurural/support/TestFixtures.java`

---

## Phase 1: Setup

**Purpose**: confirmar el punto de partida

- [X] T001 Confirmar que la línea base está en verde con `./mvnw clean verify` en la raíz. Confirmar también que existe lo siguiente (research R3, R6):
  - `DocumentApprovalEventType.METADATA_CHANGED` y `DocumentRepository.findForUpdateByIdAndStatus` (con `@Lock(PESSIMISTIC_WRITE)`).
  - `ConflictException` mapeada a 409.
  - `DocumentCommandServiceImpl.updateMetadata` y `deleteLogical`, ambos con `findByIdAndStatus`.
  - Los fixtures `documentDraft/InReview/Approved/Archived`, `documentActive`, `userAdmin`,
    `userEditor` y `updateDocumentMetadataRequest(categoryId[, sensitivityLevel])`.

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: mensajes, DTO, predicados de dominio, `FieldUpdater`/`FieldChange`, fixtures y bloqueo de fila que necesitan todas las historias

**⚠️ CRITICAL**: ninguna historia puede empezar hasta terminar esta fase

- [X] T002 [P] Añadir a `src/main/resources/messages.properties` las claves de contracts/documents-api.md, "Mensajes nuevos":
  - Junto a `validation.document.description.size`:
    - `validation.document.change-reason.size=El motivo del cambio no puede exceder {max} caracteres`
  - Junto a `document.edit.forbidden`:
    - `document.edit.locked.in-review=El documento está en revisión y no puede modificarse`
    - `document.edit.locked.approved=El documento está aprobado y no puede modificarse`
    - `document.edit.locked.archived=El documento está archivado y no puede modificarse`
    - `document.delete.not-allowed=Solo se pueden eliminar documentos en borrador o sin flujo de aprobación`
    - `document.change-reason.required=Debe indicar el motivo del cambio`
    - `document.change-reason.min=El motivo del cambio debe tener al menos {0} caracteres`
- [X] T003 [P] En `src/main/java/co/edu/docurural/document/dto/UpdateDocumentMetadataRequestDto.java`, añadir al final el componente `changeReason`, que cumple el Principio IX con una cota y el marcador de nulabilidad (research R4, data-model.md):

  ```java
  @Nullable
  @Size(max = 500, message = "{validation.document.change-reason.size}")
  @Schema(description = "Motivo del cambio. Obligatorio (mínimo 10 caracteres) si el documento está APPROVED; se ignora en DRAFT y NOT_REQUIRED", nullable = true, example = "Se corrige la fecha del acta, que se digitó mal al cargarla.")
  String changeReason
  ```

  En el Javadoc del record, mencionar HU-40.
- [X] T004 [P] En `src/main/java/co/edu/docurural/document/entity/Document.java`, añadir después de `returnToAuthor` tres predicados públicos con Javadoc que cite HU-40 (research R1, data-model.md, "reglas por estado"):
  - `boolean isMetadataLockedFor(UserRole role)`: `IN_REVIEW` y `ARCHIVED` → `true`;
    `APPROVED` → `role != UserRole.ADMIN`; `DRAFT` y `NOT_REQUIRED` → `false`. Usar un `switch`
    sobre `workflowStatus`.
  - `boolean requiresChangeReason()`: `workflowStatus == APPROVED`.
  - `boolean isDeletable()`: `workflowStatus == DRAFT || workflowStatus == NOT_REQUIRED`.

  Importar `co.edu.docurural.user.enums.UserRole`. `Document` ya depende de `User`.
- [X] T005 [P] Crear `src/main/java/co/edu/docurural/shared/util/FieldChange.java` = `public record FieldChange(String field, Object previous, Object current)`. Javadoc: "Cambio de un campo detectado por {@link FieldUpdater}: nombre, valor anterior y valor nuevo (HU-40)". Añadir `public String describe()`, que devuelve `field + ": " + previous + " → " + current` (research R5)
- [X] T006 En `src/main/java/co/edu/docurural/shared/util/FieldUpdater.java`, cambiar el estado interno a `List<FieldChange> changes`. `setIfChanged` y `setIfPresent` deben añadir `new FieldChange(fieldName, previous, newValue)`, capturando `previous = getter.get()` **antes** de llamar al setter. Mantener `changedFields()` con el mismo contrato: lista inmutable de nombres, derivada de `changes`. Añadir `public List<FieldChange> changes()`, que devuelve `List.copyOf(changes)`, y actualizar el Javadoc de la clase. `UserServiceImpl` y `CategoryServiceImpl` no deben cambiar (depende de T005; research R5)
- [X] T007 En `src/test/java/co/edu/docurural/support/TestFixtures.java`, añadir `null` como `changeReason` en los dos `updateDocumentMetadataRequest(...)` existentes. Añadir un builder nuevo `updateDocumentMetadataRequest(Long categoryId, String changeReason)`, con los mismos valores que el de un parámetro y el motivo indicado. Actualizar las 5 construcciones directas `new UpdateDocumentMetadataRequestDto(` de `src/test/java/co/edu/docurural/document/service/DocumentCommandServiceTest.java` (líneas ~239, 266, 286, 613 y 634) añadiendo `null` como último argumento. Así el proyecto vuelve a compilar (depende de T003)
- [X] T008 En `src/main/java/co/edu/docurural/document/service/DocumentCommandServiceImpl.java`, cambiar `updateMetadata` y `deleteLogical` para que carguen el documento con `documentRepository.findForUpdateByIdAndStatus(id, DocumentStatus.ACTIVE)` en lugar de `findByIdAndStatus`. Mantener el mismo `ResourceNotFoundException` con `document.not-found` y comentar el porqué: "Mismo bloqueo de fila que las transiciones del flujo: la edición o eliminación se evalúa contra el estado final (HU-40 FR-013)". En `DocumentCommandServiceTest`, sustituir los stubs y verificaciones de `findByIdAndStatus` de las pruebas de `updateMetadata` y `deleteLogical` por `findForUpdateByIdAndStatus`. Confirmar que siguen en verde (research R3)
- [X] T009 Inyectar `private final DocumentApprovalEventRepository documentApprovalEventRepository;` en `src/main/java/co/edu/docurural/document/service/DocumentCommandServiceImpl.java`, que pasa a 12 colaboradores, y declararlo como `@Mock` en `DocumentCommandServiceTest` (research R6)

**Checkpoint**: compila, `./mvnw test` en verde y el comportamiento observable no cambia todavía

---

## Phase 3: User Story 1 - Un documento en revisión o archivado no se puede modificar (Priority: P1) 🎯 MVP

**Goal**: nadie, ni siquiera el ADMIN, edita los metadatos de un documento `IN_REVIEW` o `ARCHIVED`. Responde 409 con un mensaje que nombra el estado.

**Independent Test**:

- Editar un documento En revisión y uno Archivado como EDITOR autor y como ADMIN.
- Esperar 409 con "El documento está en revisión y no puede modificarse" o "El documento está
  archivado y no puede modificarse".
- Verificar que no se llamó a `save`, `activityLogService.record` ni
  `documentApprovalEventRepository.save`.

### Tests for User Story 1

- [X] T010 [P] [US1] Crear `src/test/java/co/edu/docurural/document/entity/DocumentTest.java`, una prueba unitaria pura sin Mockito. Debe tener una prueba `@ParameterizedTest` de `isMetadataLockedFor` sobre la matriz completa de 5 estados × 3 roles: `true` en `IN_REVIEW` y `ARCHIVED` para todos, en `APPROVED` para EDITOR y READER, y `false` en el resto. Debe tener además pruebas de `requiresChangeReason` (solo `APPROVED`) y de `isDeletable` (solo `DRAFT` y `NOT_REQUIRED`). Construir los documentos con `TestFixtures.documentActive/Draft/InReview/Approved/Archived` (research R1)
- [X] T011 [P] [US1] Ampliar `src/test/java/co/edu/docurural/document/service/DocumentCommandServiceTest.java` con estas pruebas:
  - `updateMetadata_throwsConflictInReview_whenAuthorEditorEdits` y
    `updateMetadata_throwsConflictInReview_whenAdminEdits`: `documentInReview`, mensaje
    `document.edit.locked.in-review`.
  - `updateMetadata_throwsConflictArchived_whenAdminEdits` y
    `updateMetadata_throwsConflictArchived_whenAuthorEditorEdits`: `documentArchived`, mensaje
    `document.edit.locked.archived`.
  - `updateMetadata_throwsForbidden_whenForeignEditorEditsInReview`: EDITOR no autor sobre
    `documentInReview`; espera `BusinessRuleException(FORBIDDEN)` `document.edit.forbidden`, no
    409, porque el permiso se evalúa antes que el estado.
  - `updateMetadata_throwsConflict_beforeSensitivityRules_whenInReview`: un nivel inválido sobre
    un documento en revisión da 409 y no el error de sensibilidad.

  En los rechazos, verificar `never()` sobre `documentRepository.save`,
  `activityLogService.record` y `documentApprovalEventRepository.save`, y que el título del
  documento no cambió (spec US1, FR-003, FR-004, FR-012)
- [X] T012 [P] [US1] Ampliar `src/test/java/co/edu/docurural/document/controller/DocumentControllerWebMvcTest.java` con `updateMetadata_returns409_whenServiceThrowsConflict`. El servicio simulado lanza `new ConflictException("El documento está en revisión y no puede modificarse")` y se espera status 409 con ese mensaje en `$.message` (contracts/documents-api.md)

### Implementation for User Story 1

- [X] T013 [US1] En `src/main/java/co/edu/docurural/document/service/DocumentCommandServiceImpl.java`, en `updateMetadata`, justo después del bloque de la regla de HU-13 (`canEditAny`/`canEditOwn`) y antes de `sensitivityPolicy`, añadir:

  ```java
  if (document.isMetadataLockedFor(actor.getRole())) {
      throw new ConflictException(messageResolver.get(lockedMessageKey(document.getWorkflowStatus())));
  }
  ```

  Añadir también el helper privado estático `lockedMessageKey(DocumentWorkflowStatus status)`, con un `switch`:
  - `IN_REVIEW` → `"document.edit.locked.in-review"`
  - `APPROVED` → `"document.edit.locked.approved"`
  - `ARCHIVED` → `"document.edit.locked.archived"`
  - `default` → `throw new IllegalStateException("Estado sin bloqueo: " + status)`

  Importar `ConflictException` (depende de T004, T008; research R1, R2)

**Checkpoint**: T010–T012 en verde; los documentos En revisión y Archivados ya no se editan

---

## Phase 4: User Story 2 - Solo se eliminan borradores y documentos sin flujo (Priority: P1)

**Goal**: `DELETE` responde 409 "Solo se pueden eliminar documentos en borrador o sin flujo de aprobación" en `IN_REVIEW`, `APPROVED` y `ARCHIVED`. En `DRAFT` y `NOT_REQUIRED` se comporta igual que en HU-14.

**Independent Test**: como ADMIN, eliminar un Borrador y un Sin flujo (200 y `DELETE_DOC`) e intentar eliminar uno En revisión, uno Aprobado y uno Archivado (409, el documento sigue `ACTIVE` y sin `DELETE_DOC`).

### Tests for User Story 2

- [X] T014 [P] [US2] Ampliar `src/test/java/co/edu/docurural/document/service/DocumentCommandServiceTest.java` con estas pruebas (spec US2, FR-011):
  - `deleteLogical_throwsConflict_whenDocumentIsNotDeletable`: `@ParameterizedTest` con
    `EnumSource` `IN_REVIEW`, `APPROVED` y `ARCHIVED`. Se espera `ConflictException` con
    `document.delete.not-allowed`, `document.getStatus()` sigue `ACTIVE`, y `never()` sobre
    `save` y `activityLogService.record`.
  - `deleteLogical_marksAsDeleted_whenDocumentIsNotRequired`: usa la prueba existente
    `deleteLogical_marksDocumentAsDeletedAndLogs_whenDocumentIsActive`, que ya cubre
    `NOT_REQUIRED`; confirmar que sigue en verde.
  - `deleteLogical_keepsWorkflowStatus_whenDocumentIsDraft`: prueba existente; confirmar que
    sigue en verde.
- [X] T015 [P] [US2] Ampliar `src/test/java/co/edu/docurural/document/controller/DocumentControllerWebMvcTest.java` con `deleteLogical_returns409_whenServiceThrowsConflict`, que espera 409 y el mensaje en `$.message`

### Implementation for User Story 2

- [X] T016 [US2] En `src/main/java/co/edu/docurural/document/service/DocumentCommandServiceImpl.java`, en `deleteLogical`, después de localizar el documento y antes de `markAsDeleted()`, añadir `if (!document.isDeletable()) { throw new ConflictException(messageResolver.get("document.delete.not-allowed")); }` con el comentario "Los documentos oficiales del trámite no se eliminan sin valoración documental (HU-40, D-10)" (depende de T004, T008; research R7)

**Checkpoint**: T014 y T015 en verde

---

## Phase 5: User Story 3 - El ADMIN corrige un documento aprobado y deja constancia del motivo (Priority: P1)

**Goal**: solo el ADMIN edita metadatos de un documento `APPROVED`, con motivo obligatorio (mínimo 10 caracteres sin espacios externos y máximo 500). Cada edición deja `EDIT_DOC` con el detalle `motivo: …; campos: campo: anterior → nuevo` y un evento `METADATA_CHANGED`, sin cambiar el estado, el archivo ni el hash.

**Independent Test**:

- Como ADMIN, editar un Aprobado sin motivo (400), con 9 caracteres (400) y con un motivo
  válido (200).
- Verificar el detalle de `EDIT_DOC` y el evento capturado.
- Como EDITOR autor, esperar 409 "aprobado".
- Repetir sin cambios: sin bitácora ni evento.

### Tests for User Story 3

- [X] T017 [P] [US3] Crear `src/test/java/co/edu/docurural/shared/util/FieldUpdaterTest.java`, una prueba unitaria pura (research R5), con estas pruebas:
  - `changes_recordsPreviousAndCurrent_whenValueChanges`.
  - `changes_isEmpty_whenValueUnchanged`.
  - `setIfPresent_ignoresNull_andRecordsNothing`.
  - `changedFields_returnsNamesInOrder_whenSeveralChange`: mismo contrato que antes.
  - `describe_formatsFieldPreviousArrowCurrent`: `FieldChange("title", "A", "B").describe()`
    debe dar `"title: A → B"`.

  Como objetivo, usar un `Document` de `TestFixtures.documentActive(...)` con sus
  getters/setters.
- [X] T018 [P] [US3] Ampliar `src/test/java/co/edu/docurural/document/service/DocumentCommandServiceTest.java`. Usar `documentApproved`, `userAdmin` y `updateDocumentMetadataRequest(categoryId, changeReason)` (spec US3, FR-005 a FR-010):
  - `updateMetadata_updatesApprovedAndRecordsEvent_whenAdminGivesValidReason`, con
    `"  Se corrige la fecha del acta digitada mal  "`:
    - `workflowStatus` sigue `APPROVED`, y `filePath`, `fileHash` y `cycleNumber` no cambian.
    - Con un `ArgumentCaptor<DocumentApprovalEvent>`: `eventType = METADATA_CHANGED`,
      `cycleNumber` igual al del documento, `userId = ADMIN`, `comment` sin espacios externos y
      `fileHashAtEvent = null`.
    - Con un `ArgumentCaptor<String>` del detalle de `EDIT_DOC`: empieza por
      `"motivo: Se corrige la fecha del acta digitada mal; campos: "` y contiene
      `"title: Acta Consejo Directivo Marzo 2026 → Acta Consejo Directivo Marzo 2026 - Revisado"`.
  - `updateMetadata_throwsBadRequest_whenApprovedAndReasonMissing`: `null`, `""` y `"   "` dan
    `BusinessRuleException(INVALID_ARGUMENT)` con `document.change-reason.required`.
  - `updateMetadata_throwsBadRequest_whenApprovedAndReasonTooShort`: `"  corto    "` da
    `document.change-reason.min`.
  - `updateMetadata_throwsConflictApproved_whenAuthorEditorEdits`: con un motivo válido o sin
    él, da 409 `document.edit.locked.approved` y no el error de motivo.
  - `updateMetadata_returnsNoChanges_whenApprovedReasonValidAndNothingChanged`: no se llama a
    `save`, `record` ni `documentApprovalEventRepository.save`.
  - `updateMetadata_includesCategoryAndSensitivityTransitions_whenApprovedAndBothChange`: el
    detalle contiene `categoryId: <anterior> → <nuevo>` y `sensitivityLevel: INTERNAL → RESTRICTED`.
  - `updateMetadata_recordsOneEventPerCorrection_whenApprovedEditedTwice`: dos ediciones
    consecutivas con cambios distintos sobre el mismo `documentApproved` producen dos llamadas a
    `documentApprovalEventRepository.save`, ambas `METADATA_CHANGED` con el mismo `cycleNumber` y
    su propio motivo, y dos `EDIT_DOC` (Edge Case "Varias correcciones sucesivas").
  - `updateMetadata_propagatesFailure_whenApprovalEventSaveFails`:
    `documentApprovalEventRepository.save` lanza `new DataIntegrityViolationException("fallo")`, y
    se espera que `updateMetadata` la propague sin capturarla, para que `@Transactional` revierta
    la edición, y que no se llame a `activityLogService.record` (FR-008: el cambio y el evento se
    confirman juntos o no se confirma ninguno). Para que la bitácora no quede registrada si falla
    el evento, el evento MUST insertarse **antes** de `activityLogService.record`, cuya
    transacción REQUIRES_NEW confirmaría por su cuenta.

  En los rechazos, verificar `never()` sobre los tres efectos.
- [X] T019 [P] [US3] Ampliar `src/test/java/co/edu/docurural/document/controller/DocumentControllerWebMvcTest.java` con estas pruebas (contracts/documents-api.md):
  - `updateMetadata_returns400_whenChangeReasonExceeds500`: el cuerpo lleva `changeReason` de 501
    caracteres. Se espera 400 con
    `$.fieldErrors.changeReason = "El motivo del cambio no puede exceder 500 caracteres"` y que no
    se invoque el servicio.
  - `updateMetadata_passesChangeReasonToService_whenPresent`: con un `ArgumentCaptor`, comprobar
    que el DTO recibido contiene el motivo.

### Implementation for User Story 3

- [X] T020 [US3] En `src/main/java/co/edu/docurural/document/service/DocumentCommandServiceImpl.java`, cambiar `applyMetadataUpdates` para que devuelva `List<FieldChange>` (research R5):
  - Los campos de `FieldUpdater` se toman con `.changes()`.
  - La categoría se registra como `new FieldChange("categoryId", previousCategoryId, category.getId())`.
  - La sensibilidad se registra como `new FieldChange("sensitivityLevel", previousLevel, request.sensitivityLevel())`.
  - En la rama no aprobada, conservar **exactamente** el detalle actual
    `"Campos modificados: " + nombres`, donde la sensibilidad sigue apareciendo como
    `"sensitivityLevel: X → Y"` y los demás campos solo por nombre. Para ello, añadir el helper
    privado `legacyFieldNames(List<FieldChange>)`, que usa `describe()` solo para
    `sensitivityLevel`.
  - Las pruebas existentes de detalle (`updateMetadata_changesSensitivityLevel_appendsTransitionToActivityDetail`
    y otras) deben seguir en verde sin cambios.
- [X] T021 [US3] En `src/main/java/co/edu/docurural/document/service/DocumentCommandServiceImpl.java`, en `updateMetadata` (depende de T009, T013 y T020; research R2, R4, R5, R6):
  1. Validar el motivo justo después del bloqueo por estado de T013 y antes de `sensitivityPolicy`.
     Para ello, añadir el helper privado `String requireChangeReason(String raw)`:
     - si `raw` es `null` o en blanco, lanzar `BusinessRuleException(INVALID_ARGUMENT, messageResolver.get("document.change-reason.required"))`;
     - si `raw.strip().length() < MIN_CHANGE_REASON_LENGTH`, lanzar `BusinessRuleException(INVALID_ARGUMENT, messageResolver.get("document.change-reason.min", MIN_CHANGE_REASON_LENGTH))`;
     - en otro caso, retornar `raw.strip()`.
     
     `MIN_CHANGE_REASON_LENGTH = 10` es una constante privada.
  2. Invocar el helper solo si `document.requiresChangeReason()`. Usar una variable local
     `changeReason` que queda `null` en los demás estados; ahí el motivo se ignora (FR-014).
  3. Tras `documentRepository.save(document)` y **antes** de `activityLogService.record`, si `document.requiresChangeReason()`:
     - insertar con `documentApprovalEventRepository.save(...)` un `DocumentApprovalEvent.builder()`
       con `documentId`, `cycleNumber = document.getCycleNumber()`,
       `eventType(DocumentApprovalEventType.METADATA_CHANGED)`, `userId(actorId)` y
       `comment(changeReason)`;
     - usar como detalle `"motivo: " + changeReason + "; campos: " + changes.stream().map(FieldChange::describe).collect(joining(", "))`.
  4. En los demás estados, usar el detalle actual.
  5. `log.info` registra `documentId`, `modifiedFields` y `requestedBy`, pero **no** el motivo
     (Principio IX).
  6. No tocar `filePath`, `fileHash`, `workflowStatus` ni `cycleNumber`.

**Checkpoint**: T017–T019 en verde; la corrección de un Aprobado queda registrada en la bitácora y en el historial

---

## Phase 6: User Story 4 - Los borradores y los documentos sin flujo se editan como hasta ahora (Priority: P2)

**Goal**: cero regresiones en HU-13 y HU-14 para `DRAFT` y `NOT_REQUIRED`. El motivo enviado se ignora.

**Independent Test**: suite existente de `updateMetadata` y `deleteLogical` en verde sin cambios de expectativa, más las pruebas nuevas de motivo ignorado.

### Tests for User Story 4

- [X] T022 [P] [US4] Ampliar `src/test/java/co/edu/docurural/document/service/DocumentCommandServiceTest.java` (spec US4, FR-002, FR-014, FR-015):
  - `updateMetadata_updatesDraft_whenAuthorEditorAndNoReason`: `documentDraft` editado por su
    autor EDITOR → 200, sigue `DRAFT` y no se llama a `documentApprovalEventRepository.save`.
  - `updateMetadata_ignoresReason_whenDraftOrNotRequired`: `@ParameterizedTest` con `DRAFT` y
    `NOT_REQUIRED` y motivo `"x"` (corto, que no debe validarse) → 200. El detalle de `EDIT_DOC`
    empieza por `"Campos modificados: "` y no contiene `"motivo"`, y no hay evento.
  - `updateMetadata_throwsForbidden_whenForeignEditorEditsDraft` → `document.edit.forbidden`.

### Implementation for User Story 4

- [X] T023 [US4] Sin código nuevo previsto: ejecutar la suite completa de `DocumentCommandServiceTest` y `DocumentControllerWebMvcTest`. Si alguna prueba previa de HU-13/HU-14 falla, corregir la implementación de T013, T016, T020 o T021, **no** la expectativa de la prueba (SC-005)

**Checkpoint**: todas las historias en verde

---

## Phase 7: Polish & Cross-Cutting Concerns

- [X] T024 [P] Actualizar la documentación OpenAPI de `src/main/java/co/edu/docurural/document/controller/DocumentController.java`:
  - **`PUT /{id}`**: añadir `@ApiResponse(responseCode = "409", description = "El documento está en revisión, aprobado (no ADMIN) o archivado y no puede modificarse")`. Ampliar la descripción del 400 con "o motivo del cambio ausente/inválido en un documento aprobado".
  - **`DELETE /{id}`**: añadir `@ApiResponse(responseCode = "409", description = "Solo se pueden eliminar documentos en borrador o sin flujo de aprobación")`.
  - Usar `schema = @Schema(implementation = ApiErrorResponseDto.class)` en ambas respuestas.
  - Mencionar HU-40 en las descripciones de las operaciones.
- [X] T025 [P] Añadir bajo `## [Unreleased]` de `CHANGELOG.md`, en las secciones existentes:
  - **Added**:
    - "Añadido motivo del cambio obligatorio y registro de valores anterior → nuevo al editar metadatos de un documento aprobado (HU-40)".
    - "Añadido evento METADATA_CHANGED en el historial del flujo (HU-40)".
  - **Changed**:
    - "Bloqueada la edición de metadatos de documentos en revisión o archivados, y la de aprobados para usuarios que no son ADMIN (HU-40)".
    - "Restringida la eliminación lógica a documentos en borrador o sin flujo de aprobación (HU-40)".
- [X] T026 [P] Actualizar `CLAUDE.md`:
  - **Tabla CQRS**: en la fila de `DocumentCommandService`, indicar que `updateMetadata` y
    `deleteLogical` aplican las reglas por estado de `Document` (`isMetadataLockedFor`,
    `requiresChangeReason`, `isDeletable`) y bloquean la fila con `findForUpdateByIdAndStatus`.
  - **Párrafo nuevo**: las restricciones por estado viven solo en esos predicados de `Document`
    y no se deben duplicar; `METADATA_CHANGED` se inserta en la misma transacción que la edición.
  - **Lista de fixtures**: añadir `updateDocumentMetadataRequest(categoryId, changeReason)`.
- [X] T027 [P] Alinear la documentación:
  - `docs/api-rest.md`:
    - `changeReason` en `PUT /api/documents/{id}`;
    - los nuevos 400 y 409;
    - el 409 de `DELETE`.
  - `docs/seguridad.md`: matriz de edición y eliminación por estado (sección 5 del documento de HU).
  - `docs/modelo-datos.md`:
    - uso de `METADATA_CHANGED`;
    - formato del detalle de `EDIT_DOC` para documentos aprobados.
- [X] T028 Ejecutar `./mvnw clean verify` en la raíz y confirmar que está en verde, con JaCoCo ≥80% de líneas y ≥65% de ramas, sin exclusiones nuevas en `pom.xml`. Si baja la cobertura de ramas de `DocumentCommandServiceImpl` o `FieldUpdater`, completar las pruebas de T011, T014, T017, T018 y T022 en lugar de añadir exclusiones
- [X] T029 Ejecutar el quickstart (pasos 1–6) contra `./mvnw spring-boot:run` con el perfil local y anotar las desviaciones en la descripción del PR. Incluir en el PR:
  - La nota de Complexity Tracking: `DocumentCommandServiceImpl` pasa a 12 colaboradores.
  - Que el caso `ARCHIVED` solo se valida con pruebas unitarias hasta HU-39.
  - Que con esta historia se completa la unidad de entrega 1.2.0 del backend.

---

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (Phase 1)**: sin dependencias
- **Foundational (Phase 2)**: depende de Setup y BLOQUEA todas las historias
- **US1 (Phase 3)**: depende de la Phase 2
- **US2 (Phase 4)**: depende de la Phase 2. Es lógicamente independiente de US1, porque toca
  otro método (`deleteLogical`), pero comparte archivos con ella: `DocumentCommandServiceImpl.java`
  y `DocumentCommandServiceTest.java`. Por eso se ejecuta después de US1, no a la vez
- **US3 (Phase 5)**: depende de US1 (T013). El bloqueo por estado decide que el EDITOR autor de
  un Aprobado reciba 409, y la validación del motivo va justo después de ese bloqueo
- **US4 (Phase 6)**: depende de US1 y US3, porque verifica que no rompieron HU-13
- **Polish (Phase 7)**: después de todas las historias

### Within Each User Story

- Primero las pruebas (deben fallar), luego la implementación
- Dominio/utilidades → servicio → controlador (solo OpenAPI)

### Parallel Opportunities

- Phase 2:
  - T002, T003, T004 y T005 van en paralelo.
  - T006 va después de T005.
  - T007 va después de T003.
  - T008 y T009 tocan el mismo servicio: van en secuencia, en cualquier momento de la fase.
- US1: T010, T011 y T012 van en paralelo; luego T013.
- US2: no va en paralelo con US1, porque T013/T016 y T011/T014 editan los mismos archivos. Dentro
  de US2, T014 y T015 van en paralelo (archivos distintos); luego T016.
- Entre historias, las tareas marcadas [P] solo son paralelas dentro de su propia fase: T011,
  T014, T018 y T022 comparten `DocumentCommandServiceTest.java`, y T013, T016, T020 y T021
  comparten `DocumentCommandServiceImpl.java`.
- US3: T017, T018 y T019 van en paralelo; luego T020 y después T021.
- Polish: T024, T025, T026 y T027 van en paralelo.

---

## Parallel Example: User Story 1

```text
Task: "T010 Crear DocumentTest con la matriz estado × rol de isMetadataLockedFor, requiresChangeReason e isDeletable"
Task: "T011 Ampliar DocumentCommandServiceTest con los 409 de En revisión y Archivado y el orden permiso → estado"
Task: "T012 Ampliar DocumentControllerWebMvcTest con el 409 de PUT"
```

## Parallel Example: User Story 3

```text
Task: "T017 Crear FieldUpdaterTest (changes, describe, contrato de changedFields)"
Task: "T018 Ampliar DocumentCommandServiceTest con la corrección de un Aprobado, el motivo y el evento METADATA_CHANGED"
Task: "T019 Ampliar DocumentControllerWebMvcTest con changeReason > 500"
```

---

## Implementation Strategy

### MVP First (User Stories 1–3)

1. Phase 1 y Phase 2.
2. Phases 3, 4 y 5: bloqueos de edición en revisión y archivado, eliminación restringida y
   corrección de Aprobados con motivo.
3. **STOP y VALIDAR**: quickstart, pasos 1–4 y 6.

US1 sola no debe integrarse:

- Sin US3, un documento Aprobado seguiría siendo editable por el EDITOR autor y sin motivo.
- Sin US2, un documento oficial seguiría pudiéndose eliminar.

Las tres P1 juntas forman HU-40, y HU-40 cierra la unidad de entrega 1.2.0 (sección 9.3 del
documento de HU).

### Incremental Delivery

1. + US4 (regresión de HU-13/HU-14 y motivo ignorado fuera de Aprobado) → quickstart paso 5.
2. Polish y `verify`.

---

## Notes

- No restringir `raiseSensitivityForCategory` por estado (research R8).
- El reemplazo de archivo y su 409 (HU-40 criterio 7, parte del archivo) corresponden a HU-34.
- Mostrar el evento `METADATA_CHANGED` en la ficha corresponde a HU-41.
- La etiqueta "Bloqueado" y el ocultamiento de acciones (criterio 9) son del cliente web.
- El motivo del cambio no se escribe en `log.*`. Sí va en el `detail` de la bitácora, como exige
  HU-40 criterio 6.
