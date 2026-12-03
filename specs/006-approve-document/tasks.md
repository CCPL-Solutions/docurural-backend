---

description: "Lista de tareas para HU-37, aprobación de documento (visto bueno digital)"
---

# Tasks: Aprobación de documento — visto bueno digital (HU-37)

**Input**: Documentos de diseño en `/specs/006-approve-document/`

**Prerequisites**: plan.md, spec.md, research.md, data-model.md, contracts/documents-api.md, quickstart.md

**Tests**: INCLUIDAS. No son opcionales: la constitución (Principios IV y V) exige pruebas por capa, fixtures de `TestFixtures` y cobertura JaCoCo ≥80% líneas / ≥65% ramas.

**Organization**: tareas agrupadas por historia de usuario. Todo el código vive en el módulo `document` (`src/main/java/co/edu/docurural/document/`), más `ActivityAction` en `activitylog`. Clases de producción nuevas: `ApproveDocumentRequestDto`, `ApproveDocumentResponseDto` y `ApproveResponseTextsDto`. Endpoint nuevo: `POST /documents/{id}/approve` (con el context-path `/api`). **Sin migraciones.**

## Format: `[ID] [P?] [Story] Description`

- **[P]**: se puede ejecutar en paralelo (archivos distintos, sin dependencias pendientes)
- **[Story]**: historia a la que pertenece (US1..US3)
- Nombres de prueba: `<accion>_<contexto>_<resultado>`. Los objetos de dominio se construyen solo con los builders de `TestFixtures`.

## Path Conventions

- Producción: `src/main/java/co/edu/docurural/{document,activitylog}/...`
- Recursos: `src/main/resources/`
- Pruebas: `src/test/java/co/edu/docurural/document/...`; fixtures en `src/test/java/co/edu/docurural/support/TestFixtures.java`

---

## Phase 1: Setup

**Purpose**: confirmar el punto de partida

- [ ] T001 Confirmar que la línea base está en verde con `./mvnw clean verify` en la raíz. Confirmar también que existen `DocumentRepository.findForUpdateByIdAndStatus`, `Document.submitForReview(String)`, `DocumentWorkflowServiceImpl.submitForReview` con sus 7 colaboradores, `DocumentApprovalEventType.APPROVED`, la columna `file_hash_at_event` en `DocumentApprovalEvent` y `UserService.isActiveApprover(Long)` (permiso + `ACTIVE` + rol ≠ READER) (research R1–R3)

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: permiso de aprobar del ADMIN en el visor, regla de dominio, DTO, mensajes, interfaz y fixtures que todas las historias necesitan

**⚠️ CRITICAL**: ninguna historia puede empezar hasta terminar esta fase

- [ ] T002 [P] Añadir `APPROVE_DOC` al final de `src/main/java/co/edu/docurural/activitylog/enums/ActivityAction.java`, después de `SUBMIT_DOC`. No necesita migración: `activity_log.action` es `VARCHAR(50)` sin CHECK (research R8)
- [ ] T003 [P] Añadir a `src/main/resources/messages.properties`: junto a `validation.document.submit.note.size`, la clave `validation.document.approve.comment.size=El comentario no puede exceder {max} caracteres`; junto a las claves `document.submit*`, las claves `document.approve.forbidden=No tiene permisos para aprobar documentos`, `document.approve.own-document=No puede aprobar un documento que usted mismo cargó`, `document.workflow.already-processed=El documento ya fue procesado por otro usuario. Actualice la pantalla`, `document.approved.success=Documento aprobado` y `document.approval.no-hash=Sin hash disponible` (research R8, contracts/documents-api.md)
- [ ] T004 [P] En `src/main/java/co/edu/docurural/document/entity/Document.java`, añadir `public void approve(String alreadyProcessedMessage)` justo después de `submitForReview`. Si `this.workflowStatus != DocumentWorkflowStatus.IN_REVIEW` lanza `new ConflictException(alreadyProcessedMessage)`; si no, asigna `this.workflowStatus = DocumentWorkflowStatus.APPROVED`. **No toca `cycleNumber`.** Javadoc: "IN_REVIEW → APPROVED (visto bueno, HU-37). No abre ciclo. Acceso, permiso y autoría los valida el servicio" (research R4, data-model.md)
- [ ] T005 [P] En `src/main/java/co/edu/docurural/document/service/DocumentViewerResolver.java`, cambiar la condición a `principal.getRole() != UserRole.READER && userService.isActiveApprover(principal.getId())`, de modo que el ADMIN también consulte su permiso. Reescribir el Javadoc de `current()`: "El permiso de aprobar se consulta en la base en cada llamada para ADMIN y EDITOR, y no se toma del JWT, para que retirarlo surta efecto de inmediato (HU-32). Un ADMIN sin la casilla no puede aprobar (HU-37). Un READER nunca es aprobador y no se consulta". Actualizar el Javadoc del parámetro `activeApprover` de `src/main/java/co/edu/docurural/document/service/DocumentViewer.java` a "usuario activo con permiso de aprobar (HU-32), sea ADMIN o EDITOR" (research R2)
- [ ] T006 [P] En `src/test/java/co/edu/docurural/document/service/DocumentViewerResolverTest.java`, reemplazar `current_doesNotQueryUserService_whenAdmin` por `current_queriesApproverPermission_whenAdmin` (stub `isActiveApprover(USER_ID)` → `true`; `viewer.isAdmin()` y `viewer.activeApprover()` verdaderos; `verify(userService).isActiveApprover(USER_ID)`) y añadir `current_returnsAdminWithoutApproval_whenAdminLacksPermission` (stub → `false`; `activeApprover()` falso). Mantener `current_doesNotQueryUserService_whenReader` (depende de T005)
- [ ] T007 [P] Crear `src/main/java/co/edu/docurural/document/dto/ApproveDocumentRequestDto.java` = `public record ApproveDocumentRequestDto(@Nullable @Size(max = 1000, message = "{validation.document.approve.comment.size}") @Schema(description = "Comentario opcional del aprobador (máx. 1000 caracteres). Vacío o en blanco se guarda como ausente.", nullable = true, example = "Revisado contra el acta física. Conforme.") String comment)`, con `jakarta.annotation.Nullable` (Principio IX), Javadoc "Request body opcional de `POST /api/documents/{id}/approve` (HU-37)" y `@Schema(description = "Solicitud de aprobación de un documento.")` en el record
- [ ] T008 [P] Crear `src/main/java/co/edu/docurural/document/dto/ApproveDocumentResponseDto.java` = `public record ApproveDocumentResponseDto(Long id, String workflowStatus, int cycleNumber, Long approvedBy, LocalDateTime approvedAt, String comment, String fileHash, String fileHashNote, String message)`, con un `@Schema` por componente: `workflowStatus` `example = "APPROVED"`; `approvedBy` "Id del usuario que dio el visto bueno"; `comment`, `fileHash` y `fileHashNote` con `nullable = true`; `fileHash` "Huella SHA-256 del archivo vigente al aprobar; null si el documento no tiene huella"; `fileHashNote` "\"Sin hash disponible\" cuando fileHash es null; null en otro caso"; y `@Schema(description = "Resultado de la aprobación de un documento (visto bueno digital).")` en el record (research R6, contracts/documents-api.md)
- [ ] T009 Añadir a `src/main/java/co/edu/docurural/document/mapper/DocumentMapper.java`, después de `toSubmitResponse`, el método `public abstract ApproveDocumentResponseDto toApproveResponse(Document document, DocumentApprovalEvent event, ApproveResponseTextsDto texts)`. Para respetar el máximo de 3 parámetros (Principio III), los dos textos resueltos viajan en un `record` nuevo `src/main/java/co/edu/docurural/document/dto/ApproveResponseTextsDto.java` = `public record ApproveResponseTextsDto(@Nullable String fileHashNote, String message)` (DTO interno, sin `@Schema`). Mapeos: `id` ← `document.id`; `workflowStatus` ← expresión `document.getWorkflowStatus() != null ? document.getWorkflowStatus().name() : null`; `cycleNumber` ← `event.cycleNumber`; `approvedBy` ← `event.userId`; `approvedAt` ← `event.createdAt`; `comment` ← `event.comment`; `fileHash` ← `event.fileHashAtEvent`; `fileHashNote` ← `texts.fileHashNote`; `message` ← `texts.message`. El servicio pasa `fileHashNote = null` cuando hay huella (depende de T007, T008)
- [ ] T010 En `src/main/java/co/edu/docurural/document/service/DocumentWorkflowService.java`, añadir `ApproveDocumentResponseDto approve(Long id, ApproveDocumentRequestDto request, AuditContext audit);` y actualizar el Javadoc de la interfaz a "HU-38/HU-39 añadirán returnToAuthor y archive". Javadoc del método: "Aprueba un documento En revisión (HU-37): IN_REVIEW → APPROVED y registra el evento APPROVED (visto bueno) con el ciclo vigente, el comentario y la huella SHA-256 almacenada. Valida en este orden: documento activo (404), acceso según sensibilidad y estado del flujo (403 + ACCESS_DENIED), permiso de aprobar vigente (403), autoría (403) y estado IN_REVIEW (409). `request` puede ser `null` si se omite el cuerpo" (depende de T007, T008)
- [ ] T011 [P] En `src/test/java/co/edu/docurural/support/TestFixtures.java`, añadir `viewerAdminApprover(Long id)` = `new DocumentViewer(id, UserRole.ADMIN, true)`, `approveDocumentRequest(String comment)` = `new ApproveDocumentRequestDto(comment)` y `documentInReviewInCycle(Long id, Category category, User uploadedBy, int cycleNumber)` (reutiliza `documentInReview` y asigna `setCycleNumber`). Comprobar si `documentActive` asigna `fileHash`; si no, los tests lo asignan con `setFileHash(...)` (depende de T007)

**Checkpoint**: visor, regla de dominio, DTO, mapper, interfaz y fixtures listos; las historias pueden empezar

---

## Phase 3: User Story 1 - El aprobador da su visto bueno a un documento en revisión (Priority: P1) 🎯 MVP

**Goal**: un aprobador activo, distinto del autor, aprueba un documento En revisión. Queda Aprobado, con un evento APPROVED (ciclo vigente, comentario, huella) y una entrada APPROVE_DOC, y la respuesta devuelve el visto bueno.

**Independent Test**: quickstart §1 y §2, escenarios 3 y 8: `DocumentWorkflowServiceTest`, `DocumentMapperTest` y `DocumentControllerWebMvcTest` en verde.

### Tests for User Story 1 ⚠️

> Escribirlas primero: deben fallar o no compilar antes de la implementación

- [ ] T012 [P] [US1] Ampliar `src/test/java/co/edu/docurural/document/service/DocumentWorkflowServiceTest.java` (añadir constantes `APPROVER_ID = 20L`, `APPROVER_AUDIT = new AuditContext(APPROVER_ID, "127.0.0.1")`, `FILE_HASH = "9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08"`). El documento es `documentInReviewInCycle(DOCUMENT_ID, category, userEditor(AUTHOR_ID), 1)` con `setFileHash(FILE_HASH)`; `documentViewerResolver.current()` → `viewerApprover(APPROVER_ID)`; `eventRepository.save` devuelve su argumento con `createdAt` asignado. Casos: `approve_movesToApproved_whenApproverIsNotAuthor` (estado `APPROVED`, `documentRepository.save` invocado); `approve_keepsCycleNumber_whenApproving` (`cycleNumber` sigue en 1); `approve_recordsApprovedEvent_withCycleCommentAndHash` (`ArgumentCaptor<DocumentApprovalEvent>`: `documentId`, `cycleNumber = 1`, `eventType = APPROVED`, `userId = APPROVER_ID`, `comment = "Conforme"`, `fileHashAtEvent = FILE_HASH`); `approve_recordsEventWithoutHash_andReturnsNoHashNote_whenFileHashIsNull` (`fileHashAtEvent` null; respuesta `fileHash` null y `fileHashNote` resuelto de `document.approval.no-hash`); `approve_returnsNullNote_whenHashExists`; `approve_storesNullComment_whenCommentIsBlank` (`"   "`); `approve_storesNullComment_whenRequestIsNull`; `approve_trimsComment_whenCommentHasSurroundingSpaces`; `approve_logsApproveDoc_withCycleAndHashDetail` (`activityLogService.record(ActivityAction.APPROVE_DOC, APPROVER_AUDIT, DOCUMENT_ID, "cycle_number: 1; file_hash: " + FILE_HASH)`, y `"cycle_number: 1; file_hash: none"` sin huella); `approve_returnsResponse_withApproverDateAndMessage` (`approvedBy = APPROVER_ID`, `approvedAt` = `createdAt` del evento, `message` de `document.approved.success`); `approve_throwsIllegalArgument_whenAuditIsNull`
- [ ] T013 [P] [US1] Ampliar `src/test/java/co/edu/docurural/document/mapper/DocumentMapperTest.java` con `toApproveResponse_mapsAllFields_whenHashPresent` y `toApproveResponse_mapsNullHashAndNote_whenHashAbsent`
- [ ] T014 [P] [US1] Ampliar `src/test/java/co/edu/docurural/document/controller/DocumentControllerWebMvcTest.java` con `approve_returns200_withResponseBody` (`POST /documents/48/approve` con `{"comment":"Conforme"}`; `jsonPath` de `workflowStatus`, `cycleNumber`, `approvedBy`, `approvedAt`, `fileHash`, `fileHashNote` y `message`), `approve_returns200_whenBodyIsOmitted` (el servicio recibe `null` como request), `approve_returns400_whenCommentExceeds1000Chars` (`"a".repeat(1001)`; `verifyNoInteractions(documentWorkflowService)`) y `approve_accepts1000CharComment_atLimit`

### Implementation for User Story 1

- [ ] T015 [US1] En `src/main/java/co/edu/docurural/document/service/DocumentWorkflowServiceImpl.java`, renombrar el helper `normalizeNote(SubmitDocumentRequestDto)` a `private static String normalizeOptionalText(String text)` (devuelve `null` si es null o en blanco, si no `trim()`) y usarlo en `submitForReview` con `request == null ? null : request.note()` (research R7). Implementar `approve(Long id, ApproveDocumentRequestDto request, AuditContext audit)` con `@Transactional`, siguiendo el esquema del plan: `requireActorUserId(audit)`; `findForUpdateByIdAndStatus(id, ACTIVE)` o `ResourceNotFoundException(document.not-found)`; `documentAccessValidator.validateAccess(document, audit)`; `assertCanApprove(document)` (placeholder que se completa en US2: en US1 basta con obtener el visor); `document.approve(messageResolver.get("document.workflow.already-processed"))`; `documentRepository.save(document)`; guardar `DocumentApprovalEvent` con `documentId`, `cycleNumber = document.getCycleNumber()`, `eventType = APPROVED`, `userId = actorId`, `comment = normalizeOptionalText(...)`, `fileHashAtEvent = document.getFileHash()`; `activityLogService.record(APPROVE_DOC, audit, document.getId(), "cycle_number: N; file_hash: " + (hash != null ? hash : "none"))`; `log.info("Documento aprobado: documentId={} cycleNumber={} approvedBy={}", ...)` **sin el comentario**; devolver `documentMapper.toApproveResponse(document, event, new ApproveResponseTextsDto(hash == null ? messageResolver.get("document.approval.no-hash") : null, messageResolver.get("document.approved.success")))` (depende de T004, T009, T010)
- [ ] T016 [US1] En `src/main/java/co/edu/docurural/document/controller/DocumentController.java`, añadir después de `submit` el endpoint `@PreAuthorize("hasAnyRole('ADMIN', 'EDITOR')") @PostMapping("/{id}/approve") public ResponseEntity<ApproveDocumentResponseDto> approve(@PathVariable Long id, @Valid @RequestBody(required = false) ApproveDocumentRequestDto request, HttpServletRequest httpRequest)`, con `log.debug("POST /documents/{}/approve", id)` y la llamada a `documentWorkflowService.approve(id, request, auditContextResolver.resolve(httpRequest))`. Documentar con `@Operation(summary = "Aprobar documento (visto bueno digital)")` y `@ApiResponses` para 200, 400, 401, 403 (READER / sin acceso / sin permiso / autor), 404 y 409, con los textos de contracts/documents-api.md (depende de T015)

**Checkpoint**: US1 aprueba documentos y registra el visto bueno

---

## Phase 4: User Story 2 - Solo un aprobador autorizado, distinto del autor, puede aprobar (Priority: P1)

**Goal**: rechazar con 403 a quien no tiene permiso vigente (incluido el ADMIN sin la casilla y el permiso retirado con token vigente) y al autor del documento; los RESTRICTED/CONFIDENTIAL solo los aprueba un ADMIN.

**Independent Test**: quickstart §2, escenarios 1, 2, 5, 6 y 7: casos de autorización de `DocumentWorkflowServiceTest` en verde.

### Tests for User Story 2 ⚠️

- [ ] T017 [P] [US2] Ampliar `src/test/java/co/edu/docurural/document/service/DocumentWorkflowServiceTest.java` con: `approve_throwsForbidden_whenEditorLacksApprovalPermission` (`viewerEditor(APPROVER_ID)`; `BusinessRuleException` con código `FORBIDDEN` y mensaje de `document.approve.forbidden`; documento sigue `IN_REVIEW`; `verifyNoInteractions(eventRepository, activityLogService)`); `approve_throwsForbidden_whenAdminLacksApprovalPermission` (`viewerAdmin(APPROVER_ID)`); `approve_throwsForbidden_whenApproverIsAuthor` (`viewerApprover(AUTHOR_ID)` con `AUDIT`; mensaje de `document.approve.own-document`); `approve_throwsForbidden_whenAdminApproverIsAuthor` (`viewerAdminApprover(AUTHOR_ID)`); `approve_succeeds_whenAdminApproverIsNotAuthor` (`viewerAdminApprover(APPROVER_ID)`); `approve_propagatesAccessDenied_andSkipsPermissionCheck_whenDocumentNotVisible` (`documentAccessValidator.validateAccess` lanza `BusinessRuleException(FORBIDDEN)`; `verify(documentViewerResolver, never()).current()` y sin evento); `approve_checksAuthorshipAgainstUploader_notSubmitter` (evento SUBMITTED de otro usuario irrelevante: el autor es `uploadedBy`)
- [ ] T018 [P] [US2] Ampliar `src/test/java/co/edu/docurural/document/controller/DocumentControllerWebMvcTest.java` con `approve_returns403_whenServiceRejectsPermission` (el mock lanza `BusinessRuleException(FORBIDDEN, "No tiene permisos para aprobar documentos")`; `status().isForbidden()` y `jsonPath("$.message")`)

### Implementation for User Story 2

- [ ] T019 [US2] En `src/main/java/co/edu/docurural/document/service/DocumentWorkflowServiceImpl.java`, completar `private void assertCanApprove(Document document)`: `DocumentViewer viewer = documentViewerResolver.current();` si `!viewer.activeApprover()` lanza `BusinessRuleException(FORBIDDEN, messageResolver.get("document.approve.forbidden"))`; si `viewer.userId().equals(document.getUploadedBy().getId())` lanza `BusinessRuleException(FORBIDDEN, messageResolver.get("document.approve.own-document"))`. Javadoc: "El permiso se lee de la base en cada solicitud (DocumentViewerResolver). La restricción de sensibilidad ya la aplicó validateAccess: un no-ADMIN no ve RESTRICTED/CONFIDENTIAL (HU-29). Nadie aprueba lo que cargó (D-03)" (depende de T015)

**Checkpoint**: US1 + US2 son el MVP: se aprueba y solo puede hacerlo quien corresponde

---

## Phase 5: User Story 3 - Aprobación concurrente o sobre un documento que no está en revisión (Priority: P2)

**Goal**: 409 sin cambios ni eventos si el documento no está `IN_REVIEW`; 404 si no existe o está eliminado; el permiso se evalúa antes que el estado.

**Independent Test**: quickstart §2, escenario 4: casos de estado de `DocumentWorkflowServiceTest` y 404/409 de `DocumentControllerWebMvcTest` en verde.

### Tests for User Story 3 ⚠️

- [ ] T020 [P] [US3] Ampliar `src/test/java/co/edu/docurural/document/service/DocumentWorkflowServiceTest.java` con: `approve_throwsConflict_whenNotInReview` (`@ParameterizedTest` con `documentDraft`, `documentApproved`, `documentArchived` y `documentActive` con `NOT_REQUIRED`; `ConflictException` con el mensaje de `document.workflow.already-processed`; estado sin cambios; `verify(documentRepository, never()).save(any())`; `verifyNoInteractions(eventRepository, activityLogService)`); `approve_throwsForbiddenNotConflict_whenUnauthorizedUserTargetsApprovedDocument` (`documentApproved` + `viewerEditor`: gana el 403 de permiso); `approve_throwsNotFound_whenDocumentMissingOrDeleted` (`findForUpdateByIdAndStatus` vacío → `ResourceNotFoundException`; `verifyNoInteractions(documentAccessValidator)`); `approve_locksRow_viaFindForUpdate` (`verify(documentRepository).findForUpdateByIdAndStatus(DOCUMENT_ID, DocumentStatus.ACTIVE)` y nunca `findById`)
- [ ] T021 [P] [US3] Ampliar `src/test/java/co/edu/docurural/document/controller/DocumentControllerWebMvcTest.java` con `approve_returns409_whenAlreadyProcessed` (mock lanza `ConflictException("El documento ya fue procesado por otro usuario. Actualice la pantalla")`) y `approve_returns404_whenDocumentNotFound` (mock lanza `ResourceNotFoundException`)

### Implementation for User Story 3

- [ ] T022 [US3] Verificar que la implementación de T015/T019 ya cumple las pruebas de T020/T021 (el orden 404 → acceso → permiso → autoría → estado y el bloqueo de fila vienen del esquema). Ajustar `DocumentWorkflowServiceImpl.approve` solo si alguna falla; no añadir comprobaciones de estado fuera de `Document.approve` (depende de T019)

**Checkpoint**: todas las historias funcionan de forma independiente

---

## Phase 6: Polish & Cross-Cutting Concerns

- [ ] T023 [P] Actualizar `CHANGELOG.md`, en `## [1.2.0] - YYYY-MM-DD` › `### Added`, con una viñeta después de la de HU-35: "Añadida la **aprobación de documentos con visto bueno digital** (HU-37): `POST /documents/{id}/approve` pasa un documento En revisión a Aprobado (solo un aprobador activo distinto del autor; RESTRICTED/CONFIDENTIAL solo un ADMIN aprobador; comentario opcional ≤ 1000 caracteres), registra el evento `APPROVED` con el ciclo vigente y la huella SHA-256 del archivo, y la acción `APPROVE_DOC` en la bitácora; responde 409 si el documento ya fue procesado." Añadir bajo `### Changed`: "El permiso de aprobar del ADMIN se consulta en la base en cada solicitud (antes solo el del EDITOR): un ADMIN sin la casilla no puede aprobar."
- [ ] T024 [P] En `CLAUDE.md`, sección "Módulo `document` — reparto CQRS": cambiar la fila de `DocumentWorkflowService` a "Transiciones del flujo de aprobación: `submitForReview` (HU-35) y `approve` (HU-37); return y archive llegarán con HU-38 y HU-39. …" (resto igual). En el párrafo de visibilidad, cambiar "consulta `can_approve` en la base (solo para EDITOR)" por "consulta `can_approve` en la base (ADMIN y EDITOR)". En el párrafo de transiciones, mencionar `approve` junto a `submitForReview`. En la lista de fixtures, añadir `documentInReviewInCycle(...)`, `approveDocumentRequest(comment)` y `viewerAdminApprover(id)`
- [ ] T025 [P] Alinear la documentación técnica: `docs/api-rest.md` (endpoint `POST /documents/{id}/approve` con cuerpo, respuesta y tabla de errores de contracts/documents-api.md); `docs/modelo-datos.md` (la acción `APPROVE_DOC` y el uso de `file_hash_at_event` en el evento `APPROVED`); `docs/seguridad.md` (regla de aprobación: rol ADMIN/EDITOR, acceso HU-29/HU-42, permiso vigente leído de la base también para ADMIN, prohibición de autoaprobación)
- [ ] T026 Ejecutar `./mvnw clean verify` en la raíz y confirmar que está en verde con JaCoCo ≥80% líneas y ≥65% ramas, sin exclusiones nuevas en `pom.xml`. Si la cobertura de ramas de `DocumentWorkflowServiceImpl` baja del umbral, completar las pruebas de T012, T017 y T020 en lugar de añadir exclusiones
- [ ] T027 Ejecutar quickstart §2 (escenarios 1–8 y la comprobación SQL) contra `./mvnw spring-boot:run` con perfil local y anotar en la descripción del PR cualquier desviación. Incluir en el PR la desviación de Complexity Tracking (consulta del permiso del ADMIN en el visor) y la condición de despliegue (no pasar a producción antes de HU-38 y HU-40)

---

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (Phase 1)**: sin dependencias
- **Foundational (Phase 2)**: depende de Setup; BLOQUEA todas las historias
- **US1 (Phase 3)**: depende de Phase 2. Crea `approve` y el endpoint, base de US2 y US3
- **US2 (Phase 4)**: depende de T015 (US1)
- **US3 (Phase 5)**: depende de T019 (US2), porque prueba que el permiso se valida antes que el estado
- **Polish (Phase 6)**: tras todas las historias

### Within Each User Story

- Pruebas primero (deben fallar o no compilar), luego implementación
- DTO/mapper → servicio → controlador

### Parallel Opportunities

- Phase 2: T002, T003, T004, T005, T007 y T008 en paralelo; T006 tras T005; T009 y T010 tras T007 y T008; T011 tras T007
- US1: T012, T013 y T014 en paralelo; luego T015 → T016
- US2: T017 y T018 en paralelo; luego T019
- US3: T020 y T021 en paralelo; luego T022
- Polish: T023, T024 y T025 en paralelo

---

## Parallel Example: User Story 1

```text
Task: "T012 Ampliar DocumentWorkflowServiceTest con aprobación, evento, huella, comentario y bitácora"
Task: "T013 Ampliar DocumentMapperTest con toApproveResponse"
Task: "T014 Ampliar DocumentControllerWebMvcTest con POST /documents/{id}/approve"
```

---

## Implementation Strategy

### MVP First (User Story 1 + 2)

1. Phase 1 y Phase 2
2. Phase 3 (US1) y Phase 4 (US2): se aprueba con visto bueno y solo puede hacerlo un aprobador distinto del autor
3. **STOP y VALIDAR**: quickstart §2, escenarios 1–3 y 5–8

US1 sola no debe integrarse: sin US2 cualquier ADMIN/EDITOR podría aprobar.

### Incremental Delivery

1. + US3 (conflictos, 404 y orden permiso/estado) → escenario 4
2. Polish y `verify`

---

## Notes

- Condición de despliegue: HU-33, HU-35, HU-37, HU-38 y HU-40 forman una unidad (sección 9.3 del documento de HU). Esta rama no pasa a producción antes que HU-38 y HU-40.
- No añadir bloqueos de edición ni de eliminación para `APPROVED`: corresponden a HU-40.
- No mostrar el visto bueno en la ficha (`GET /documents/{id}`): corresponde a HU-41.
- El comentario del aprobador no se escribe en logs (Principio IX).
