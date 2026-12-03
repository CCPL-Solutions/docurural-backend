---

description: "Lista de tareas para HU-38, devolución de documento con observaciones"
---

# Tasks: Devolución de documento con observaciones (HU-38)

**Input**: Documentos de diseño en `/specs/007-return-document/`

**Prerequisites**: plan.md, spec.md, research.md, data-model.md, contracts/documents-api.md, quickstart.md

**Tests**: INCLUIDAS. La constitución (Principios IV y V) exige pruebas por capa, fixtures de `TestFixtures` y cobertura JaCoCo ≥80% líneas / ≥65% ramas.

**Organization**: tareas agrupadas por historia de usuario. Todo el código vive en el módulo `document` (`src/main/java/co/edu/docurural/document/`), más `ActivityAction` en `activitylog`. Clases de producción nuevas: `ReturnDocumentRequestDto`, `ReturnDocumentResponseDto`, `ReturnObservations` y `ReturnObservationsValidator`. Endpoint nuevo: `POST /documents/{id}/return` (con el context-path `/api`). **Sin migraciones.**

## Format: `[ID] [P?] [Story] Description`

- **[P]**: se puede ejecutar en paralelo (archivos distintos, sin dependencias pendientes)
- **[Story]**: historia a la que pertenece (US1..US4)
- Nombres de prueba: `<accion>_<contexto>_<resultado>`. Los objetos de dominio se construyen solo con los builders de `TestFixtures`.

## Path Conventions

- Producción: `src/main/java/co/edu/docurural/{document,activitylog}/...`
- Recursos: `src/main/resources/`
- Pruebas: `src/test/java/co/edu/docurural/document/...`; fixtures en `src/test/java/co/edu/docurural/support/TestFixtures.java`

---

## Phase 1: Setup

**Purpose**: confirmar el punto de partida

- [X] T001 Confirmar que la línea base está en verde con `./mvnw clean verify` en la raíz. Confirmar también que existen `DocumentApprovalEventType.RETURNED`, `Document.approve(String)`, `DocumentWorkflowServiceImpl.approve` con el helper privado `assertCanApprove` y sus 7 colaboradores, la clave `document.workflow.already-processed` y los fixtures `documentInReviewInCycle`, `viewerApprover`, `viewerAdminApprover` (research R1–R3)

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: acción de bitácora, mensajes, regla de dominio, DTO, validador, mapper, interfaz, fixtures y refactor del servicio que todas las historias necesitan

**⚠️ CRITICAL**: ninguna historia puede empezar hasta terminar esta fase

- [X] T002 [P] Añadir `RETURN_DOC` al final de `src/main/java/co/edu/docurural/activitylog/enums/ActivityAction.java`, después de `APPROVE_DOC`. No necesita migración: `activity_log.action` es `VARCHAR(50)` sin CHECK (research R8)
- [X] T003 [P] Añadir a `src/main/resources/messages.properties`. Junto a `validation.document.approve.comment.size`: `validation.document.return.comment.required=Debe indicar el motivo de la devolución`, `validation.document.return.comment.min=Las observaciones deben tener al menos {min} caracteres` y `validation.document.return.comment.max=Las observaciones no pueden exceder {max} caracteres`. Junto a `document.approved.success`: `document.returned.success=Documento devuelto al autor con sus observaciones` (data-model.md, "Mensajes nuevos")
- [X] T004 [P] En `src/main/java/co/edu/docurural/document/entity/Document.java`, añadir `public void returnToAuthor(String alreadyProcessedMessage)` justo después de `approve`. Si `this.workflowStatus != DocumentWorkflowStatus.IN_REVIEW` lanza `new ConflictException(alreadyProcessedMessage)`; si no, asigna `this.workflowStatus = DocumentWorkflowStatus.DRAFT`. **No toca `cycleNumber`**: el siguiente `submitForReview` lo incrementa. Javadoc: "IN_REVIEW → DRAFT (devolución con observaciones, HU-38). No cambia el ciclo: lo abre el siguiente envío. Acceso, permiso y autoría los valida el servicio" (research R4)
- [X] T005 [P] Crear `src/main/java/co/edu/docurural/document/dto/validation/ReturnObservations.java`: `@Target({ElementType.FIELD, ElementType.RECORD_COMPONENT, ElementType.PARAMETER}) @Retention(RUNTIME) @Constraint(validatedBy = ReturnObservationsValidator.class)`, con `String message() default "{validation.document.return.comment.required}"`, `Class<?>[] groups() default {}`, `Class<? extends Payload>[] payload() default {}`, `int min() default 10` e `int max() default 1000`. Los atributos `min` y `max` permiten interpolar `{min}`/`{max}` en los mensajes. Javadoc: "Observaciones obligatorias de una devolución (HU-38): entre min y max caracteres, medidos sin espacios al inicio y al final. Reporta una única violación" (research R5)
- [X] T006 Crear `src/main/java/co/edu/docurural/document/dto/validation/ReturnObservationsValidator.java` que implemente `ConstraintValidator<ReturnObservations, String>` y guarde `min`/`max` en `initialize`. En `isValid(String value, ConstraintValidatorContext context)`: `String trimmed = value == null ? "" : value.strip();`. Si está vacío → violación `"{validation.document.return.comment.required}"`. Si `trimmed.length() < min` → `"{validation.document.return.comment.min}"`. Si `trimmed.length() > max` → `"{validation.document.return.comment.max}"`. En otro caso `true`. Cada violación se emite con `context.disableDefaultConstraintViolation(); context.buildConstraintViolationWithTemplate(template).addConstraintViolation(); return false;` (una sola por valor) (depende de T005)
- [X] T007 [P] Crear `src/main/java/co/edu/docurural/document/dto/ReturnDocumentRequestDto.java` = `public record ReturnDocumentRequestDto(@ReturnObservations @Schema(description = "Observaciones obligatorias para el autor: mínimo 10 y máximo 1000 caracteres, sin contar espacios al inicio y al final.", requiredMode = Schema.RequiredMode.REQUIRED, example = "Falta la firma del rector en la página 2 y la fecha del acta no coincide.") String comment)`. Javadoc: "Request body obligatorio de `POST /api/documents/{id}/return` (HU-38)". En el record, `@Schema(description = "Solicitud de devolución de un documento con observaciones.")` (depende de T005)
- [X] T008 [P] Crear `src/main/java/co/edu/docurural/document/dto/ReturnDocumentResponseDto.java` = `public record ReturnDocumentResponseDto(Long id, String workflowStatus, int cycleNumber, Long returnedBy, LocalDateTime returnedAt, String comment, String message)`, con un `@Schema` por componente. `workflowStatus`: `example = "DRAFT"`. `cycleNumber`: "Ciclo de revisión que se cerró con la devolución". `returnedBy`: "Id del usuario que devolvió el documento". `returnedAt`: "Fecha y hora de la devolución". `comment`: "Observaciones registradas". `message`: `example = "Documento devuelto al autor con sus observaciones"`. En el record, `@Schema(description = "Resultado de la devolución de un documento al autor.")` (research R6, contracts/documents-api.md)
- [X] T009 Añadir a `src/main/java/co/edu/docurural/document/mapper/DocumentMapper.java`, después de `toApproveResponse`, el método `public abstract ReturnDocumentResponseDto toReturnResponse(Document document, DocumentApprovalEvent event, String message)`. Mapeos: `id` ← `document.id`; `workflowStatus` ← expresión `document.getWorkflowStatus() != null ? document.getWorkflowStatus().name() : null`; `cycleNumber` ← `event.cycleNumber`; `returnedBy` ← `event.userId`; `returnedAt` ← `event.createdAt`; `comment` ← `event.comment`; `message` ← `message` (depende de T008)
- [X] T010 En `src/main/java/co/edu/docurural/document/service/DocumentWorkflowService.java`, añadir `ReturnDocumentResponseDto returnToAuthor(Long id, ReturnDocumentRequestDto request, AuditContext audit);` y cambiar el Javadoc de la interfaz a "HU-39 añadirá archive". Javadoc del método: "Devuelve al autor un documento En revisión (HU-38): IN_REVIEW → DRAFT y registra el evento RETURNED con el ciclo vigente y las observaciones (ya validadas en el controlador). Valida en este orden: documento activo (404), acceso según sensibilidad y estado del flujo (403 + ACCESS_DENIED), permiso de aprobar vigente (403), autoría (403) y estado IN_REVIEW (409)" (depende de T007, T008)
- [X] T011 Refactor sin cambio de comportamiento en `src/main/java/co/edu/docurural/document/service/DocumentWorkflowServiceImpl.java`. (a) Renombrar `assertCanApprove` a `assertCanResolveReview` y adaptar su Javadoc: "Aprobar y devolver exigen lo mismo (HU-38 criterio 6): aprobador activo, leído de la base en cada solicitud, y distinto del autor (D-03)…". (b) Extraer `private static DocumentApprovalEvent.DocumentApprovalEventBuilder newEvent(Document document, DocumentApprovalEventType type, Long actorId)`, que devuelve el builder con `documentId`, `cycleNumber = document.getCycleNumber()`, `eventType` y `userId`, y usarlo en `submitForReview` y `approve` (research R7). Ajustar el tipo del builder si Lombok lo nombra distinto. Las pruebas existentes de `DocumentWorkflowServiceTest` deben seguir en verde
- [X] T012 [P] En `src/test/java/co/edu/docurural/support/TestFixtures.java`, añadir `returnDocumentRequest(String comment)` = `new ReturnDocumentRequestDto(comment)` junto a `approveDocumentRequest` (depende de T007)

**Checkpoint**: dominio, DTO, validador, mapper, interfaz, fixtures y servicio refactorizado listos

---

## Phase 3: User Story 1 - El aprobador devuelve al autor un documento que no cumple (Priority: P1) 🎯 MVP

**Goal**: un aprobador activo, distinto del autor, devuelve un documento En revisión con observaciones válidas. El documento queda en Borrador en el mismo ciclo, con un evento RETURNED y una entrada RETURN_DOC, y el autor puede reenviarlo (ciclo + 1).

**Independent Test**: quickstart, escenarios 1, 2 y 4: casos `returnToAuthor_*` de `DocumentWorkflowServiceTest`, `DocumentMapperTest` y `DocumentControllerWebMvcTest` en verde.

### Tests for User Story 1 ⚠️

> Escribirlas primero: deben fallar o no compilar antes de la implementación

- [X] T013 [P] [US1] Ampliar `src/test/java/co/edu/docurural/document/service/DocumentWorkflowServiceTest.java` con la constante `OBSERVATIONS = "Falta la firma del rector en la página 2."`. Montaje: documento `documentInReviewInCycle(DOCUMENT_ID, category, userEditor(AUTHOR_ID), 1)`; `findForUpdateByIdAndStatus` lo devuelve; `documentViewerResolver.current()` → `viewerApprover(APPROVER_ID)`; `eventRepository.save` devuelve su argumento con `createdAt` asignado. Casos:
  - `returnToAuthor_movesToDraft_whenApproverIsNotAuthor`: estado `DRAFT` y `documentRepository.save` invocado.
  - `returnToAuthor_keepsCycleNumber_whenReturning`: sigue en 1.
  - `returnToAuthor_recordsReturnedEvent_withCycleAndObservations`: `ArgumentCaptor<DocumentApprovalEvent>` con `documentId`, `cycleNumber = 1`, `eventType = RETURNED`, `userId = APPROVER_ID`, `comment = OBSERVATIONS` y `fileHashAtEvent = null`.
  - `returnToAuthor_trimsObservations_whenSurroundedBySpaces`: `"  " + OBSERVATIONS + "  "` se guarda como `OBSERVATIONS`.
  - `returnToAuthor_logsReturnDoc_withCycleDetail`: `activityLogService.record(ActivityAction.RETURN_DOC, APPROVER_AUDIT, DOCUMENT_ID, "cycle_number: 1")`.
  - `returnToAuthor_returnsResponse_withReturnerDateAndMessage`: `returnedBy = APPROVER_ID`, `returnedAt` = `createdAt` del evento, `comment` y `message` de `document.returned.success`.
  - `returnToAuthor_allowsResubmission_inNextCycle`: tras devolver, `document.submitForReview(...)` sobre la misma entidad deja `IN_REVIEW` y `cycleNumber = 2`; o bien llamar a `service.submitForReview` con `viewerEditor(AUTHOR_ID)` y `AUDIT`.
  - `returnToAuthor_throwsIllegalArgument_whenAuditIsNull`.
- [X] T014 [P] [US1] Ampliar `src/test/java/co/edu/docurural/document/mapper/DocumentMapperTest.java` con `toReturnResponse_mapsAllFields` (`workflowStatus = "DRAFT"`, `cycleNumber` del evento, `returnedBy`, `returnedAt`, `comment` y `message`)
- [X] T015 [P] [US1] Ampliar `src/test/java/co/edu/docurural/document/controller/DocumentControllerWebMvcTest.java` con `return_returns200_withResponseBody`: `POST /documents/48/return` con `{"comment":"Falta la firma del rector en la página 2."}` y `contentType(APPLICATION_JSON)`; comprobar con `jsonPath` `workflowStatus`, `cycleNumber`, `returnedBy`, `returnedAt`, `comment` y `message`; verificar que el servicio recibe `returnToAuthor(eq(48L), any(ReturnDocumentRequestDto.class), any())`

### Implementation for User Story 1

- [X] T016 [US1] En `src/main/java/co/edu/docurural/document/service/DocumentWorkflowServiceImpl.java`, implementar `returnToAuthor(Long id, ReturnDocumentRequestDto request, AuditContext audit)` con `@Transactional`, siguiendo la firma del plan:
  1. `Long actorId = requireActorUserId(audit)` y `Document document = findActiveForUpdate(id)`.
  2. `documentAccessValidator.validateAccess(document, audit)` y `assertCanResolveReview(document)`.
  3. `document.returnToAuthor(messageResolver.get("document.workflow.already-processed"))` y `documentRepository.save(document)`.
  4. `DocumentApprovalEvent event = documentApprovalEventRepository.save(newEvent(document, DocumentApprovalEventType.RETURNED, actorId).comment(request.comment().strip()).build())`.
  5. `activityLogService.record(ActivityAction.RETURN_DOC, audit, document.getId(), "cycle_number: " + document.getCycleNumber())`.
  6. `log.info("Documento devuelto al autor: documentId={} cycleNumber={} returnedBy={}", ...)`, **sin las observaciones**.
  7. `return documentMapper.toReturnResponse(document, event, messageResolver.get("document.returned.success"))`.

  (depende de T004, T009, T010, T011)
- [X] T017 [US1] En `src/main/java/co/edu/docurural/document/controller/DocumentController.java`, añadir después de `approve` el endpoint `@PreAuthorize("hasAnyRole('ADMIN', 'EDITOR')") @PostMapping("/{id}/return") public ResponseEntity<ReturnDocumentResponseDto> returnToAuthor(@PathVariable Long id, @Valid @RequestBody ReturnDocumentRequestDto request, HttpServletRequest httpRequest)`. El cuerpo es **obligatorio**: no usar `required = false`. Incluir `log.debug("POST /documents/{}/return", id)` y la llamada a `documentWorkflowService.returnToAuthor(id, request, auditContextResolver.resolve(httpRequest))`. Documentar con `@Operation(summary = "Devolver documento con observaciones", description = "HU-38 — …")` y `@ApiResponses` para 200, 400 (sin cuerpo / observaciones ausentes, < 10 o > 1000), 401, 403 (READER / sin acceso / sin permiso / autor), 404 y 409, con los textos de contracts/documents-api.md (depende de T016)

**Checkpoint**: US1 devuelve documentos y registra las observaciones

---

## Phase 4: User Story 2 - Las observaciones son obligatorias y útiles (Priority: P1)

**Goal**: rechazar con 400 las observaciones ausentes, en blanco, de menos de 10 o de más de 1000 caracteres (medidos sin espacios externos), con el mensaje exacto de la HU y sin tocar el documento.

**Independent Test**: quickstart, escenario 5: `ReturnObservationsValidatorTest` y casos 400 de `DocumentControllerWebMvcTest` en verde.

### Tests for User Story 2 ⚠️

- [X] T018 [P] [US2] Crear `src/test/java/co/edu/docurural/document/dto/validation/ReturnObservationsValidatorTest.java` con el mismo patrón que `PasswordsMatchValidatorTest`: `Validation.buildDefaultValidatorFactory()` en `@BeforeAll` y `close()` en `@AfterAll`, validando `returnDocumentRequest(...)`. Comprobar `violation.getMessageTemplate()` y `getPropertyPath().toString()` = `"comment"`, con exactamente una violación por caso:
  - `validate_reportsRequired_whenCommentIsNull`, `…_whenCommentIsEmpty` y `…_whenCommentIsBlank` (`"     "`, `" ".repeat(20)`): `{validation.document.return.comment.required}`.
  - `validate_reportsMin_whenCommentHasNineChars` (`"123456789"`) y `validate_reportsMin_whenTrimmedCommentIsShort` (`"   corto      "`): `{validation.document.return.comment.min}`.
  - `validate_passes_whenCommentHasTenChars` (`"1234567890"`), `validate_passes_whenCommentHas1000Chars` (`"a".repeat(1000)`) y `validate_passes_whenSurroundingSpacesExceedMax` (`" " + "a".repeat(1000) + " "`).
  - `validate_reportsMax_whenCommentHas1001Chars`: `{validation.document.return.comment.max}`.
- [X] T019 [P] [US2] Ampliar `src/test/java/co/edu/docurural/document/controller/DocumentControllerWebMvcTest.java`. Todos los casos terminan con `verifyNoInteractions(documentWorkflowService)`:
  - `return_returns400_whenCommentIsMissing` (`{}`): `jsonPath("$.fieldErrors.comment").value("Debe indicar el motivo de la devolución")`.
  - `return_returns400_whenCommentIsBlank` (`{"comment":"   "}`): mismo mensaje.
  - `return_returns400_whenCommentIsTooShort` (`{"comment":"corto"}`): "Las observaciones deben tener al menos 10 caracteres".
  - `return_returns400_whenCommentExceeds1000Chars`: "Las observaciones no pueden exceder 1000 caracteres".
  - `return_returns400_whenBodyIsOmitted`: sin cuerpo.

  Si en `@WebMvcTest` los placeholders no se resuelven contra `messages.properties`, comprobar solo `$.fieldErrors.comment` `exists()`, como hacen las demás pruebas de validación del archivo.

### Implementation for User Story 2

- [X] T020 [US2] Verificar que T006, T007 y T017 hacen pasar T018 y T019. Si `{min}`/`{max}` no se interpolan, confirmar que `ReturnObservations` declara `min()`/`max()` (T005). No añadir validación de observaciones en el servicio: la entrada se valida en el controlador (research R5) (depende de T017)

**Checkpoint**: US1 + US2: se devuelve y solo con observaciones válidas

---

## Phase 5: User Story 3 - Solo un aprobador autorizado, distinto del autor, puede devolver (Priority: P1)

**Goal**: mismos 403 y mensajes que la aprobación. Se rechaza a quien no tiene permiso vigente (incluidos el ADMIN sin la casilla y el permiso retirado o el usuario desactivado con token vigente) y al autor. Los RESTRICTED/CONFIDENTIAL solo los devuelve un ADMIN.

**Independent Test**: quickstart, escenarios 6, 7, 8 y 10: casos de autorización de `DocumentWorkflowServiceTest` en verde.

### Tests for User Story 3 ⚠️

- [X] T021 [P] [US3] Ampliar `src/test/java/co/edu/docurural/document/service/DocumentWorkflowServiceTest.java` con estos casos:
  - `returnToAuthor_throwsForbidden_whenEditorLacksApprovalPermission` (`viewerEditor(APPROVER_ID)`): `BusinessRuleException` `FORBIDDEN` con el mensaje de `document.approve.forbidden`; el documento sigue `IN_REVIEW`; `verifyNoInteractions(eventRepository, activityLogService)`.
  - `returnToAuthor_throwsForbidden_whenAdminLacksApprovalPermission` (`viewerAdmin(APPROVER_ID)`).
  - `returnToAuthor_throwsForbidden_whenApproverIsAuthor` (`viewerApprover(AUTHOR_ID)` con `AUDIT`): mensaje de `document.approve.own-document`.
  - `returnToAuthor_throwsForbidden_whenAdminApproverIsAuthor` (`viewerAdminApprover(AUTHOR_ID)`).
  - `returnToAuthor_succeeds_whenAdminApproverIsNotAuthor` (`viewerAdminApprover(ADMIN_ID)` con `ADMIN_AUDIT`).
  - `returnToAuthor_propagatesAccessDenied_andSkipsPermissionCheck_whenDocumentNotVisible`: `validateAccess` lanza `BusinessRuleException(FORBIDDEN)`; `verify(documentViewerResolver, never()).current()`; sin evento.
- [X] T022 [P] [US3] Ampliar `src/test/java/co/edu/docurural/document/controller/DocumentControllerWebMvcTest.java` con `return_returns403_whenServiceRejectsPermission`: con un cuerpo válido, el mock lanza `BusinessRuleException(FORBIDDEN, "No tiene permisos para aprobar documentos")`; esperar `status().isForbidden()` y `jsonPath("$.message")`

### Implementation for User Story 3

- [X] T023 [US3] Verificar que `assertCanResolveReview` (T011) y su uso en `returnToAuthor` (T016) hacen pasar T021 y T022 sin cambios. No duplicar la comprobación ni crear mensajes propios de devolución (HU-38 criterio 6) (depende de T016)

**Checkpoint**: MVP completo (US1–US3): se devuelve con observaciones y solo puede hacerlo quien corresponde

---

## Phase 6: User Story 4 - Devolución concurrente o sobre un documento que no está en revisión (Priority: P2)

**Goal**: 409 sin cambios ni eventos si el documento no está `IN_REVIEW` (incluido el ya aprobado o devuelto); 404 si no existe o está eliminado; el permiso se evalúa antes que el estado; el bloqueo de fila serializa aprobar y devolver.

**Independent Test**: quickstart, escenarios 3, 9 y 11: casos de estado de `DocumentWorkflowServiceTest` y 404/409 de `DocumentControllerWebMvcTest` en verde.

### Tests for User Story 4 ⚠️

- [X] T024 [P] [US4] Ampliar `src/test/java/co/edu/docurural/document/service/DocumentWorkflowServiceTest.java` con estos casos:
  - `returnToAuthor_throwsConflict_whenNotInReview`: `@ParameterizedTest` con `documentDraft`, `documentApproved`, `documentArchived` y `documentActive` con `NOT_REQUIRED`. Espera `ConflictException` con el mensaje de `document.workflow.already-processed`; el estado no cambia; `verify(documentRepository, never()).save(any())`; `verifyNoInteractions(eventRepository, activityLogService)`.
  - `returnToAuthor_throwsConflict_whenReturnedTwice`: devolver y repetir sobre la misma entidad (ya `DRAFT`); un solo `eventRepository.save`.
  - `approve_throwsConflict_whenDocumentAlreadyReturned`: devolver y luego `service.approve` sobre la misma entidad.
  - `returnToAuthor_throwsForbiddenNotConflict_whenUnauthorizedUserTargetsApprovedDocument`: `documentApproved` + `viewerEditor`; gana el 403.
  - `returnToAuthor_throwsNotFound_whenDocumentMissingOrDeleted`: `findForUpdateByIdAndStatus` vacío → `ResourceNotFoundException`; `verifyNoInteractions(documentAccessValidator)`.
  - `returnToAuthor_locksRow_viaFindForUpdate`: `verify(documentRepository).findForUpdateByIdAndStatus(DOCUMENT_ID, DocumentStatus.ACTIVE)`.
- [X] T025 [P] [US4] Ampliar `src/test/java/co/edu/docurural/document/controller/DocumentControllerWebMvcTest.java`, con cuerpo válido, con `return_returns409_whenAlreadyProcessed` (el mock lanza `ConflictException("El documento ya fue procesado por otro usuario. Actualice la pantalla")`) y `return_returns404_whenDocumentNotFound` (el mock lanza `ResourceNotFoundException`)

### Implementation for User Story 4

- [X] T026 [US4] Verificar que T016 ya cumple T024 y T025: el orden 404 → acceso → permiso → autoría → estado y el bloqueo de fila vienen de la firma del plan. No añadir comprobaciones de estado fuera de `Document.returnToAuthor` (depende de T016)

**Checkpoint**: todas las historias funcionan

---

## Phase 7: Polish & Cross-Cutting Concerns

- [X] T027 [P] Actualizar `CHANGELOG.md`, en `## [1.2.0] - YYYY-MM-DD` › `### Added`, con una viñeta después de la de HU-37: "Añadida la **devolución de documentos con observaciones** (HU-38): `POST /documents/{id}/return` pasa un documento En revisión a Borrador (mismas condiciones que aprobar: aprobador activo distinto del autor; RESTRICTED/CONFIDENTIAL solo un ADMIN aprobador), exige observaciones de 10 a 1000 caracteres, registra el evento `RETURNED` en el ciclo vigente y la acción `RETURN_DOC` en la bitácora; responde 409 si el documento ya fue procesado. El autor puede corregirlo y volver a enviarlo, lo que abre un ciclo nuevo."
- [X] T028 [P] En `CLAUDE.md`, sección "Módulo `document` — reparto CQRS":
  - Fila de `DocumentWorkflowService`: "Transiciones del flujo de aprobación: `submitForReview` (HU-35), `approve` (HU-37) y `returnToAuthor` (HU-38); archive llegará con HU-39. …" (el resto igual).
  - Párrafo de transiciones: mencionar `returnToAuthor` junto a `submitForReview` y `approve`.
  - Lista de fixtures: añadir `returnDocumentRequest(comment)`.
- [X] T029 [P] Alinear la documentación técnica:
  - `docs/api-rest.md`: endpoint `POST /documents/{id}/return` con cuerpo, respuesta y tabla de errores de contracts/documents-api.md.
  - `docs/modelo-datos.md`: acción `RETURN_DOC`, uso del evento `RETURNED` con las observaciones en `comment`, y la transición IN_REVIEW → DRAFT que no cambia el ciclo.
  - `docs/seguridad.md`: la regla de devolución es la misma que la de aprobación, y las observaciones no se registran en logs.
- [X] T030 Ejecutar `./mvnw clean verify` en la raíz y confirmar que está en verde, con JaCoCo ≥80% de líneas y ≥65% de ramas, sin exclusiones nuevas en `pom.xml`. Si baja la cobertura de ramas de `DocumentWorkflowServiceImpl`, completar las pruebas de T013, T021 y T024 en lugar de añadir exclusiones
- [X] T031 Ejecutar el quickstart (escenarios 1–11) contra `./mvnw spring-boot:run` con el perfil local y anotar las desviaciones en la descripción del PR. Incluir en el PR la desviación de Complexity Tracking (restricción `@ReturnObservations` propia) y la condición de despliegue: no pasar a producción antes de HU-40

---

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (Phase 1)**: sin dependencias
- **Foundational (Phase 2)**: depende de Setup y BLOQUEA todas las historias
- **US1 (Phase 3)**: depende de la Phase 2. Crea `returnToAuthor` y el endpoint, base de las demás historias
- **US2 (Phase 4)**: sus pruebas de validador (T018) solo dependen de T006/T007; las de controlador (T019), de T017
- **US3 (Phase 5)**: depende de T016
- **US4 (Phase 6)**: depende de T016; conviene hacerla tras US3 (el orden permiso → estado)
- **Polish (Phase 7)**: después de todas las historias

### Within Each User Story

- Primero las pruebas (deben fallar o no compilar), luego la implementación
- DTO/validador/mapper → servicio → controlador

### Parallel Opportunities

- Phase 2: T002, T003, T004 y T005 en paralelo; T006 y T007 tras T005; T008 en paralelo; T009 tras T008; T010 tras T007 y T008; T011 en cualquier momento de la fase (solo toca el servicio); T012 tras T007
- US1: T013, T014 y T015 en paralelo; luego T016 → T017
- US2: T018 puede empezar en cuanto termine T006; T019 en paralelo
- US3: T021 y T022 en paralelo; luego T023
- US4: T024 y T025 en paralelo; luego T026
- Polish: T027, T028 y T029 en paralelo

---

## Parallel Example: User Story 1

```text
Task: "T013 Ampliar DocumentWorkflowServiceTest con devolución, evento, ciclo, bitácora y reenvío"
Task: "T014 Ampliar DocumentMapperTest con toReturnResponse"
Task: "T015 Ampliar DocumentControllerWebMvcTest con POST /documents/{id}/return"
```

---

## Implementation Strategy

### MVP First (User Stories 1–3)

1. Phase 1 y Phase 2
2. Phases 3, 4 y 5: se devuelve, solo con observaciones válidas y solo un aprobador distinto del autor
3. **STOP y VALIDAR**: quickstart, escenarios 1, 2 y 4–8 y 10

US1 sola no debe integrarse: sin US2 se aceptarían devoluciones sin motivo, y sin US3 cualquier ADMIN o EDITOR podría devolver. En la práctica US3 queda cubierta desde T011, porque reutiliza `assertCanResolveReview`.

### Incremental Delivery

1. + US4 (conflictos, 404 y orden permiso/estado) → escenarios 3, 9 y 11
2. Polish y `verify`

---

## Notes

- Condición de despliegue: HU-33, HU-35, HU-37, HU-38 y HU-40 forman una unidad (sección 9.3 del documento de HU). Esta rama no pasa a producción antes que HU-40.
- No añadir bloqueos de edición ni de eliminación por estado: corresponden a HU-40.
- No mostrar las observaciones en la ficha (`GET /documents/{id}`): corresponde a HU-41.
- Las observaciones no se escriben en logs ni en el `detail` de la bitácora (Principio IX).
