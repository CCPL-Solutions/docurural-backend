---

description: "Lista de tareas para HU-42, visibilidad de documentos según el estado del flujo"
---

# Tasks: Visibilidad de documentos según el estado del flujo (HU-42)

**Input**: Documentos de diseño en `/specs/004-workflow-visibility/`

**Prerequisites**: plan.md, spec.md, research.md, data-model.md, contracts/documents-api.md, quickstart.md

**Tests**: INCLUIDAS. No son opcionales: la constitución (Principios IV y V) exige pruebas por capa, fixtures de `TestFixtures` y cobertura JaCoCo ≥80% líneas / ≥65% ramas.

**Organization**: Tareas agrupadas por historia de usuario. El código vive en `document` (`src/main/java/co/edu/docurural/document/`) y `dashboard`; `document` consume `UserService.isActiveApprover` (HU-32). Clases de producción nuevas: `DocumentViewer`, `DocumentViewerResolver`, `DocumentSearchFiltersDto`, `DocumentPageRequestDto`. Sin endpoints nuevos.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: se puede ejecutar en paralelo (archivos distintos, sin dependencias pendientes)
- **[Story]**: historia a la que pertenece (US1..US6)
- Nombres de prueba: `<accion>_<contexto>_<resultado>`; objetos de dominio solo con builders de `TestFixtures`

## Path Conventions

- Producción: `src/main/java/co/edu/docurural/{document,dashboard}/...`
- Recursos: `src/main/resources/`
- Pruebas: `src/test/java/co/edu/docurural/{document,dashboard}/...`, fixtures en `src/test/java/co/edu/docurural/support/TestFixtures.java`

---

## Phase 1: Setup

**Purpose**: verificar el punto de partida

- [X] T001 Confirmar línea base verde con `./mvnw clean verify` en la raíz, y confirmar que `src/main/java/co/edu/docurural/user/service/UserService.java` expone `boolean isActiveApprover(Long userId)` (activo + `can_approve` + rol ≠ READER) y que `UserServiceImpl` no depende de ninguna clase del paquete `document` (research R2: sin ciclo)

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: migración, regla de visibilidad, resolución del viewer, predicado único y fixtures que TODAS las historias necesitan

**⚠️ CRITICAL**: ninguna historia puede empezar hasta terminar esta fase

- [X] T002 [P] Crear `src/main/resources/db/migration/V6__reset_migrated_documents_to_not_required.sql` (NO tocar V1–V5) con el comentario `-- HU-42 / D-08 (v1.1): los documentos que V5 pasó a APPROVED vuelven a NOT_REQUIRED. Válido solo mientras no exista la aprobación (HU-37): todo APPROVED proviene de V5.` y la sentencia `UPDATE documents SET workflow_status = 'NOT_REQUIRED' WHERE workflow_status = 'APPROVED';` (research R6)
- [X] T003 [P] Ampliar `src/main/java/co/edu/docurural/document/enums/DocumentWorkflowStatus.java`: `public static final Set<DocumentWorkflowStatus> OFFICIAL = Collections.unmodifiableSet(EnumSet.of(NOT_REQUIRED, APPROVED, ARCHIVED));` (constante declarada tras los valores), `public boolean isOfficial()` (`OFFICIAL.contains(this)`) y `public static Optional<DocumentWorkflowStatus> parse(String value)` que devuelve `Optional.empty()` si `value` es `null`/blank o no coincide con ningún nombre (comparación `equalsIgnoreCase` tras `trim()`), sin lanzar excepción (data-model.md)
- [X] T004 [P] Crear `src/main/java/co/edu/docurural/document/service/DocumentViewer.java`: `public record DocumentViewer(Long userId, UserRole role, boolean activeApprover)`, con validación en el constructor compacto (`Objects.requireNonNull(userId)`, `Objects.requireNonNull(role)`) y los métodos exactos de data-model.md: `isAdmin()` = `role == ADMIN`; `canSeeSensitivity(SensitivityLevel level)` = `isAdmin() || level == INTERNAL`; `canSeeAllUnofficial()` = `isAdmin() || activeApprover`; `canSeeWorkflowOf(DocumentWorkflowStatus status, Long authorId)` = `status.isOfficial() || canSeeAllUnofficial() || userId.equals(authorId)`; `List<DocumentWorkflowStatus> visibleWorkflowStatuses()` = `role == READER ? OFFICIAL en orden del enum : todos los valores en orden del enum`. Javadoc del record: "Regla única de visibilidad de documentos (HU-29 + HU-42)" (depende de T003)
- [X] T005 Crear `src/main/java/co/edu/docurural/document/service/DocumentViewerResolver.java` (`@Component`, `@RequiredArgsConstructor`, colaborador `private final UserService userService;`) con `public DocumentViewer current()`: lee `SecurityContextHolder.getContext().getAuthentication()`; si es `null` o su principal no es `CustomUserPrincipal` lanza `IllegalStateException("No hay un usuario autenticado")`; si el rol es `EDITOR` llama a `userService.isActiveApprover(principal.getId())`, para `ADMIN` y `READER` usa `false` sin consultar (research R2). Comentario explicando por qué `can_approve` se lee de la base y no del JWT (HU-32) (depende de T004)
- [X] T006 Añadir en `src/main/java/co/edu/docurural/document/repository/DocumentSpecifications.java` (depende de T003, T004): `public static Specification<Document> visibleTo(DocumentViewer viewer)` que devuelve `null` si `viewer.isAdmin()`; si `viewer.canSeeAllUnofficial()` devuelve solo `sensitivityLevel = INTERNAL`; en otro caso `sensitivityLevel = INTERNAL AND (workflowStatus IN DocumentWorkflowStatus.OFFICIAL OR uploadedBy.id = viewer.userId())` (research R1, tabla de data-model.md); y `public static Specification<Document> workflowStatusEquals(DocumentWorkflowStatus status)` que devuelve `null` si `status == null`. Eliminar `sensitivityLevelEquals` si tras el cambio de la búsqueda (T016) queda sin usos
- [X] T007 [P] Crear los DTO internos (sin sufijo `RequestDto`, sin anotaciones de validación) `src/main/java/co/edu/docurural/document/dto/DocumentSearchFiltersDto.java` = `record DocumentSearchFiltersDto(String q, Long categoryId, String responsibleArea, LocalDate dateFrom, LocalDate dateTo, Long uploadedBy, String workflowStatus)` y `src/main/java/co/edu/docurural/document/dto/DocumentPageRequestDto.java` = `record DocumentPageRequestDto(Integer page, Integer size, String sortBy, String sortDir)`, cada uno con Javadoc de una línea (research R3)
- [X] T008 [P] Añadir `String workflowStatus` con `@Schema(description = "Estado del documento en el flujo de aprobación", example = "DRAFT", allowableValues = {"NOT_REQUIRED", "DRAFT", "IN_REVIEW", "APPROVED", "ARCHIVED"})` al final de `src/main/java/co/edu/docurural/document/dto/DocumentSummaryResponseDto.java`, y el mapeo `@Mapping(target = "workflowStatus", expression = "java(document.getWorkflowStatus() != null ? document.getWorkflowStatus().name() : null)")` en `toSummary` de `src/main/java/co/edu/docurural/document/mapper/DocumentMapper.java` (mismo patrón que `sensitivityLevel`)
- [X] T009 [P] En `src/test/java/co/edu/docurural/support/TestFixtures.java` añadir `documentInReview(Long id, Category category, User uploadedBy)` (como `documentDraft` pero con `DocumentWorkflowStatus.IN_REVIEW`), `documentApproved(...)` y `documentArchived(...)` con la misma forma, y los helpers `viewerAdmin(Long id)`, `viewerEditor(Long id)`, `viewerApprover(Long id)` (EDITOR con `activeApprover = true`) y `viewerReader(Long id)` que devuelven `DocumentViewer` (depende de T004)
- [X] T010 [P] Crear `src/test/java/co/edu/docurural/document/service/DocumentViewerTest.java` con la matriz completa de data-model.md: para ADMIN, EDITOR aprobador, EDITOR y READER × {INTERNAL, RESTRICTED, CONFIDENTIAL} en `canSeeSensitivity`, y × {cinco estados} × {autor propio, ajeno} en `canSeeWorkflowOf` (usar `@ParameterizedTest` + `@MethodSource`); más `visibleWorkflowStatuses_returnsOfficialOnly_whenReader` y `visibleWorkflowStatuses_returnsAllFive_whenEditor`; y en `DocumentWorkflowStatus`: `parse_returnsStatus_whenCaseDiffers`, `parse_returnsEmpty_whenUnknown`, `parse_returnsEmpty_whenBlank` (depende de T004, T009)
- [X] T011 [P] Crear `src/test/java/co/edu/docurural/document/service/DocumentViewerResolverTest.java` (`MockitoExtension`, `@Mock UserService`, `SecurityContext` mockeado como en `DocumentAccessValidatorTest`): `current_queriesApproverFlag_whenEditor`, `current_doesNotQueryUserService_whenAdmin`, `current_doesNotQueryUserService_whenReader`, `current_throwsIllegalState_whenNoAuthentication`, `current_throwsIllegalState_whenPrincipalIsNotCustomUserPrincipal` (depende de T005)
- [X] T012 [P] Crear `src/test/java/co/edu/docurural/document/repository/DocumentSpecificationsTest.java` que invoque `toPredicate` con `Root`, `CriteriaQuery` y `CriteriaBuilder` mockeados (`RETURNS_DEEP_STUBS` donde haga falta) para verificar: `visibleTo_returnsNull_whenAdmin`, `visibleTo_onlyFiltersSensitivity_whenApprover` (`cb.equal(..., INTERNAL)` y nunca `cb.or`), `visibleTo_filtersSensitivityAndWorkflowOrAuthor_whenEditor` (`cb.or` con `in(OFFICIAL)` y `equal(uploadedBy.id, userId)`), `workflowStatusEquals_returnsNull_whenStatusNull` (depende de T006)

**Checkpoint**: regla, viewer, predicado y fixtures listos y probados; las historias pueden empezar

---

## Phase 3: User Story 1 - Los borradores y documentos en revisión no circulan fuera de quienes deben verlos (Priority: P1) 🎯 MVP

**Goal**: listado, búsqueda y dashboard excluyen silenciosamente los DRAFT/IN_REVIEW ajenos para EDITOR sin permiso y READER.

**Independent Test**: con un borrador del editor A, listado/búsqueda/dashboard como READER y como editor B no lo incluyen ni en resultados ni en totales.

### Tests for User Story 1

- [X] T013 [P] [US1] Adaptar `src/test/java/co/edu/docurural/document/service/DocumentSearchServiceTest.java` a la nueva firma (`@Mock DocumentViewerResolver`, construir `DocumentSearchFiltersDto`/`DocumentPageRequestDto` en helpers privados, sustituir `actorIsAdmin` por `when(viewerResolver.current()).thenReturn(TestFixtures.viewerXxx(...))`), conservando todos los casos existentes, y añadir `search_resolvesViewerOnce_perCall` y `search_passesVisibilitySpecification_whenViewerIsReader` (capturar la `Specification` con `ArgumentCaptor` y comprobar que no es `null`)
- [X] T014 [P] [US1] Reescribir `src/test/java/co/edu/docurural/dashboard/service/DashboardServiceTest.java` sobre `@Mock DocumentQueryService` en lugar de `DocumentRepository` (stubs de `countVisible`, `countVisibleUploadedSince`, `countVisibleByCategory`, `findRecentVisible(10)`), conservando los siete casos actuales con los mismos nombres y añadiendo `getStats_requestsRecentVisibleWithLimit10` y `getStats_passesAllCategoryIdsToCountVisibleByCategory`
- [X] T015 [P] [US1] Ampliar `src/test/java/co/edu/docurural/document/service/DocumentQueryServiceTest.java` (`@Mock DocumentViewerResolver`): `countVisible_countsWithVisibilitySpecification`, `countVisibleUploadedSince_countsWithVisibilityAndDate`, `countVisibleByCategory_returnsOneEntryPerCategoryId`, `countVisibleByCategory_returnsEmptyMap_whenNoCategoryIds`, `findRecentVisible_requestsFirstPageSortedByCreatedAtDesc` (verificar `PageRequest.of(0, 10, Sort.by(DESC, "createdAt"))`) y `findRecentVisible_mapsToSummary`

### Implementation for User Story 1

- [X] T016 [US1] Cambiar `src/main/java/co/edu/docurural/document/service/DocumentSearchService.java` e `...Impl.java` a `DocumentListResponseDto search(DocumentSearchFiltersDto filters, DocumentPageRequestDto paging, AuditContext audit)` y `FilterOptionsResponseDto getFilterOptions()`; en el Impl inyectar `DocumentViewerResolver`, resolver el viewer una vez por llamada, calcular `uploadedByEffective = viewer.isAdmin() ? filters.uploadedBy() : null` y `users` del panel solo si `viewer.isAdmin()`, y reemplazar el ternario `actorIsAdmin ? null : sensitivityLevelEquals(INTERNAL)` por `.and(DocumentSpecifications.visibleTo(viewer))` (depende de T005–T007)
- [X] T017 [US1] Adaptar `src/main/java/co/edu/docurural/document/controller/DocumentController.java`: `list(...)` construye `DocumentSearchFiltersDto` y `DocumentPageRequestDto` con los parámetros existentes y llama a la nueva firma; `filterOptions()` deja de recibir `Authentication`; eliminar el helper privado `isAdmin(Authentication)` si queda sin usos; actualizar `src/test/java/co/edu/docurural/document/controller/DocumentControllerWebMvcTest.java` (stubs `search(any(), any(), any())` y `getFilterOptions()`) (depende de T016)
- [X] T018 [US1] Añadir a `src/main/java/co/edu/docurural/document/service/DocumentQueryService.java` e `...Impl.java` (inyectar `DocumentViewerResolver`) los métodos de solo lectura `long countVisible()`, `long countVisibleUploadedSince(LocalDateTime from)`, `Map<Long, Long> countVisibleByCategory(Collection<Long> categoryIds)` y `List<DocumentSummaryResponseDto> findRecentVisible(int limit)`, todos sobre `isActive().and(visibleTo(viewer))` con `documentRepository.count(spec)` / `findAll(spec, PageRequest.of(0, limit, Sort.by(Sort.Direction.DESC, "createdAt")))` y `documentMapper.toSummary`; añadir a `DocumentSpecifications` `createdAtGte(LocalDateTime)` (research R5) (depende de T005, T006, T008)
- [X] T019 [US1] Reescribir `src/main/java/co/edu/docurural/dashboard/service/DashboardServiceImpl.java`: quitar `DocumentRepository` y la entidad `Document`, inyectar `DocumentQueryService`; total = `countVisible()`, mes = `countVisibleUploadedSince(primer día del mes 00:00)`, distribución = `countVisibleByCategory(ids de findAllCategoryNames)` filtrando conteos 0 como hoy, recientes = `findRecentVisible(10)` mapeado a `RecentDocumentResponseDto` (`id`, `title`, `category`, `responsibleArea`, `fileFormat`, `createdAt`); comportamiento de `buildTopCategory`/`buildDistribution` sin cambios; actualizar el Javadoc de la clase (depende de T018)

**Checkpoint**: US1 funcional y probada de forma independiente

---

## Phase 4: User Story 2 - Autor, aprobadores y administradores sí ven los documentos en curso (Priority: P1)

**Goal**: el autor ve sus propios no oficiales; aprobadores activos y ADMIN ven todos; retirar el permiso surte efecto en la siguiente solicitud.

**Independent Test**: borrador del editor A visible para A, un aprobador EDITOR y un ADMIN sin `can_approve`; deja de verse para el aprobador al retirarle el permiso.

- [X] T020 [P] [US2] Añadir a `src/test/java/co/edu/docurural/document/service/DocumentSearchServiceTest.java`: `search_usesApproverViewer_whenResolverReportsActiveApprover` y `search_usesNonApproverViewer_afterPermissionRevoked` (dos llamadas con el resolver devolviendo primero `viewerApprover` y luego `viewerEditor`, verificando dos invocaciones a `current()`)
- [X] T021 [P] [US2] Añadir a `src/test/java/co/edu/docurural/document/service/DocumentViewerResolverTest.java`: `current_reflectsRevokedPermission_onNextCall` (`isActiveApprover` devuelve `true` y luego `false` para el mismo principal) — FR-002 / SC-004

**Checkpoint**: US2 verificada (la implementación ya vino con Phase 2 y US1)

---

## Phase 5: User Story 3 - La sensibilidad prevalece sobre el flujo (Priority: P1)

**Goal**: RESTRICTED/CONFIDENTIAL solo visibles para ADMIN en cualquier estado, incluido el dashboard.

**Independent Test**: documento RESTRICTED en borrador invisible para su autor EDITOR y para un aprobador EDITOR; visible para ADMIN.

- [X] T022 [P] [US3] Añadir a `src/test/java/co/edu/docurural/document/service/DocumentViewerTest.java` el caso explícito `canSeeSensitivity_returnsFalse_whenAuthorEditorAndRestrictedDraft` y `canSeeSensitivity_returnsFalse_whenApproverEditorAndConfidential` (por legibilidad, aunque la matriz ya los cubra)
- [X] T023 [P] [US3] Añadir a `src/test/java/co/edu/docurural/document/repository/DocumentSpecificationsTest.java` `visibleTo_alwaysRestrictsSensitivity_whenViewerIsNotAdmin` recorriendo `viewerApprover`, `viewerEditor` y `viewerReader`

**Checkpoint**: US3 verificada

---

## Phase 6: User Story 4 - El acceso directo a un documento no visible se rechaza y queda registrado (Priority: P1)

**Goal**: ficha, `view` y `download` de un documento no visible por estado → 403 "No tiene permisos para acceder a este documento" + `ACCESS_DENIED` con `document_id: [id], workflow_status: [estado], user_role: [rol]`; la sensibilidad se evalúa primero con su detalle actual.

**Independent Test**: como READER, pedir ficha/visualización/descarga de un borrador → 403 y entrada `ACCESS_DENIED` con `workflow_status`.

### Tests for User Story 4

- [X] T024 [P] [US4] Reescribir el arreglo de `src/test/java/co/edu/docurural/document/service/DocumentAccessValidatorTest.java` para usar `@Mock DocumentViewerResolver` en lugar del `SecurityContext` (conservar los cuatro casos existentes y su detalle `document_id: %d, sensitivity_level: %s, user_role: %s`) y añadir: `validateAccess_throwsAndLogsWorkflowDetail_whenReaderAndDraft` (detalle exacto `document_id: 48, workflow_status: DRAFT, user_role: READER`), `validateAccess_throwsAndLogsWorkflowDetail_whenEditorNotAuthorAndInReview`, `validateAccess_doesNothing_whenEditorIsAuthorOfDraft`, `validateAccess_doesNothing_whenApproverAndInReview`, `validateAccess_doesNothing_whenAdminWithoutApproveAndDraft`, `validateAccess_doesNothing_whenReaderAndArchived`, `validateAccess_logsSensitivityDetail_whenRestrictedDraftAndEditorAuthor` (HU-29 primero, una sola entrada `ACCESS_DENIED`)
- [X] T025 [P] [US4] Confirmar en `src/test/java/co/edu/docurural/document/service/DocumentContentServiceTest.java` y `DocumentQueryServiceTest.java` que, cuando `validateAccess` lanza `FORBIDDEN`, no se carga el archivo ni se registra `VIEW`/`DOWNLOAD` (añadir `openForDownload_doesNotLoadNorAudit_whenAccessDenied` si no existe) y que con acceso concedido a un `documentDraft` se registra `VIEW`/`DOWNLOAD` (FR-006)

### Implementation for User Story 4

- [X] T026 [US4] Modificar `src/main/java/co/edu/docurural/document/service/DocumentAccessValidator.java`: sustituir la lectura directa del `SecurityContext` por `DocumentViewerResolver` (colaboradores: `ActivityLogService`, `MessageResolver`, `DocumentViewerResolver`); en `validateAccess` (1) si `!viewer.canSeeSensitivity(document.getSensitivityLevel())` registrar y lanzar exactamente como hoy; (2) si `!viewer.canSeeWorkflowOf(document.getWorkflowStatus(), document.getUploadedBy().getId())` registrar `ACCESS_DENIED` con `String.format("document_id: %d, workflow_status: %s, user_role: %s", ...)`, `log.warn` con id/estado/rol y lanzar `BusinessRuleException(FORBIDDEN, messageResolver.get("document.access.forbidden"))`; extraer el registro+lanzamiento común a un método privado (research R8) (depende de T005)

**Checkpoint**: US4 funcional; `GET /{id}`, `/view` y `/download` aplican la regla

---

## Phase 7: User Story 5 - Estado del flujo visible y filtrable en listado y búsqueda (Priority: P2)

**Goal**: cada fila trae `workflowStatus`; filtro `workflowStatus` combinable, en `activeFilters` y en el detalle SEARCH; valor inválido → 400; opciones de estado por rol en el panel.

**Independent Test**: como aprobador, `?workflowStatus=IN_REVIEW&categoryId=...` solo devuelve documentos en revisión de esa categoría; como READER, `filter-options` trae 3 estados.

### Tests for User Story 5

- [X] T027 [P] [US5] Añadir a `src/test/java/co/edu/docurural/document/service/DocumentSearchServiceTest.java`: `search_throwsInvalidArgument_whenWorkflowStatusUnknown` (mensaje de `document.search.workflow-status.invalid`), `search_acceptsWorkflowStatus_caseInsensitive`, `search_includesWorkflowStatusInActiveFilters_whenProvided`, `search_includesEstadoInSearchDetail_whenQAndWorkflowStatus` (detalle contiene `estado=DRAFT`), `search_returnsEmpty_whenReaderFiltersByDraft` (el repositorio devuelve página vacía; sin excepción), `getFilterOptions_returnsThreeStatuses_whenReader`, `getFilterOptions_returnsFiveStatuses_whenEditor`, `getFilterOptions_returnsFiveStatuses_whenAdmin`
- [X] T028 [P] [US5] Añadir a `src/test/java/co/edu/docurural/document/mapper/DocumentMapperTest.java`: `toSummary_mapsWorkflowStatus` (con `documentInReview`) y `toSummary_mapsNullWorkflowStatus_whenAbsent`
- [X] T029 [P] [US5] Añadir a `src/test/java/co/edu/docurural/document/controller/DocumentControllerWebMvcTest.java`: `list_passesWorkflowStatusParam_toSearchFilters` (capturar `DocumentSearchFiltersDto` y comprobar `workflowStatus = "DRAFT"`), `list_returns400_whenServiceRejectsWorkflowStatus` y `filterOptions_returnsWorkflowStatuses`

### Implementation for User Story 5

- [X] T030 [P] [US5] Añadir en `src/main/resources/messages.properties`, junto a las claves `document.search.*`: `document.search.workflow-status.invalid=El estado del flujo indicado no es válido` (research R4)
- [X] T031 [P] [US5] Añadir `String workflowStatus` (al final, `@Schema` con los cinco `allowableValues`, nullable) a `src/main/java/co/edu/docurural/document/dto/ActiveFiltersResponseDto.java`, y `List<String> workflowStatuses` (`@Schema(description = "Estados del flujo que el usuario puede filtrar")`) al final de `src/main/java/co/edu/docurural/document/dto/FilterOptionsResponseDto.java`; actualizar los Javadoc
- [X] T032 [US5] En `src/main/java/co/edu/docurural/document/service/DocumentSearchServiceImpl.java`: validar `filters.workflowStatus()` con `DocumentWorkflowStatus.parse` al inicio (si viene no blank y `parse` es vacío → `BusinessRuleException(INVALID_ARGUMENT, messageResolver.get("document.search.workflow-status.invalid"))`); añadir `.and(DocumentSpecifications.workflowStatusEquals(status))`; incluir el estado en `hasFilters`, en `ActiveFiltersResponseDto` y en `formatFilters` como `estado=<VALOR>`; `getFilterOptions()` devuelve `viewer.visibleWorkflowStatuses()` como nombres (depende de T016, T030, T031)
- [X] T033 [US5] Añadir a `list(...)` de `src/main/java/co/edu/docurural/document/controller/DocumentController.java` `@Parameter(name = "workflowStatus", description = "Estado del flujo: NOT_REQUIRED | DRAFT | IN_REVIEW | APPROVED | ARCHIVED", example = "IN_REVIEW") @RequestParam(value = "workflowStatus", required = false) String workflowStatus`, pasarlo a `DocumentSearchFiltersDto`, añadirlo al `log.debug`, y documentar la respuesta 400 nueva en `@ApiResponses` (depende de T017)

**Checkpoint**: US5 funcional

---

## Phase 8: User Story 6 - Sin documentos en flujo, nada cambia (Priority: P1)

**Goal**: sin DRAFT/IN_REVIEW, listado, búsqueda y ficha idénticos a hoy salvo `workflowStatus`; dashboard idéntico para ADMIN.

**Independent Test**: comparar respuestas por rol antes y después sobre una base sin documentos en flujo (quickstart §5).

- [X] T034 [P] [US6] Añadir a `src/test/java/co/edu/docurural/document/repository/DocumentSpecificationsTest.java` `visibleTo_acceptsAllOfficialStatuses_whenEditor` (el `in(...)` recibe exactamente `NOT_REQUIRED`, `APPROVED`, `ARCHIVED`), garantizando que los documentos `NOT_REQUIRED` migrados por V6 siguen visibles para todos
- [X] T035 [US6] (verificado manualmente por el equipo) Ejecutar el quickstart §2 y §5 en local (`./mvnw spring-boot:run`): verificar que V6 deja 0 filas `APPROVED` y que las respuestas de `GET /api/documents` (con y sin `q`) y `GET /api/documents/{id}` coinciden por rol con las previas salvo `workflowStatus`; anotar el resultado en la descripción del PR

**Checkpoint**: regresión descartada

---

## Phase 9: Polish & Cross-Cutting Concerns

- [X] T036 [P] Añadir en `CHANGELOG.md` bajo `## [Unreleased]`: en `### Added` "Añadida la visibilidad de documentos según el estado del flujo de aprobación, el filtro `workflowStatus` en listado y búsqueda y las opciones de estado en el panel de filtros (HU-42)"; en `### Changed` "El dashboard solo cuenta los documentos visibles para el usuario (excluye RESTRICTED/CONFIDENTIAL para EDITOR y READER)"; en `### Fixed` "Los documentos preexistentes vuelven a estado Sin flujo (D-08 v1.1) mediante la migración V6"; con la nota de despliegue "V6 debe desplegarse antes de HU-37"
- [X] T037 [P] Actualizar `CLAUDE.md`: en la tabla del módulo `document` añadir los métodos `countVisible*`/`findRecentVisible` a `DocumentQueryService`, la nueva firma de `DocumentSearchService`, y un párrafo "La visibilidad (HU-29 + HU-42) vive en `DocumentViewer` y se aplica con `DocumentSpecifications.visibleTo`; `DocumentViewerResolver` arma el viewer leyendo `can_approve` de la base"; añadir `viewerXxx(id)` y `documentInReview(...)` a la lista de fixtures
- [X] T038 [P] Alinear `docs/api-rest.md` (parámetro `workflowStatus`, campo en filas, `workflowStatuses`, 403 por estado, 400 nuevo), `docs/seguridad.md` (matriz de visibilidad de data-model.md) y `docs/modelo-datos.md` (V6 y detalle `ACCESS_DENIED` con `workflow_status`) con `contracts/documents-api.md`
- [X] T039 [P] En `.specify/memory/constitution.md`, desviación D-4: anotar que la parte `DashboardServiceImpl` → `DocumentRepository` quedó corregida en HU-42 (sigue abierta la de `CategoryRepository`/`UserRepository` en `document`); subir la versión a `1.0.2` (PATCH) y `**Last Amended**` a la fecha del merge (NOTA: solo se actualizó el texto de D-4; versión y fecha quedan para el merge, según el procedimiento de enmienda)
- [X] T040 Ejecutar `./mvnw clean verify` y confirmar umbrales JaCoCo (≥80% líneas, ≥65% ramas) sin nuevas exclusiones; revisar que no queden imports a `DocumentRepository` en `dashboard` (`grep -r "document.repository" src/main/java/co/edu/docurural/dashboard` vacío) ni usos de `actorIsAdmin`

---

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (Phase 1)**: sin dependencias
- **Foundational (Phase 2)**: depende de Setup; BLOQUEA todas las historias
- **US1 (Phase 3)**: depende de Phase 2. Es la base de US2, US3 y US5 (firma nueva de la búsqueda, dashboard)
- **US2, US3 (Phases 4–5)**: solo pruebas; dependen de Phase 2 y de T016 (US2)
- **US4 (Phase 6)**: depende solo de Phase 2 (independiente de US1)
- **US5 (Phase 7)**: depende de T016/T017 (US1)
- **US6 (Phase 8)**: depende de US1, US4 y T002
- **Polish (Phase 9)**: tras todas las historias

### Within Each User Story

- Pruebas primero (deben fallar o no compilar), luego implementación
- DTO/enum → servicio → controlador

### Parallel Opportunities

- Phase 2: T002, T003, T007, T008 en paralelo; luego T004 → (T005, T006, T009) → (T010, T011, T012)
- US1: T013, T014, T015 en paralelo; T016 → T017; T018 → T019
- US4 puede hacerse en paralelo a US1 por otra persona
- Polish: T036–T039 en paralelo

---

## Parallel Example: User Story 1

```text
Task: "T013 Adaptar DocumentSearchServiceTest a la nueva firma"
Task: "T014 Reescribir DashboardServiceTest sobre DocumentQueryService"
Task: "T015 Ampliar DocumentQueryServiceTest con countVisible*/findRecentVisible"
```

---

## Implementation Strategy

### MVP First (User Story 1 + 4)

1. Phase 1 y Phase 2
2. Phase 3 (US1) y Phase 6 (US4): con ambas, ningún documento no oficial se filtra por listado, dashboard ni URL directa
3. **STOP y VALIDAR**: quickstart §4 escenarios 1–6 y 11

### Incremental Delivery

1. + US2/US3 (pruebas de la matriz) → quickstart §4 escenario 12
2. + US5 (filtro y etiqueta) → escenarios 7–10
3. + US6 (regresión) → quickstart §5
4. Polish y `verify`

---

## Notes

- La rama de la v2.0 no se despliega a producción sin esta historia (condición de HU-33).
- V6 debe desplegarse antes de HU-37 (research R6).
- Registrar en el PR: refactor de firma de la búsqueda, quinto colaborador de `DocumentQueryServiceImpl` y corrección parcial de D-4 (plan, Complexity Tracking).
