---

description: "Lista de tareas para HU-35, envío de documento a revisión"
---

# Tasks: Envío de documento a revisión (HU-35)

**Input**: Documentos de diseño en `/specs/005-submit-for-review/`

**Prerequisites**: plan.md, spec.md, research.md, data-model.md, contracts/documents-api.md, quickstart.md

**Tests**: INCLUIDAS. No son opcionales: la constitución (Principios IV y V) exige pruebas por capa, fixtures de `TestFixtures` y cobertura JaCoCo ≥80% líneas / ≥65% ramas.

**Organization**: tareas agrupadas por historia de usuario. Todo el código vive en el módulo `document` (`src/main/java/co/edu/docurural/document/`), más `ActivityAction` en `activitylog`. Clases de producción nuevas: `DocumentWorkflowService`, `DocumentWorkflowServiceImpl`, `DocumentApprovalEvent`, `DocumentApprovalEventType`, `DocumentApprovalEventRepository`, `SubmitDocumentRequestDto` y `SubmitDocumentResponseDto`. Endpoint nuevo: `POST /documents/{id}/submit` (con el context-path `/api`).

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

**Purpose**: dejar listo el punto de partida y la gobernanza que exige la sexta interfaz CQRS

- [X] T001 Confirmar que la línea base está en verde con `./mvnw clean verify` en la raíz. Confirmar también que `src/main/java/co/edu/docurural/document/service/DocumentAccessValidator.java` expone `validateAccess(Document, AuditContext)`, que `DocumentViewerResolver.current()` devuelve `DocumentViewer(userId, role, activeApprover)` y que `ConflictException` se mapea a 409 en `src/main/java/co/edu/docurural/shared/exception/GlobalExceptionHandler.java` (research R3, R4)
- [X] T002 Aplicar la **enmienda MINOR 1.0.1 → 1.1.0** en `.specify/memory/constitution.md` (research R1). En "Restricciones Técnicas › Módulo `document` — CQRS", pasar de "cinco interfaces" a "seis interfaces" y añadir `DocumentWorkflowService` a la lista entre paréntesis, con la frase "las transiciones del flujo de aprobación (envío, aprobación, devolución, archivo) viven en `DocumentWorkflowService`". Actualizar la línea final a `**Version**: 1.1.0 | **Ratified**: 2026-09-19 | **Last Amended**: <fecha del commit YYYY-MM-DD>`. No dejar ningún Sync Impact Report en el archivo. Hacer **un commit propio que solo toque ese archivo**, con el mensaje `docs: enmienda constitución 1.1.0 — añade DocumentWorkflowService al reparto CQRS`, antes de cualquier tarea de código

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: esquema, entidad de eventos, regla de dominio, contratos y fixtures que todas las historias necesitan

**⚠️ CRITICAL**: ninguna historia puede empezar hasta terminar esta fase

- [X] T003 [P] Crear `src/main/resources/db/migration/V7__create_document_approval_events.sql` (NO tocar V1–V6). Empieza con el comentario `-- HU-35: registro solo de adición de los eventos del flujo de aprobación (fuente del historial de HU-41).` y contiene `CREATE TABLE IF NOT EXISTS document_approval_events` con: `id BIGSERIAL PRIMARY KEY`; `document_id BIGINT NOT NULL` con `CONSTRAINT fk_document_approval_events_document FOREIGN KEY (document_id) REFERENCES documents (id)`; `cycle_number INT NOT NULL` con `CONSTRAINT ck_document_approval_events_cycle_number CHECK (cycle_number >= 1)`; `event_type VARCHAR(30) NOT NULL` con `CONSTRAINT ck_document_approval_events_event_type CHECK (event_type IN ('SUBMITTED', 'RETURNED', 'APPROVED', 'ARCHIVED', 'METADATA_CHANGED'))`; `user_id BIGINT NOT NULL` con `CONSTRAINT fk_document_approval_events_user FOREIGN KEY (user_id) REFERENCES users (id)`; `comment TEXT NULL`; `file_hash_at_event VARCHAR(64) NULL`; `created_at TIMESTAMP NOT NULL DEFAULT NOW()`. Añadir los índices `CREATE INDEX IF NOT EXISTS idx_document_approval_events_document_id ON document_approval_events (document_id);`, `idx_document_approval_events_event_type (event_type)` e `idx_document_approval_events_document_id_cycle_number (document_id, cycle_number)`. Sin INSERT de datos (research R6, data-model.md)
- [X] T004 [P] Crear `src/main/java/co/edu/docurural/document/enums/DocumentApprovalEventType.java` con los valores `SUBMITTED, RETURNED, APPROVED, ARCHIVED, METADATA_CHANGED` y un Javadoc: "Tipo de evento del flujo de aprobación (tabla `document_approval_events`). HU-35 solo genera SUBMITTED."
- [X] T005 [P] Añadir `SUBMIT_DOC` al final de `src/main/java/co/edu/docurural/activitylog/enums/ActivityAction.java`, después de `ACCESS_DENIED`. No necesita migración, porque `activity_log.action` es `VARCHAR(50)` sin CHECK (research R6)
- [X] T006 [P] Añadir a `src/main/resources/messages.properties`, junto a las claves `document.*`: `document.submit.forbidden=No tiene permisos para enviar este documento`, `document.workflow.not-draft=El documento ya no está en borrador. Actualice la pantalla` y `document.submitted.success=Documento enviado a revisión` (contracts/documents-api.md)
- [X] T007 Crear `src/main/java/co/edu/docurural/document/entity/DocumentApprovalEvent.java` (`@Entity`, `@Table(name = "document_approval_events")`, `@Getter`, `@Builder`, `@AllArgsConstructor`, `@NoArgsConstructor(access = AccessLevel.PROTECTED)`, **sin `@Setter`**). Campos: `@Id @GeneratedValue(strategy = IDENTITY) Long id`; `@Column(name = "document_id", nullable = false, updatable = false) Long documentId`; `@Column(name = "cycle_number", nullable = false, updatable = false) int cycleNumber`; `@Enumerated(STRING) @Column(name = "event_type", nullable = false, updatable = false, length = 30) DocumentApprovalEventType eventType`; `@Column(name = "user_id", nullable = false, updatable = false) Long userId`; `@Column(name = "comment", updatable = false, columnDefinition = "TEXT") String comment`; `@Column(name = "file_hash_at_event", updatable = false, length = 64) String fileHashAtEvent`; `@Column(name = "created_at", nullable = false, updatable = false) LocalDateTime createdAt`, con `@PrePersist` que lo asigna con `LocalDateTime.now()` si es null. **Sin `@ManyToOne`**: `documentId` y `userId` son `Long` planos. Comentario de clase explicando que el evento es solo de adición y que `userId` no es `@ManyToOne` para no depender del módulo `user` (research R5) (depende de T004)
- [X] T008 Crear `src/main/java/co/edu/docurural/document/repository/DocumentApprovalEventRepository.java` (`extends JpaRepository<DocumentApprovalEvent, Long>`) con el método derivado `Optional<DocumentApprovalEvent> findFirstByDocumentIdAndCycleNumberAndEventType(Long documentId, int cycleNumber, DocumentApprovalEventType eventType);` y un Javadoc: "Fecha del envío del ciclo en curso (ficha, HU-35)" (depende de T007)
- [X] T009 [P] En `src/main/java/co/edu/docurural/document/repository/DocumentRepository.java`, añadir `@Lock(LockModeType.PESSIMISTIC_WRITE) Optional<Document> findForUpdateByIdAndStatus(Long id, DocumentStatus status);` con un Javadoc: "Bloquea la fila (SELECT … FOR UPDATE) para serializar las transiciones del flujo: de dos envíos concurrentes solo uno ve DRAFT (HU-35 FR-005)". Es un método derivado, sin `@Query` (research R2)
- [X] T010 [P] En `src/main/java/co/edu/docurural/document/entity/Document.java`, añadir `public void submitForReview(String notDraftMessage)`. Si `this.workflowStatus != DocumentWorkflowStatus.DRAFT`, lanza `new ConflictException(notDraftMessage)`; si no, asigna `this.workflowStatus = DocumentWorkflowStatus.IN_REVIEW` e incrementa `this.cycleNumber += 1`. El Javadoc debe decir "DRAFT → IN_REVIEW; cada envío abre el ciclo siguiente (el primero, el 1). Autoría y acceso los valida el servicio". Sigue el mismo patrón que `assertEditable(String)`: el mensaje se recibe ya resuelto (data-model.md)
- [X] T011 [P] Crear `src/main/java/co/edu/docurural/document/dto/SubmitDocumentRequestDto.java` = `public record SubmitDocumentRequestDto(@Nullable @Size(max = 500) @Schema(description = "Nota opcional para el revisor (máx. 500 caracteres). Vacía o en blanco se guarda como ausente.", nullable = true, example = "Revisar la lista de asistentes de la página 2.") String note)`, con `jakarta.annotation.Nullable` (Principio IX) y `@Schema(description = "Solicitud de envío de un documento a revisión.")` en el record
- [X] T012 [P] Crear `src/main/java/co/edu/docurural/document/dto/SubmitDocumentResponseDto.java` = `public record SubmitDocumentResponseDto(Long id, String workflowStatus, int cycleNumber, LocalDateTime submittedAt, String message)`, con un `@Schema` por componente (`workflowStatus` con `example = "IN_REVIEW"`, `cycleNumber` con `example = "1"`) y `@Schema(description = "Resultado del envío de un documento a revisión.")` en el record (contracts/documents-api.md)
- [X] T013 Añadir a `src/main/java/co/edu/docurural/document/mapper/DocumentMapper.java` el método `toSubmitResponse(Document document, DocumentApprovalEvent event, String message)`, que mapea `id` ← `document.id`, `workflowStatus` ← `document.workflowStatus.name()` (mismo patrón de expresión que `toDetailResponse`), `cycleNumber` ← `document.cycleNumber` y `submittedAt` ← `event.createdAt`. Ignorar de forma explícita las propiedades ambiguas (`@Mapping(target = "id", source = "document.id")` y similares) (depende de T007, T012)
- [X] T014 Crear la interfaz `src/main/java/co/edu/docurural/document/service/DocumentWorkflowService.java` con el método `SubmitDocumentResponseDto submitForReview(Long id, SubmitDocumentRequestDto request, AuditContext audit);`. El Javadoc de la interfaz debe decir "Transiciones del flujo de aprobación (RF-07). HU-37/HU-38/HU-39 añadirán approve, returnToAuthor y archive". El del método debe documentar el orden de validaciones de research R3 y que `request` puede ser `null` (cuerpo omitido) (depende de T011, T012)
- [X] T015 [P] En `src/test/java/co/edu/docurural/support/TestFixtures.java`, añadir `documentDraftInCycle(Long id, Category category, User uploadedBy, int cycleNumber)` (reutiliza `documentDraft` y asigna `setCycleNumber`), `submitDocumentRequest(String note)` que devuelve `new SubmitDocumentRequestDto(note)` y `approvalEventSubmitted(Long id, Long documentId, int cycleNumber, Long userId)`, construido con `DocumentApprovalEvent.builder()`, `eventType(SUBMITTED)` y `createdAt(FIXED_CREATED_AT)` (depende de T007, T011)

**Checkpoint**: esquema, entidad, regla de dominio, DTO, interfaz y fixtures listos; las historias pueden empezar

---

## Phase 3: User Story 1 - El autor envía su borrador a revisión (Priority: P1) 🎯 MVP

**Goal**: el autor de un borrador lo envía a revisión con una nota opcional. Queda En revisión, con un evento SUBMITTED, una entrada SUBMIT_DOC y la fecha de envío visible en la respuesta y en la ficha.

**Independent Test**: quickstart §3, escenarios 1, 2, 6 y 7: `DocumentWorkflowServiceTest`, `DocumentQueryServiceTest`, `DocumentMapperTest` y `DocumentControllerWebMvcTest` en verde.

### Tests for User Story 1 ⚠️

> Escribirlas primero: deben fallar o no compilar antes de la implementación

- [X] T016 [P] [US1] Crear `src/test/java/co/edu/docurural/document/service/DocumentWorkflowServiceTest.java` (`@ExtendWith(MockitoExtension.class)`; `@Mock` para `DocumentRepository`, `DocumentApprovalEventRepository`, `DocumentAccessValidator`, `DocumentViewerResolver`, `ActivityLogService` y `MessageResolver`; `@Spy DocumentMapper documentMapper = Mappers.getMapper(DocumentMapper.class)`; `@InjectMocks DocumentWorkflowServiceImpl service`; constantes `AUTHOR_ID = 10L`, `AUDIT = new AuditContext(AUTHOR_ID, "127.0.0.1")`, `DOCUMENT_ID = 48L`). El documento se obtiene con `findForUpdateByIdAndStatus(DOCUMENT_ID, ACTIVE)` y `documentDraft(...)` de `TestFixtures`; `eventRepository.save` se stubbea para devolver su argumento con `createdAt` asignado. Casos: `submitForReview_movesToInReview_whenAuthorSubmitsDraft` (estado `IN_REVIEW`, `cycleNumber` 1, `documentRepository.save` invocado); `submitForReview_recordsSubmittedEvent_withNoteAndCycle` (`ArgumentCaptor<DocumentApprovalEvent>`: `documentId`, `cycleNumber = 1`, `eventType = SUBMITTED`, `userId = AUTHOR_ID`, `comment = "Revisar pág. 2"`, `fileHashAtEvent` null); `submitForReview_storesNullNote_whenNoteIsBlank` (nota `"   "`); `submitForReview_storesNullNote_whenRequestIsNull`; `submitForReview_trimsNote_whenNoteHasSurroundingSpaces`; `submitForReview_logsSubmitDoc_withCycleDetail` (`activityLogService.record(ActivityAction.SUBMIT_DOC, AUDIT, DOCUMENT_ID, "cycle_number: 1")`); `submitForReview_returnsResponse_withStatusCycleDateAndMessage` (`message` resuelto de `document.submitted.success`, `submittedAt` igual al `createdAt` del evento guardado); `submitForReview_throwsIllegalArgument_whenAuditIsNull`
- [X] T017 [P] [US1] Ampliar `src/test/java/co/edu/docurural/document/service/DocumentQueryServiceTest.java`: añadir `@Mock DocumentApprovalEventRepository` y los casos `findDetailById_includesSubmittedAt_whenInReview` (`documentInReview` con `cycleNumber = 1` y el evento de `approvalEventSubmitted` → `submittedAt = FIXED_CREATED_AT`; verifica la llamada con `(id, 1, SUBMITTED)`), `findDetailById_returnsNullSubmittedAt_whenDraft` y `findDetailById_doesNotQueryEvents_whenNotInReview` (`verifyNoInteractions(eventRepository)` para `DRAFT`, `NOT_REQUIRED`, `APPROVED` y `ARCHIVED`, con `@ParameterizedTest @EnumSource(names = {...})`). Adaptar los casos existentes a la firma nueva del mapper
- [X] T018 [P] [US1] Ampliar `src/test/java/co/edu/docurural/document/mapper/DocumentMapperTest.java` con `toDetailResponse_mapsSubmittedAt_whenProvided`, `toDetailResponse_leavesSubmittedAtNull_whenNull` y `toSubmitResponse_mapsIdStatusCycleDateAndMessage`
- [X] T019 [P] [US1] Ampliar `src/test/java/co/edu/docurural/document/controller/DocumentControllerWebMvcTest.java`: añadir `@MockitoBean DocumentWorkflowService documentWorkflowService` y los casos `submit_returns200_withResponseBody` (`POST /documents/48/submit` con `{"note":"Revisar pág. 2"}`; `jsonPath` de `workflowStatus`, `cycleNumber`, `submittedAt` y `message`), `submit_returns200_whenBodyIsOmitted` (sin contenido; verifica que el servicio recibe `null` como request), `submit_returns400_whenNoteExceeds500Chars` (`"a".repeat(501)`; `verifyNoInteractions(documentWorkflowService)`) y `submit_accepts500CharNote_atLimit`. Añadir también `getById_includesSubmittedAt_whenPresent`

### Implementation for User Story 1

- [X] T020 [US1] Añadir a `src/main/java/co/edu/docurural/document/dto/DocumentDetailResponseDto.java`, como último componente, `@Schema(description = "Fecha y hora del envío a revisión del ciclo en curso. Solo informada si workflowStatus = IN_REVIEW.", nullable = true, example = "2026-11-29T10:15:30") LocalDateTime submittedAt`. Cambiar `toDetailResponse` en `src/main/java/co/edu/docurural/document/mapper/DocumentMapper.java` a `toDetailResponse(Document document, LocalDateTime submittedAt)`, con `@Mapping(target = "submittedAt", source = "submittedAt")` y conservando el resto de mapeos. Actualizar todas sus llamadas (`grep -rn "toDetailResponse" src/main`) (depende de T013)
- [X] T021 [US1] En `src/main/java/co/edu/docurural/document/service/DocumentQueryServiceImpl.java`, inyectar `private final DocumentApprovalEventRepository documentApprovalEventRepository;`. En `findDetailById`, después de `validateAccess`, calcular `LocalDateTime submittedAt`: si `document.getWorkflowStatus() == IN_REVIEW`, obtenerlo con `documentApprovalEventRepository.findFirstByDocumentIdAndCycleNumberAndEventType(document.getId(), document.getCycleNumber(), SUBMITTED).map(DocumentApprovalEvent::getCreatedAt).orElse(null)`; si no, `null` sin consultar. Pasarlo a `toDetailResponse(document, submittedAt)`. Extraer el cálculo a un método privado `currentSubmissionDate(Document)` (research R7, FR-013) (depende de T008, T020)
- [X] T022 [US1] Crear `src/main/java/co/edu/docurural/document/service/DocumentWorkflowServiceImpl.java` (`@Service`, `@RequiredArgsConstructor`, `@Slf4j`), con los colaboradores `final` `DocumentRepository`, `DocumentApprovalEventRepository`, `DocumentAccessValidator`, `DocumentViewerResolver`, `ActivityLogService`, `MessageResolver` y `DocumentMapper`. Implementar `@Transactional submitForReview(id, request, audit)` en este orden: (1) `requireActorUserId(audit)`, que lanza `IllegalArgumentException("audit no puede ser null")` si `audit` es null; (2) `documentRepository.findForUpdateByIdAndStatus(id, DocumentStatus.ACTIVE)`, o `ResourceNotFoundException(messageResolver.get("document.not-found", id))`; (3) `documentAccessValidator.validateAccess(document, audit)`; (4) el chequeo de autoría (lo completa US2, T026; en esta tarea, dejar el método privado `assertCanSubmit(document)` que use `documentViewerResolver.current()`); (5) `document.submitForReview(messageResolver.get("document.workflow.not-draft"))`; (6) `documentRepository.save(document)`; (7) `DocumentApprovalEvent event = documentApprovalEventRepository.save(DocumentApprovalEvent.builder().documentId(id).cycleNumber(document.getCycleNumber()).eventType(SUBMITTED).userId(actorId).comment(normalizeNote(request)).build())`; (8) `activityLogService.record(ActivityAction.SUBMIT_DOC, audit, id, "cycle_number: " + document.getCycleNumber())`; (9) `log.info("Documento enviado a revisión: documentId={} cycleNumber={} submittedBy={}", ...)`, **sin la nota** (Principio IX); (10) `return documentMapper.toSubmitResponse(document, event, messageResolver.get("document.submitted.success"))`. `normalizeNote(SubmitDocumentRequestDto request)` es privado estático: devuelve `null` si `request == null`, si `note` es null o si está en blanco; si no, `note.trim()` (research R8, R9) (depende de T008, T009, T010, T013, T014)
- [X] T023 [US1] Añadir a `src/main/java/co/edu/docurural/document/controller/DocumentController.java` (inyectando `private final DocumentWorkflowService documentWorkflowService;`) el endpoint `@PreAuthorize("hasAnyRole('ADMIN', 'EDITOR')") @PostMapping(value = "/{id}/submit", consumes = MediaType.APPLICATION_JSON_VALUE) public ResponseEntity<SubmitDocumentResponseDto> submit(@PathVariable Long id, @Valid @RequestBody(required = false) SubmitDocumentRequestDto request, HttpServletRequest httpRequest)`, que llama a `documentWorkflowService.submitForReview(id, request, auditContextResolver.resolve(httpRequest))` y devuelve 200. Si `consumes` impide aceptar la petición sin cuerpo y sin `Content-Type` (caso T019), quitar `consumes`. Añadir `log.debug("POST /documents/{}/submit", id)`, `@Operation(summary = "Enviar documento a revisión", description = "HU-35 — Pasa un documento de DRAFT a IN_REVIEW y registra el evento SUBMITTED. Solo el autor o un ADMIN.")` y `@ApiResponses` para 200, 400, 401, 403, 404, 409 y 500 con el mismo patrón de `@Content`/`ApiErrorResponseDto` que `updateMetadata` (contracts/documents-api.md) (depende de T022)

**Checkpoint**: US1 funcional; quickstart §3, escenarios 1, 2, 6 y 7

---

## Phase 4: User Story 2 - Solo el autor o un ADMIN pueden enviar (Priority: P1)

**Goal**: ningún usuario distinto del autor o de un ADMIN envía un documento, aunque pueda verlo. Los documentos invisibles para el usuario se rechazan con la regla única de acceso.

**Independent Test**: quickstart §3, escenarios 4, 5, 6 y 10: los casos de autoría y acceso de `DocumentWorkflowServiceTest` y `DocumentControllerWebMvcTest` en verde.

### Tests for User Story 2 ⚠️

- [X] T024 [P] [US2] Añadir a `src/test/java/co/edu/docurural/document/service/DocumentWorkflowServiceTest.java` los casos `submitForReview_succeeds_whenAdminSubmitsOthersDraft` (`viewerAdmin(1L)` sobre el borrador de `AUTHOR_ID`; el evento registra `userId = 1L`), `submitForReview_throwsForbidden_whenEditorIsNotAuthor` (`viewerEditor(20L)`: `BusinessRuleException` con `BusinessErrorCode.FORBIDDEN` y el mensaje de `document.submit.forbidden`; el documento sigue `DRAFT`; `never()` sobre `documentRepository.save`, `eventRepository.save` y `activityLogService.record`), `submitForReview_throwsForbidden_whenApproverIsNotAuthor` (`viewerApprover(20L)`, mismo resultado) y `submitForReview_propagatesAccessDenied_whenDocumentNotVisible` (`doThrow(new BusinessRuleException(FORBIDDEN, "..."))` sobre `documentAccessValidator.validateAccess`; no consulta el viewer ni guarda nada). Añadir también `submitForReview_checksAccessBeforeAuthorship` con `InOrder`: primero `validateAccess` y después `documentViewerResolver.current()`
- [X] T025 [P] [US2] Añadir a `src/test/java/co/edu/docurural/document/controller/DocumentControllerWebMvcTest.java` el caso `submit_returns403_whenServiceRejectsAuthorship` (el servicio lanza `BusinessRuleException(FORBIDDEN, "No tiene permisos para enviar este documento")`; `jsonPath("$.message")` con ese texto). Comprobar que `submit` lleva `@PreAuthorize("hasAnyRole('ADMIN', 'EDITOR')")` por reflexión, igual que hagan las pruebas existentes de otras reglas de rol si las hay; si no existe ese patrón, documentarlo en la prueba como cubierto por la anotación (en `@WebMvcTest` la seguridad está desactivada)

### Implementation for User Story 2

- [X] T026 [US2] Completar `assertCanSubmit(Document document)` en `src/main/java/co/edu/docurural/document/service/DocumentWorkflowServiceImpl.java`: `DocumentViewer viewer = documentViewerResolver.current();` y, si `!viewer.isAdmin() && !viewer.userId().equals(document.getUploadedBy().getId())`, lanzar `new BusinessRuleException(BusinessErrorCode.FORBIDDEN, messageResolver.get("document.submit.forbidden"))`. Debe invocarse después de `validateAccess` y antes de `document.submitForReview(...)` (research R3, R4; FR-002/FR-003). Comentario: "El permiso de aprobar no autoriza a enviar documentos ajenos (HU-35 criterio 6)" (depende de T022)

**Checkpoint**: US1 + US2 cubren el camino principal y el control de permisos (MVP)

---

## Phase 5: User Story 3 - Envío concurrente o sobre un documento que no está en Borrador (Priority: P2)

**Goal**: los envíos sobre documentos que no están en Borrador, o los que pierden una carrera, se rechazan con 409 sin efectos. Los documentos inexistentes o eliminados responden 404.

**Independent Test**: quickstart §3, escenarios 3, 8, 9 y 11: los casos de estado de `DocumentWorkflowServiceTest` y `DocumentControllerWebMvcTest` en verde.

### Tests for User Story 3 ⚠️

- [X] T027 [P] [US3] Añadir a `src/test/java/co/edu/docurural/document/service/DocumentWorkflowServiceTest.java` `submitForReview_throwsConflict_whenNotDraft` (`@ParameterizedTest` con `documentInReview`, `documentApproved`, `documentArchived` y `documentActive`, que es `NOT_REQUIRED`): `ConflictException` con el mensaje de `document.workflow.not-draft`; `workflowStatus` y `cycleNumber` sin cambios; `never()` sobre `save`, `eventRepository.save` y `activityLogService.record`. Añadir también `submitForReview_throwsNotFound_whenDocumentMissingOrDeleted` (`findForUpdateByIdAndStatus` devuelve `Optional.empty()`: `ResourceNotFoundException`; `verifyNoInteractions(documentAccessValidator)`), `submitForReview_locksRowWithActiveStatus` (verifica `findForUpdateByIdAndStatus(DOCUMENT_ID, DocumentStatus.ACTIVE)` y que nunca se usa `findByIdAndStatus`) y `submitForReview_checksAuthorshipBeforeState` (EDITOR ajeno sobre `documentInReview` → 403, no 409)
- [X] T028 [P] [US3] Añadir a `src/test/java/co/edu/docurural/document/controller/DocumentControllerWebMvcTest.java` `submit_returns409_whenDocumentIsNotDraft` (el servicio lanza `ConflictException("El documento ya no está en borrador. Actualice la pantalla")`; status 409 y `jsonPath("$.message")`) y `submit_returns404_whenDocumentNotFound` (`ResourceNotFoundException`)

### Implementation for User Story 3

- [X] T029 [US3] Revisar `src/main/java/co/edu/docurural/document/service/DocumentWorkflowServiceImpl.java` contra T027: el bloqueo usa `findForUpdateByIdAndStatus` (T009) y el estado se valida solo con `Document.submitForReview` (T010), después de `assertCanSubmit`. Si algún caso de T027 falla, ajustar el orden en `submitForReview` sin duplicar la regla de estado en el servicio (research R2, FR-004/FR-005) (depende de T026)

**Checkpoint**: sin envíos duplicados ni transiciones desde estados inválidos

---

## Phase 6: User Story 4 - Ciclos de revisión numerados (Priority: P2)

**Goal**: cada envío abre el ciclo siguiente: el primero abre el 1 y el reenvío tras una devolución abre N + 1. Los eventos anteriores se conservan.

**Independent Test**: los casos de ciclo de `DocumentWorkflowServiceTest` en verde; quickstart §3, nota final (simulación de reenvío).

### Tests for User Story 4 ⚠️

- [X] T030 [P] [US4] Añadir a `src/test/java/co/edu/docurural/document/service/DocumentWorkflowServiceTest.java` `submitForReview_opensCycleOne_whenFirstSubmission` (`documentDraft` con `cycleNumber = 0` → documento y evento con 1, y el detalle de bitácora `"cycle_number: 1"`), `submitForReview_opensNextCycle_whenResubmittedAfterReturn` (`@ParameterizedTest @ValueSource(ints = {1, 2, 5})` con `documentDraftInCycle(..., n)` → documento, evento, respuesta y bitácora con `n + 1`) y `submitForReview_neverUpdatesOrDeletesExistingEvents` (`verify(eventRepository, times(1)).save(any())` y `verifyNoMoreInteractions(eventRepository)`: solo inserta)

### Implementation for User Story 4

- [X] T031 [US4] Verificar que `Document.submitForReview` (T010) incrementa `cycleNumber` antes de que el servicio construya el evento (T022), de modo que evento, respuesta y bitácora usen el ciclo resultante. Si T030 falla, corregir el orden en `src/main/java/co/edu/docurural/document/service/DocumentWorkflowServiceImpl.java` (FR-008, aclaración Q1) (depende de T022)

**Checkpoint**: todas las historias funcionales y probadas

---

## Phase 7: Polish & Cross-Cutting Concerns

- [X] T032 [P] Actualizar `CHANGELOG.md`, bajo `## [Unreleased]` › `### Added`, con una viñeta: "Añadido el **envío de documentos a revisión** (HU-35): `POST /documents/{id}/submit` pasa un borrador a En revisión (solo el autor o un ADMIN, nota opcional ≤ 500 caracteres), abre un ciclo de revisión numerado, registra el evento `SUBMITTED` en la nueva tabla `document_approval_events` (migración `V7__create_document_approval_events.sql`) y la acción `SUBMIT_DOC` en la bitácora; responde 409 si el documento ya no está en borrador. La ficha del documento añade `submittedAt`." Añadir otra viñeta bajo `### Changed`: "Enmendada la constitución a 1.1.0: `DocumentWorkflowService` se suma al reparto CQRS del módulo `document`."
- [X] T033 [P] En `CLAUDE.md`, sección "Módulo `document` — reparto CQRS": añadir a la tabla la fila `DocumentWorkflowService` | "Transiciones del flujo de aprobación: `submitForReview` (HU-35); approve, return y archive llegarán con HU-37 a HU-39. Bloquea la fila (`findForUpdateByIdAndStatus`) y registra cada paso en `document_approval_events`". Añadir también un párrafo que diga que los eventos del flujo son solo de adición, guardan `userId` como `Long` (sin `@ManyToOne`) y no se escriben con `REQUIRES_NEW`. En la lista de fixtures, añadir `documentDraftInCycle(...)`, `submitDocumentRequest(note)` y `approvalEventSubmitted(...)`
- [X] T034 [P] Alinear la documentación técnica: `docs/api-rest.md` (endpoint `POST /documents/{id}/submit` con cuerpo, respuesta y tabla de errores de contracts/documents-api.md, y el campo `submittedAt` en `GET /documents/{id}`); `docs/modelo-datos.md` (tabla `document_approval_events` con columnas, CHECK e índices de data-model.md, y la acción `SUBMIT_DOC`); `docs/seguridad.md` (regla de envío: rol ADMIN/EDITOR, acceso HU-29/HU-42 y autoría; el permiso de aprobar no autoriza a enviar)
- [X] T035 Ejecutar `./mvnw clean verify` en la raíz y confirmar que está en verde con JaCoCo ≥80% líneas y ≥65% ramas, sin exclusiones nuevas en `pom.xml`. Si la cobertura de ramas de `DocumentWorkflowServiceImpl` o `DocumentQueryServiceImpl` baja del umbral, completar las pruebas de T016, T017, T024, T027 y T030 en lugar de añadir exclusiones
- [X] T036 Ejecutar quickstart §2 (V7 aplicada; tabla vacía con 3 índices) y §3 (escenarios 1–11) contra `./mvnw spring-boot:run` con perfil local, y anotar en la descripción del PR cualquier desviación. Incluir en el PR: la enmienda 1.1.0 (commit propio), las desviaciones de Complexity Tracking del plan y la condición de despliegue (no pasar a producción antes de HU-37, HU-38 y HU-40)

---

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (Phase 1)**: sin dependencias. T002 (enmienda) va en un commit propio, antes de cualquier código
- **Foundational (Phase 2)**: depende de Setup; BLOQUEA todas las historias
- **US1 (Phase 3)**: depende de Phase 2. Crea `DocumentWorkflowServiceImpl` y el endpoint, que son la base de US2, US3 y US4
- **US2 (Phase 4)**: depende de T022 (US1)
- **US3 (Phase 5)**: depende de T026 (US2), porque prueba que la autoría se valida antes que el estado
- **US4 (Phase 6)**: depende de T022 (US1); es independiente de US2 y US3
- **Polish (Phase 7)**: tras todas las historias

### Within Each User Story

- Pruebas primero (deben fallar o no compilar), luego implementación
- DTO/mapper → servicio → controlador

### Parallel Opportunities

- Phase 2: T003, T004, T005, T006, T009, T010, T011 y T012 en paralelo; luego T007 → T008 y T013 → T014; T015 tras T007 y T011
- US1: T016, T017, T018 y T019 en paralelo; luego T020 → T021, y T022 → T023
- US2: T024 y T025 en paralelo
- US3: T027 y T028 en paralelo
- US4 puede avanzar en paralelo a US2/US3 una vez terminada T022
- Polish: T032, T033 y T034 en paralelo

---

## Parallel Example: User Story 1

```text
Task: "T016 Crear DocumentWorkflowServiceTest (camino feliz, nota, evento, bitácora, respuesta)"
Task: "T017 Ampliar DocumentQueryServiceTest con submittedAt"
Task: "T018 Ampliar DocumentMapperTest con submittedAt y toSubmitResponse"
Task: "T019 Ampliar DocumentControllerWebMvcTest con POST /documents/{id}/submit"
```

---

## Implementation Strategy

### MVP First (User Story 1 + 2)

1. Phase 1 (incluida la enmienda en su propio commit) y Phase 2
2. Phase 3 (US1) y Phase 4 (US2): el autor o un ADMIN envían, nadie más puede hacerlo, y queda constancia
3. **STOP y VALIDAR**: quickstart §3, escenarios 1, 2 y 4–7, y 10

### Incremental Delivery

1. + US3 (conflictos y concurrencia) → escenarios 3, 8, 9 y 11
2. + US4 (ciclos) → pruebas de reenvío
3. Polish y `verify`

---

## Notes

- Condición de despliegue: HU-33, HU-35, HU-37, HU-38 y HU-40 forman una unidad (sección 9.3 del documento de HU). Esta rama no pasa a producción antes que HU-37, HU-38 y HU-40.
- No añadir bloqueos de edición ni de eliminación para `IN_REVIEW`: corresponden a HU-40 (aclaración Q2).
- La ficha no expone la nota del autor ni otros eventos: eso es de HU-41 (aclaración Q3).
- Registrar en el PR: la sexta interfaz CQRS con enmienda 1.1.0, el bloqueo pesimista y el colaborador nuevo de `DocumentQueryServiceImpl` (plan, Complexity Tracking).
