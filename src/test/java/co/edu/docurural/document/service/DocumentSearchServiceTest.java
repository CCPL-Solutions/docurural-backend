package co.edu.docurural.document.service;

import co.edu.docurural.document.mapper.DocumentMapper;
import co.edu.docurural.activitylog.enums.ActivityAction;
import org.mapstruct.factory.Mappers;
import co.edu.docurural.activitylog.service.ActivityLogService;
import co.edu.docurural.category.entity.Category;
import co.edu.docurural.category.repository.CategoryRepository;
import co.edu.docurural.document.dto.DocumentListResponseDto;
import co.edu.docurural.document.dto.DocumentPageRequestDto;
import co.edu.docurural.document.dto.DocumentSearchFiltersDto;
import co.edu.docurural.document.dto.FilterOptionsResponseDto;
import co.edu.docurural.document.entity.Document;
import co.edu.docurural.document.enums.DocumentWorkflowStatus;
import co.edu.docurural.document.repository.DocumentRepository;
import co.edu.docurural.shared.audit.AuditContext;
import co.edu.docurural.shared.enums.SensitivityLevel;
import co.edu.docurural.shared.exception.BusinessErrorCode;
import co.edu.docurural.shared.exception.BusinessRuleException;
import co.edu.docurural.shared.util.MessageResolver;
import co.edu.docurural.shared.util.SortingValidator;
import co.edu.docurural.support.TestFixtures;
import co.edu.docurural.user.entity.User;
import co.edu.docurural.user.repository.UserRepository;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Root;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DocumentSearchServiceTest {

    private static final Long ACTOR_ID = 10L;
    private static final AuditContext AUDIT = new AuditContext(ACTOR_ID, "127.0.0.1");
    private static final DocumentPageRequestDto DEFAULT_PAGING = paging(null, null, null, null);

    @Mock
    DocumentRepository documentRepository;
    @Mock
    CategoryRepository categoryRepository;
    @Mock
    UserRepository userRepository;
    @Mock
    ActivityLogService activityLogService;
    @Mock
    MessageResolver messageResolver;
    @Mock
    DocumentViewerResolver documentViewerResolver;

    DocumentSearchServiceImpl documentSearchService;

    @BeforeEach
    void setUp() {
        lenient().when(messageResolver.get(anyString()))
                .thenAnswer(inv -> inv.getArgument(0));
        lenient().when(messageResolver.get(anyString(), any()))
                .thenAnswer(inv -> inv.getArgument(0));
        lenient().when(documentViewerResolver.current()).thenReturn(TestFixtures.viewerEditor(ACTOR_ID));
        documentSearchService = new DocumentSearchServiceImpl(
                documentRepository, categoryRepository, userRepository,
                activityLogService, messageResolver, new SortingValidator(messageResolver),
                Mappers.getMapper(DocumentMapper.class), documentViewerResolver);
    }

    private Page<Document> emptyPage() {
        return new PageImpl<>(List.of(), PageRequest.of(0, 20), 0L);
    }

    private static DocumentSearchFiltersDto filters(String q, Long categoryId, Long uploadedBy) {
        return new DocumentSearchFiltersDto(q, categoryId, null, null, null, uploadedBy, null);
    }

    private static DocumentSearchFiltersDto filtersWithDates(String q, Long categoryId,
                                                             LocalDate dateFrom, LocalDate dateTo) {
        return new DocumentSearchFiltersDto(q, categoryId, null, dateFrom, dateTo, null, null);
    }

    private static DocumentSearchFiltersDto filtersWithWorkflowStatus(String q, String workflowStatus) {
        return new DocumentSearchFiltersDto(q, null, null, null, null, null, workflowStatus);
    }

    private static DocumentPageRequestDto paging(Integer page, Integer size, String sortBy, String sortDir) {
        return new DocumentPageRequestDto(page, size, sortBy, sortDir);
    }

    private DocumentListResponseDto searchWith(DocumentSearchFiltersDto filters) {
        return documentSearchService.search(filters, DEFAULT_PAGING, AUDIT);
    }

    private DocumentListResponseDto searchWithoutFilters() {
        return searchWith(filters(null, null, null));
    }

    /** Ejecuta la especificación contra un CriteriaBuilder simulado para ver qué cláusulas arma. */
    @SuppressWarnings("unchecked")
    private static CriteriaBuilder evaluate(Specification<Document> spec) {
        Root<Document> root = mock(Root.class, RETURNS_DEEP_STUBS);
        CriteriaBuilder cb = mock(CriteriaBuilder.class);
        spec.toPredicate(root, mock(CriteriaQuery.class), cb);
        return cb;
    }

    @SuppressWarnings("unchecked")
    private List<Specification<Document>> capturedSpecifications(int expectedCalls) {
        ArgumentCaptor<Specification<Document>> captor = ArgumentCaptor.forClass(Specification.class);
        verify(documentRepository, times(expectedCalls)).findAll(captor.capture(), any(Pageable.class));
        return captor.getAllValues();
    }

    private static void verifyOrClauseApplied(CriteriaBuilder cb, boolean expected) {
        var times = expected ? times(1) : never();
        verify(cb, times).or(ArgumentMatchers.<Expression<Boolean>>any(), ArgumentMatchers.<Expression<Boolean>>any());
    }

    // ------------------------------------------------------------------
    // Validación de q
    // ------------------------------------------------------------------

    @Test
    void search_returns400_whenQHasOneChar() {
        assertThatThrownBy(() -> searchWith(filters("a", null, null)))
                .isInstanceOf(BusinessRuleException.class)
                .satisfies(ex -> assertThat(((BusinessRuleException) ex).getCode())
                        .isEqualTo(BusinessErrorCode.INVALID_ARGUMENT));
    }

    @Test
    void search_returns400_whenQExceeds100Chars() {
        String longQ = "a".repeat(101);
        assertThatThrownBy(() -> searchWith(filters(longQ, null, null)))
                .isInstanceOf(BusinessRuleException.class)
                .satisfies(ex -> assertThat(((BusinessRuleException) ex).getCode())
                        .isEqualTo(BusinessErrorCode.INVALID_ARGUMENT));
    }

    @Test
    void search_treatsBlankQAsAbsent_andDoesNotAudit() {
        when(documentRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(emptyPage());

        DocumentListResponseDto response = searchWith(filters("   ", null, null));

        assertThat(response.searchTerm()).isNull();
        verify(activityLogService, never()).record(any(), any(), any(), anyString());
    }

    // ------------------------------------------------------------------
    // Validación de rango de fechas
    // ------------------------------------------------------------------

    @Test
    void search_returns400_whenDateFromAfterDateTo() {
        assertThatThrownBy(() -> searchWith(filtersWithDates(
                null, null, LocalDate.of(2026, 5, 1), LocalDate.of(2026, 4, 30))))
                .isInstanceOf(BusinessRuleException.class)
                .satisfies(ex -> assertThat(((BusinessRuleException) ex).getCode())
                        .isEqualTo(BusinessErrorCode.INVALID_ARGUMENT));
    }

    // ------------------------------------------------------------------
    // Validaciones de paginación y ordenamiento
    // ------------------------------------------------------------------

    @Test
    void search_throwsInvalidArgument_whenPageIsZero() {
        assertThatThrownBy(() -> documentSearchService.search(
                filters(null, null, null), paging(0, null, null, null), AUDIT))
                .isInstanceOf(BusinessRuleException.class)
                .satisfies(ex -> assertThat(((BusinessRuleException) ex).getCode())
                        .isEqualTo(BusinessErrorCode.INVALID_ARGUMENT));
    }

    @Test
    void search_throwsInvalidArgument_whenSizeExceedsMax() {
        assertThatThrownBy(() -> documentSearchService.search(
                filters(null, null, null), paging(null, 51, null, null), AUDIT))
                .isInstanceOf(BusinessRuleException.class)
                .satisfies(ex -> assertThat(((BusinessRuleException) ex).getCode())
                        .isEqualTo(BusinessErrorCode.INVALID_ARGUMENT));
    }

    @Test
    void search_throwsInvalidArgument_whenSortByIsNotAllowed() {
        assertThatThrownBy(() -> documentSearchService.search(
                filters(null, null, null), paging(null, null, "fileSize", null), AUDIT))
                .isInstanceOf(BusinessRuleException.class)
                .satisfies(ex -> assertThat(((BusinessRuleException) ex).getCode())
                        .isEqualTo(BusinessErrorCode.INVALID_ARGUMENT));
    }

    @Test
    void search_throwsInvalidArgument_whenSortDirIsInvalid() {
        assertThatThrownBy(() -> documentSearchService.search(
                filters(null, null, null), paging(null, null, null, "up"), AUDIT))
                .isInstanceOf(BusinessRuleException.class)
                .satisfies(ex -> assertThat(((BusinessRuleException) ex).getCode())
                        .isEqualTo(BusinessErrorCode.INVALID_ARGUMENT));
    }

    // ------------------------------------------------------------------
    // Auditoría condicional
    // ------------------------------------------------------------------

    @Test
    void search_recordsSearchAudit_whenQProvided() {
        when(documentRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(emptyPage());

        searchWith(filters("acta", null, null));

        ArgumentCaptor<String> detailCaptor = ArgumentCaptor.forClass(String.class);
        verify(activityLogService).record(
                eq(ActivityAction.SEARCH), eq(AUDIT), isNull(), detailCaptor.capture());
        assertThat(detailCaptor.getValue()).contains("acta").contains("Resultados: 0");
    }

    @Test
    void search_doesNotAudit_whenOnlyFiltersWithoutQ() {
        when(documentRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(emptyPage());
        when(categoryRepository.findById(3L))
                .thenReturn(Optional.of(TestFixtures.categoryActive(3L, "Actas")));

        searchWith(filters(null, 3L, null));

        verify(activityLogService, never()).record(any(), any(), any(), anyString());
    }

    @Test
    void search_combinesQAndFilters_andBuildsCompleteDetailString() {
        when(documentRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(emptyPage());
        when(categoryRepository.findById(3L))
                .thenReturn(Optional.of(TestFixtures.categoryActive(3L, "Actas")));

        searchWith(filtersWithDates("acta", 3L, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 5, 31)));

        ArgumentCaptor<String> detailCaptor = ArgumentCaptor.forClass(String.class);
        verify(activityLogService).record(
                eq(ActivityAction.SEARCH), eq(AUDIT), isNull(), detailCaptor.capture());
        String detail = detailCaptor.getValue();
        assertThat(detail).contains("acta")
                .contains("Actas")
                .contains("2026-01-01")
                .contains("2026-05-31");
    }

    // ------------------------------------------------------------------
    // Manejo de uploadedBy según rol
    // ------------------------------------------------------------------

    @Test
    void search_ignoresUploadedBy_whenActorIsNotAdmin() {
        when(documentRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(emptyPage());

        DocumentListResponseDto response = searchWith(filters(null, null, 99L));

        // activeFilters es null porque todos los filtros efectivos son null
        assertThat(response.activeFilters()).isNull();
        // userRepository.findById no debe ser llamado porque uploadedByEffective es null
        verify(userRepository, never()).findById(any());
    }

    @Test
    void search_appliesUploadedBy_andResolvesUploadedByName_whenActorIsAdmin() {
        User uploader = TestFixtures.userAdmin(99L);
        when(documentViewerResolver.current()).thenReturn(TestFixtures.viewerAdmin(ACTOR_ID));
        when(documentRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(emptyPage());
        when(userRepository.findById(99L)).thenReturn(Optional.of(uploader));

        DocumentListResponseDto response = searchWith(filters(null, null, 99L));

        assertThat(response.activeFilters()).isNotNull();
        assertThat(response.activeFilters().uploadedByName()).isEqualTo("Ana Admin");
    }

    // ------------------------------------------------------------------
    // Construcción de activeFilters
    // ------------------------------------------------------------------

    @Test
    void search_setsActiveFiltersToNull_whenNoFiltersAndNoQ() {
        when(documentRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(emptyPage());

        DocumentListResponseDto response = searchWithoutFilters();

        assertThat(response.searchTerm()).isNull();
        assertThat(response.activeFilters()).isNull();
    }

    @Test
    void search_returnsCategoryNameNull_whenCategoryIdDoesNotExist() {
        when(documentRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(emptyPage());
        when(categoryRepository.findById(999L)).thenReturn(Optional.empty());

        DocumentListResponseDto response = searchWith(filters(null, 999L, null));

        assertThat(response.activeFilters()).isNotNull();
        assertThat(response.activeFilters().categoryId()).isEqualTo(999L);
        assertThat(response.activeFilters().categoryName()).isNull();
    }

    @Test
    void search_setsSearchTermToTrimmedQ() {
        when(documentRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(emptyPage());

        DocumentListResponseDto response = searchWith(filters("  acta  ", null, null));

        assertThat(response.searchTerm()).isEqualTo("acta");
    }

    @Test
    void search_returnsPaginatedResults_withCorrectMetadata() {
        Category cat = TestFixtures.categoryActive(1L, "Actas");
        User uploader = TestFixtures.userAdmin(ACTOR_ID);
        Document doc = TestFixtures.documentActive(48L, cat, uploader);
        Page<Document> fakePage = new PageImpl<>(List.of(doc), PageRequest.of(0, 20), 1L);
        when(documentRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(fakePage);

        DocumentListResponseDto response = searchWithoutFilters();

        assertThat(response.totalDocuments()).isEqualTo(1);
        assertThat(response.currentPage()).isEqualTo(1);
        assertThat(response.pageSize()).isEqualTo(20);
        assertThat(response.documents()).hasSize(1);
        assertThat(response.documents().get(0).id()).isEqualTo(48L);
        assertThat(response.documents().get(0).workflowStatus()).isEqualTo("NOT_REQUIRED");
    }

    // ------------------------------------------------------------------
    // HU-42: visibilidad
    // ------------------------------------------------------------------

    @Test
    void search_resolvesViewerOnce_perCall() {
        when(documentRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(emptyPage());

        searchWithoutFilters();

        verify(documentViewerResolver, times(1)).current();
    }

    @Test
    void search_restrictsSensitivityToInternal_whenViewerIsReader() {
        when(documentViewerResolver.current()).thenReturn(TestFixtures.viewerReader(ACTOR_ID));
        when(documentRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(emptyPage());

        searchWithoutFilters();

        CriteriaBuilder cb = evaluate(capturedSpecifications(1).get(0));
        verify(cb).equal(any(), eq(SensitivityLevel.INTERNAL));
        verifyOrClauseApplied(cb, true);
    }

    @Test
    void search_doesNotRestrictSensitivity_whenViewerIsAdmin() {
        when(documentViewerResolver.current()).thenReturn(TestFixtures.viewerAdmin(ACTOR_ID));
        when(documentRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(emptyPage());

        searchWithoutFilters();

        CriteriaBuilder cb = evaluate(capturedSpecifications(1).get(0));
        verify(cb, never()).equal(any(), eq(SensitivityLevel.INTERNAL));
        verifyOrClauseApplied(cb, false);
    }

    @Test
    void search_usesApproverViewer_whenResolverReportsActiveApprover() {
        when(documentViewerResolver.current()).thenReturn(TestFixtures.viewerApprover(ACTOR_ID));
        when(documentRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(emptyPage());

        searchWithoutFilters();

        CriteriaBuilder cb = evaluate(capturedSpecifications(1).get(0));
        verify(cb).equal(any(), eq(SensitivityLevel.INTERNAL));
        verifyOrClauseApplied(cb, false);
    }

    @Test
    void search_usesNonApproverViewer_afterPermissionRevoked() {
        when(documentViewerResolver.current())
                .thenReturn(TestFixtures.viewerApprover(ACTOR_ID), TestFixtures.viewerEditor(ACTOR_ID));
        when(documentRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(emptyPage());

        searchWithoutFilters();
        searchWithoutFilters();

        List<Specification<Document>> specifications = capturedSpecifications(2);
        verifyOrClauseApplied(evaluate(specifications.get(0)), false);
        verifyOrClauseApplied(evaluate(specifications.get(1)), true);
        verify(documentViewerResolver, times(2)).current();
    }

    // ------------------------------------------------------------------
    // HU-42: filtro por estado del flujo
    // ------------------------------------------------------------------

    @Test
    void search_throwsInvalidArgument_whenWorkflowStatusUnknown() {
        assertThatThrownBy(() -> searchWith(filtersWithWorkflowStatus(null, "FOO")))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("document.search.workflow-status.invalid")
                .satisfies(ex -> assertThat(((BusinessRuleException) ex).getCode())
                        .isEqualTo(BusinessErrorCode.INVALID_ARGUMENT));
    }

    @Test
    void search_acceptsWorkflowStatus_caseInsensitive() {
        when(documentRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(emptyPage());

        DocumentListResponseDto response = searchWith(filtersWithWorkflowStatus(null, "draft"));

        assertThat(response.activeFilters().workflowStatus()).isEqualTo("DRAFT");
    }

    @Test
    void search_treatsBlankWorkflowStatusAsAbsent() {
        when(documentRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(emptyPage());

        DocumentListResponseDto response = searchWith(filtersWithWorkflowStatus(null, "  "));

        assertThat(response.activeFilters()).isNull();
    }

    @Test
    void search_includesWorkflowStatusInActiveFilters_whenProvided() {
        when(documentRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(emptyPage());

        DocumentListResponseDto response = searchWith(filtersWithWorkflowStatus(null, "IN_REVIEW"));

        assertThat(response.activeFilters()).isNotNull();
        assertThat(response.activeFilters().workflowStatus()).isEqualTo("IN_REVIEW");
    }

    @Test
    void search_includesEstadoInSearchDetail_whenQAndWorkflowStatus() {
        when(documentRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(emptyPage());

        searchWith(filtersWithWorkflowStatus("acta", "DRAFT"));

        ArgumentCaptor<String> detailCaptor = ArgumentCaptor.forClass(String.class);
        verify(activityLogService).record(
                eq(ActivityAction.SEARCH), eq(AUDIT), isNull(), detailCaptor.capture());
        assertThat(detailCaptor.getValue()).contains("estado=DRAFT");
    }

    @Test
    void search_appliesWorkflowStatusFilter_whenProvided() {
        when(documentRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(emptyPage());

        searchWith(filtersWithWorkflowStatus(null, "APPROVED"));

        CriteriaBuilder cb = evaluate(capturedSpecifications(1).get(0));
        verify(cb).equal(any(), eq(DocumentWorkflowStatus.APPROVED));
    }

    @Test
    void search_returnsEmpty_whenReaderFiltersByDraft() {
        when(documentViewerResolver.current()).thenReturn(TestFixtures.viewerReader(ACTOR_ID));
        when(documentRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(emptyPage());

        DocumentListResponseDto response = searchWith(filtersWithWorkflowStatus(null, "DRAFT"));

        assertThat(response.documents()).isEmpty();
        assertThat(response.totalDocuments()).isZero();
    }

    // ------------------------------------------------------------------
    // getFilterOptions()
    // ------------------------------------------------------------------

    @Test
    void getFilterOptions_includesUsers_whenActorIsAdmin() {
        Category actas = TestFixtures.categoryActive(1L, "Actas");
        Category inactiva = TestFixtures.categoryInactive(2L, "Inactiva");
        User admin = TestFixtures.userAdmin(10L);
        when(documentViewerResolver.current()).thenReturn(TestFixtures.viewerAdmin(ACTOR_ID));
        when(categoryRepository.findAll()).thenReturn(List.of(actas, inactiva));
        when(userRepository.findAll()).thenReturn(List.of(admin));

        FilterOptionsResponseDto response = documentSearchService.getFilterOptions();

        assertThat(response.categories()).hasSize(1);
        assertThat(response.categories().get(0).name()).isEqualTo("Actas");
        assertThat(response.users()).isNotNull();
        assertThat(response.users()).hasSize(1);
        assertThat(response.users().get(0).fullName()).isEqualTo("Ana Admin");
    }

    @Test
    void getFilterOptions_omitsUsers_whenActorIsNotAdmin() {
        Category actas = TestFixtures.categoryActive(1L, "Actas");
        when(categoryRepository.findAll()).thenReturn(List.of(actas));

        FilterOptionsResponseDto response = documentSearchService.getFilterOptions();

        assertThat(response.categories()).hasSize(1);
        assertThat(response.users()).isNull();
        verify(userRepository, never()).findAll();
    }

    @Test
    void getFilterOptions_filtersOutInactiveCategoriesAndInactiveUsers() {
        Category activa = TestFixtures.categoryActive(1L, "Actas");
        Category inactiva = TestFixtures.categoryInactive(2L, "Inactiva");
        User activeUser = TestFixtures.userAdmin(10L);
        User inactiveUser = TestFixtures.userInactive(20L);
        when(documentViewerResolver.current()).thenReturn(TestFixtures.viewerAdmin(ACTOR_ID));
        when(categoryRepository.findAll()).thenReturn(List.of(activa, inactiva));
        when(userRepository.findAll()).thenReturn(List.of(activeUser, inactiveUser));

        FilterOptionsResponseDto response = documentSearchService.getFilterOptions();

        assertThat(response.categories()).hasSize(1);
        assertThat(response.categories().get(0).id()).isEqualTo(1L);
        assertThat(response.users()).hasSize(1);
        assertThat(response.users().get(0).id()).isEqualTo(10L);
    }

    @Test
    void getFilterOptions_returnsThreeStatuses_whenReader() {
        when(documentViewerResolver.current()).thenReturn(TestFixtures.viewerReader(ACTOR_ID));
        when(categoryRepository.findAll()).thenReturn(List.of());

        FilterOptionsResponseDto response = documentSearchService.getFilterOptions();

        assertThat(response.workflowStatuses()).containsExactly("NOT_REQUIRED", "APPROVED", "ARCHIVED");
    }

    @Test
    void getFilterOptions_returnsFiveStatuses_whenEditor() {
        when(categoryRepository.findAll()).thenReturn(List.of());

        FilterOptionsResponseDto response = documentSearchService.getFilterOptions();

        assertThat(response.workflowStatuses())
                .containsExactly("NOT_REQUIRED", "DRAFT", "IN_REVIEW", "APPROVED", "ARCHIVED");
    }

    @Test
    void getFilterOptions_returnsFiveStatuses_whenAdmin() {
        when(documentViewerResolver.current()).thenReturn(TestFixtures.viewerAdmin(ACTOR_ID));
        when(categoryRepository.findAll()).thenReturn(List.of());
        when(userRepository.findAll()).thenReturn(List.of());

        FilterOptionsResponseDto response = documentSearchService.getFilterOptions();

        assertThat(response.workflowStatuses()).hasSize(5);
    }
}
