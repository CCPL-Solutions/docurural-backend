---

description: "Lista de tareas del indicador canApprove en la ficha del documento (ajuste de HU-37/HU-38)"
---

# Tasks: Indicador "puede aprobar" en la ficha del documento

**Input**: Documentos de diseño en `/specs/008-can-approve-indicator/`

**Prerequisites**: plan.md, spec.md, research.md, data-model.md, contracts/documents-api.md, quickstart.md

**Tests**: INCLUIDAS. La spec (requisito 7 del input) enumera la matriz mínima de pruebas, y la constitución (Principios IV y V) exige pruebas por capa, fixtures de `TestFixtures` y cobertura JaCoCo ≥80 % líneas / ≥65 % ramas.

**Organization**: tareas agrupadas por historia de usuario. Todo el código vive en el módulo `document` (`src/main/java/co/edu/docurural/document/`). **Sin clases nuevas de producción, sin migraciones, sin claves i18n y sin endpoints nuevos.** Las rutas llevan el context-path `/api`.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: se puede ejecutar en paralelo (archivos distintos, sin dependencias pendientes)
- **[Story]**: historia a la que pertenece (US1..US4)
- Nombres de prueba: `<accion>_<contexto>_<resultado>`. Los objetos de dominio se construyen solo con los builders de `TestFixtures` (`documentInReview/Draft/Approved/Archived(id, category, author)`, `documentActive(id, category, author, SensitivityLevel)`, `viewerAdmin/Editor/Approver/AdminApprover/Reader(id)`).

## Path Conventions

- Producción: `src/main/java/co/edu/docurural/document/...`
- Pruebas: `src/test/java/co/edu/docurural/document/...`; fixtures en `src/test/java/co/edu/docurural/support/TestFixtures.java`

---

## Phase 1: Setup

**Purpose**: confirmar el punto de partida

- [X] T001 Confirmar que la línea base está en verde con `./mvnw clean verify` en la raíz. Confirmar también que existen `Document.approve(String)` y `Document.returnToAuthor(String)` con la guarda `this.workflowStatus != DocumentWorkflowStatus.IN_REVIEW`, `DocumentWorkflowServiceImpl.assertCanResolveReview` con la comparación `viewer.userId().equals(document.getUploadedBy().getId())`, `DocumentViewer.canSeeSensitivity`/`activeApprover`, y que `DocumentQueryServiceImpl` ya inyecta `DocumentViewerResolver` (research R1, R2)

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: extraer las piezas compartidas de la regla y definir el predicado y el campo que todas las historias necesitan

**⚠️ CRITICAL**: ninguna historia puede empezar hasta terminar esta fase

- [X] T002 [P] En `src/main/java/co/edu/docurural/document/entity/Document.java`, añadir `public boolean isInReview()` = `this.workflowStatus == DocumentWorkflowStatus.IN_REVIEW`, con Javadoc "En revisión: el único estado que se puede aprobar o devolver (HU-37/HU-38)". Cambiar la guarda de `approve(String)` y de `returnToAuthor(String)` de `this.workflowStatus != DocumentWorkflowStatus.IN_REVIEW` a `!isInReview()`. Sin cambios de comportamiento: mismo `ConflictException` y mismo mensaje (research R1)
- [X] T003 En `src/main/java/co/edu/docurural/document/service/DocumentViewer.java`, añadir (a) `public boolean isAuthorOf(Document document)` = `userId.equals(document.getUploadedBy().getId())`, Javadoc "D-03: nadie aprueba ni devuelve un documento que cargó, aunque tenga el permiso"; y (b) `public boolean canResolveReviewOf(Document document)` = `document.isInReview() && canSeeSensitivity(document.getSensitivityLevel()) && activeApprover && !isAuthorOf(document)`, Javadoc "Si el usuario puede aprobar o devolver el documento ahora mismo (HU-37/HU-38, criterio 1). Combina las mismas piezas que comprueban las transiciones —sensibilidad (HU-29, vía DocumentAccessValidator), permiso vigente, autoría y estado—, así que no puede divergir de ellas. Puro: no lanza ni registra nada. La visibilidad por estado (canSeeWorkflowOf) no se repite: un aprobador activo ve todos los no oficiales". Importar `co.edu.docurural.document.entity.Document` (depende de T002)
- [X] T004 Refactor sin cambio de comportamiento en `src/main/java/co/edu/docurural/document/service/DocumentWorkflowServiceImpl.java`: en `assertCanResolveReview`, reemplazar `viewer.userId().equals(document.getUploadedBy().getId())` por `viewer.isAuthorOf(document)`. Mantener el orden (primero `activeApprover`, luego autoría) y los mensajes `document.approve.forbidden` / `document.approve.own-document`. Las pruebas existentes de `DocumentWorkflowServiceTest` deben seguir en verde (depende de T003)
- [X] T005 [P] En `src/main/java/co/edu/docurural/document/dto/DocumentDetailResponseDto.java`, añadir al final, después de `submittedAt`, el componente `boolean canApprove` (primitivo: **nunca null**) con `@Schema(description = "true si el usuario autenticado puede aprobar o devolver el documento en este momento: el documento está IN_REVIEW; el usuario está activo, es ADMIN o EDITOR y tiene permiso de aprobar (leído de la base en cada consulta); no es quien lo cargó; y, si es RESTRICTED o CONFIDENTIAL, es ADMIN. En cualquier otro caso, false.", requiredMode = Schema.RequiredMode.REQUIRED, example = "true")` (data-model.md, contracts/documents-api.md)
- [X] T006 En `src/main/java/co/edu/docurural/document/mapper/DocumentMapper.java`, cambiar la firma a `public abstract DocumentDetailResponseDto toDetailResponse(Document document, LocalDateTime submittedAt, boolean canApprove)` y añadir `@Mapping(target = "canApprove", source = "canApprove")`. Actualizar la única llamada de producción en `DocumentQueryServiceImpl.findDetailById` pasando `false` provisionalmente (T011 la sustituye) para que compile (depende de T005)
- [X] T007 Ajustar las pruebas existentes al nuevo componente y la nueva firma para que compilen sin cambiar lo que verifican: en `src/test/java/co/edu/docurural/document/mapper/DocumentMapperTest.java`, las llamadas `mapper.toDetailResponse(doc, x)` pasan a `mapper.toDetailResponse(doc, x, false)`; en `src/test/java/co/edu/docurural/document/controller/DocumentControllerWebMvcTest.java`, las tres construcciones `new DocumentDetailResponseDto(...)` (tests `getById_returns200WithDetail_whenDocumentActive`, `getById_returnsWorkflowStatus_whenDocumentIsDraft`, `getById_includesSubmittedAt_whenPresent`) añaden `false` como último argumento (depende de T005, T006)

**Checkpoint**: `./mvnw test` en verde; el predicado existe y las transiciones usan sus mismas piezas; la ficha devuelve `canApprove: false` siempre

---

## Phase 3: User Story 1 - El aprobador ve en la ficha si puede aprobar o devolver (Priority: P1) 🎯 MVP

**Goal**: la ficha devuelve `canApprove = true` para un aprobador activo distinto del autor (y ADMIN aprobador en RESTRICTED/CONFIDENTIAL), y en ese caso aprobar/devolver no se rechazan

**Independent Test**: con un documento IN_REVIEW de un EDITOR A, `findDetailById` con `viewerApprover(B)` devuelve `canApprove = true`; `GET /documents/{id}` serializa `"canApprove": true`

### Tests for User Story 1

- [X] T008 [P] [US1] En `src/test/java/co/edu/docurural/document/service/DocumentViewerTest.java`, añadir: `canResolveReviewOf_returnsTrue_whenEditorApproverIsNotAuthorAndDocumentInReview` (`viewerApprover(2L)`, `documentInReview(…, userEditor(1L))`); `canResolveReviewOf_returnsTrue_whenAdminApproverAndDocumentRestricted` y `…_whenAdminApproverAndDocumentConfidential` (`viewerAdminApprover(2L)`, documento IN_REVIEW con sensibilidad `RESTRICTED`/`CONFIDENTIAL` vía `documentActive(…, SensitivityLevel)` + `setWorkflowStatus(IN_REVIEW)`); `isAuthorOf_returnsTrue_whenViewerUploadedDocument` e `isAuthorOf_returnsFalse_whenOtherUser`
- [X] T009 [P] [US1] En `src/test/java/co/edu/docurural/document/service/DocumentQueryServiceTest.java`, añadir `findDetailById_returnsCanApproveTrue_whenApproverIsNotAuthorAndDocumentInReview` (stub `documentViewerResolver.current()` → `viewerApprover(OTHER_ID)`, documento `documentInReview` de otro autor) y `findDetailById_returnsCanApproveTrue_whenAdminApproverAndDocumentRestricted` (`viewerAdminApprover`, documento IN_REVIEW RESTRICTED); comprobar `response.canApprove()` y que `documentAccessValidator.validateAccess` se invoca antes que `documentViewerResolver.current()` para el indicador (`InOrder`)
- [X] T010 [P] [US1] En `src/test/java/co/edu/docurural/document/controller/DocumentControllerWebMvcTest.java`, añadir `getById_includesCanApprove_whenTrue`: el servicio simulado devuelve un `DocumentDetailResponseDto` con `canApprove = true` y se verifica `jsonPath("$.canApprove").value(true)`; y en `getById_returns200WithDetail_whenDocumentActive` añadir `jsonPath("$.canApprove").value(false)`

### Implementation for User Story 1

- [X] T011 [US1] En `src/main/java/co/edu/docurural/document/service/DocumentQueryServiceImpl.java`, en `findDetailById`, después de `documentAccessValidator.validateAccess(document, audit)`, calcular `boolean canApprove = documentViewerResolver.current().canResolveReviewOf(document);` y pasarlo a `documentMapper.toDetailResponse(document, currentSubmissionDate(document), canApprove)` (sustituye el `false` provisional de T006). Comentario breve: "Después del control de acceso: si no puede ver el documento, el 403 y su ACCESS_DENIED ocurren antes y el indicador no se calcula". Sin nuevos colaboradores (research R2) (depende de T003, T006)

**Checkpoint**: T008–T010 en verde

---

## Phase 4: User Story 2 - Nadie ve el indicador en verdadero si la acción se va a rechazar (Priority: P1)

**Goal**: el indicador es `false` en todos los casos en que aprobar o devolver se rechazaría, y esa equivalencia queda vigilada por una prueba

**Independent Test**: la matriz de la tabla de verdad (data-model.md) da `false` en cada caso negativo; la prueba de coherencia pasa para toda la matriz

### Tests for User Story 2

- [X] T012 [P] [US2] En `src/test/java/co/edu/docurural/document/service/DocumentViewerTest.java`, añadir casos `false`: `canResolveReviewOf_returnsFalse_whenApproverIsAuthor` (EDITOR aprobador y ADMIN aprobador autores, incluido un documento RESTRICTED con `viewerAdminApprover` autor); `…_whenAdminWithoutPermission` (`viewerAdmin`); `…_whenEditorWithoutPermission` (`viewerEditor`); `…_whenReader` (`viewerReader`); `…_whenEditorApproverAndDocumentRestricted`; y un `@ParameterizedTest @EnumSource(value = DocumentWorkflowStatus.class, names = {"NOT_REQUIRED", "DRAFT", "APPROVED", "ARCHIVED"})` `canResolveReviewOf_returnsFalse_whenDocumentNotInReview` con `viewerAdminApprover` no autor
- [X] T013 [P] [US2] En `src/test/java/co/edu/docurural/document/service/DocumentQueryServiceTest.java`, añadir `findDetailById_returnsCanApproveFalse_whenViewerIsAuthorApprover`, `…_whenAdminWithoutPermission`, `…_whenEditorWithoutPermission`, `…_whenReader` (documento oficial visible, p. ej. `documentApproved`) y un `@ParameterizedTest` `findDetailById_returnsCanApproveFalse_whenDocumentNotInReview` sobre `NOT_REQUIRED`, `DRAFT`, `APPROVED`, `ARCHIVED` con `viewerAdminApprover` no autor
- [X] T014 [US2] En `src/test/java/co/edu/docurural/document/service/DocumentWorkflowServiceTest.java`, añadir la prueba de coherencia (research R4) `canResolveReviewOf_matchesApproveAndReturnOutcome_forEveryViewerAndDocument`: `@ParameterizedTest @MethodSource` que genere el producto de visores {`viewerReader`, `viewerEditor`, `viewerAdmin`, `viewerApprover`, `viewerAdminApprover`} × {autor, no autor} × estados {los cinco de `DocumentWorkflowStatus`} × sensibilidades {`INTERNAL`, `RESTRICTED`, `CONFIDENTIAL`}. Para cada caso, construir localmente `new DocumentAccessValidator(activityLogService, messageResolver, documentViewerResolver)` **real** y un `DocumentWorkflowServiceImpl` con ese validador y los mocks existentes; stub `findForUpdateByIdAndStatus` → el documento y `documentViewerResolver.current()` → el visor; `expected = viewer.canResolveReviewOf(document)`; verificar que `approve(id, approveDocumentRequest(null), AUDIT)` no lanza si `expected` y lanza `BusinessRuleException` o `ConflictException` si no; repetir con una copia fresca del documento para `returnToAuthor(id, returnDocumentRequest("Observaciones de prueba válidas"), AUDIT)`. El READER no pasa por la autorización de controlador en esta prueba: su `false` se cumple porque `activeApprover` es `false` (sin cambios en `@PreAuthorize`) (depende de T003, T004)

**Checkpoint**: T012–T014 en verde; cualquier divergencia futura entre el indicador y las transiciones rompe T014

---

## Phase 5: User Story 3 - El indicador refleja el permiso vigente, no el de la sesión (Priority: P1)

**Goal**: retirar el permiso o desactivar al usuario se refleja en la siguiente consulta de la ficha

**Independent Test**: dos consultas seguidas de `findDetailById` con el mismo principal; entre ambas `documentViewerResolver.current()` pasa de `viewerApprover` a `viewerEditor` (permiso retirado): `true` → `false`

### Tests for User Story 3

- [X] T015 [P] [US3] En `src/test/java/co/edu/docurural/document/service/DocumentQueryServiceTest.java`, añadir `findDetailById_returnsCanApproveFalse_whenPermissionRevokedWithValidSession`: `when(documentViewerResolver.current()).thenReturn(viewerApprover(OTHER_ID), viewerApprover(OTHER_ID), viewerEditor(OTHER_ID), viewerEditor(OTHER_ID))` (o el número de llamadas que corresponda: validador real o simulado), primera consulta `canApprove = true`, segunda `false`. Añadir `findDetailById_returnsCanApproveFalse_whenUserDeactivated` con un visor `activeApprover = false` y comentario: "Un usuario inactivo no llega aquí (JwtAuthenticationFilter lo rechaza); si llegara, isActiveApprover exige ACTIVE" (research R5)
- [X] T016 [P] [US3] En `src/test/java/co/edu/docurural/document/service/DocumentViewerResolverTest.java`, confirmar que existe (o añadir) `current_returnsNotActiveApprover_whenUserServiceReportsFalse` para ADMIN y EDITOR, y `current_doesNotQueryApprover_whenReader`, de modo que el permiso se lee de `UserService.isActiveApprover` en cada llamada y no del principal

### Implementation for User Story 3

- [X] T017 [US3] Sin código nuevo: verificar que `DocumentQueryServiceImpl.findDetailById` (T011) obtiene el visor con `documentViewerResolver.current()` en cada llamada y no lo cachea en un campo ni lo lee del JWT. Si T015 y T016 pasan, la historia está cubierta

**Checkpoint**: T015–T016 en verde

---

## Phase 6: User Story 4 - La ficha no cambia en nada más (Priority: P2)

**Goal**: cambio aditivo: siempre presente, sin bitácora adicional, sin cambios en acceso, listado, búsqueda ni dashboard

**Independent Test**: `ACCESS_DENIED` se registra una sola vez en un acceso denegado y nunca en un acceso permitido; el listado no expone `canApprove`

### Tests for User Story 4

- [X] T018 [P] [US4] En `src/test/java/co/edu/docurural/document/service/DocumentQueryServiceTest.java`, añadir `findDetailById_doesNotRecordActivity_whenComputingCanApprove` (aprobador con `canApprove = true` y lector con `false`: `verify(activityLogService, never()).record(any(), any(), any(), anyString())`) y `findDetailById_doesNotComputeCanApprove_whenAccessDenied`: `doThrow(BusinessRuleException)` en `documentAccessValidator.validateAccess`, se verifica que la excepción se propaga sin cambios y que `documentMapper.toDetailResponse` no se invoca
- [X] T019 [P] [US4] En `src/test/java/co/edu/docurural/document/controller/DocumentControllerWebMvcTest.java`, añadir `list_doesNotExposeCanApprove` (`GET /documents`: `jsonPath("$.content[0].canApprove").doesNotExist()`) y comprobar que `getById_returns403_*`/`getById_returns404_whenDocumentNotFound` no cambian
- [X] T020 [P] [US4] En `src/test/java/co/edu/docurural/document/mapper/DocumentMapperTest.java`, añadir `toDetailResponse_mapsCanApprove_whenTrue` y `toDetailResponse_mapsCanApprove_whenFalse`, verificando que el resto de campos coincide con `toDetailResponse_mapsAllFields_whenDocumentValid`

### Implementation for User Story 4

- [X] T021 [US4] Sin código nuevo: verificar que `DocumentSummaryResponseDto`, `DocumentSearchService`, `DocumentQueryService.findRecentVisible` y los DTO del dashboard no se modificaron (`git diff --stat` solo muestra los archivos del plan)

**Checkpoint**: T018–T020 en verde

---

## Phase 7: Polish & Cross-Cutting Concerns

- [X] T022 [P] En `CHANGELOG.md`, bajo `## [1.2.0] - YYYY-MM-DD` → `### Added`, después de la entrada de HU-38: "- Añadido el indicador `canApprove` en la ficha del documento (`GET /documents/{id}`), ajuste de HU-37/HU-38 (criterio 1): `true` solo si el documento está `IN_REVIEW`, el usuario es un aprobador activo (ADMIN o EDITOR con `canApprove`, leído de la base en cada consulta) distinto del autor y, en documentos `RESTRICTED`/`CONFIDENTIAL`, ADMIN. Sale de las mismas reglas que aprobar y devolver; siempre presente, sin cambios en el acceso, la bitácora, el listado ni la búsqueda."
- [X] T023 [P] En `docs/api-rest.md`, sección Documentos, junto a la viñeta de `submittedAt` (HU-35) o al final de la de devolución (HU-38): "`GET /documents/{id}` añade `canApprove` (boolean, siempre presente): si el usuario puede aprobar o devolver el documento ahora mismo, con las mismas condiciones que `POST /approve` y `POST /return`. El cliente lo usa para mostrar los botones; el backend sigue validando cada acción (409 si otro aprobador se adelantó). No aparece en el listado, la búsqueda ni el dashboard." (contracts/documents-api.md)
- [X] T024 [P] En `CLAUDE.md`, en el párrafo de `DocumentWorkflowService`/visibilidad del módulo `document`, añadir: "`DocumentViewer.canResolveReviewOf(document)` es la regla de 'puede aprobar o devolver' que expone la ficha (`canApprove`); se construye con `isAuthorOf`, `activeApprover`, `canSeeSensitivity` y `Document.isInReview()`, las mismas piezas que usan `approve` y `returnToAuthor`. No duplicar esas condiciones en otro sitio."
- [X] T025 Ejecutar `./mvnw clean verify` en la raíz: todo en verde y umbrales JaCoCo (≥80 % líneas, ≥65 % ramas) cumplidos
- [ ] T026 Ejecutar la validación manual de `specs/008-can-approve-indicator/quickstart.md` (pasos 1–11) y marcar el resultado

---

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (Phase 1)**: sin dependencias
- **Foundational (Phase 2)**: depende de Setup; bloquea todas las historias
- **US1 (Phase 3)**: depende de Phase 2; contiene la única tarea de producción con lógica nueva (T011)
- **US2, US3, US4 (Phases 4–6)**: dependen de Phase 2; sus pruebas de servicio de ficha (T013, T015, T018) necesitan T011 para pasar
- **Polish (Phase 7)**: depende de todas las historias

### Within Phase 2

- T002 y T005 en paralelo → T003 tras T002 → T004 tras T003; T006 tras T005 → T007 tras T006

### Parallel Opportunities

- Phase 2: T002 ∥ T005
- US1: T008, T009 y T010 en paralelo; luego T011
- US2: T012 ∥ T013; T014 tras T004
- US3: T015 ∥ T016
- US4: T018, T019 y T020 en paralelo
- Polish: T022, T023 y T024 en paralelo

---

## Parallel Example: User Story 1

```text
Task: "T008 Ampliar DocumentViewerTest con los casos true de canResolveReviewOf"
Task: "T009 Ampliar DocumentQueryServiceTest con canApprove = true"
Task: "T010 Ampliar DocumentControllerWebMvcTest con $.canApprove"
```

---

## Implementation Strategy

### MVP First (User Stories 1–3)

1. Phase 1 y Phase 2
2. Phase 3 (US1): el indicador se calcula y se expone
3. Phases 4 y 5 (US2, US3): casos `false` y coherencia con las transiciones; permiso vigente
4. **STOP y VALIDAR**: quickstart pasos 1–9

US1 sola no debe integrarse: un indicador verdadero sin la prueba de coherencia (T014) no garantiza FR-004.

### Incremental Delivery

1. + US4 (sin bitácora, aditivo) → quickstart pasos 10–11
2. Polish y `verify`

---

## Notes

- Fuera de alcance: login, JWT, endpoint `/me`, indicadores de enviar/archivar/editar y cualquier cambio en `POST /approve` y `POST /return`.
- No se añaden mensajes, códigos de error ni migraciones.
- El refactor de T002/T004 no debe cambiar ninguna prueba existente de `DocumentWorkflowServiceTest`: si alguna falla, el refactor cambió comportamiento.
