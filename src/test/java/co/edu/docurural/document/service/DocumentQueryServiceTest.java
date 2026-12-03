package co.edu.docurural.document.service;

import co.edu.docurural.activitylog.service.ActivityLogService;
import co.edu.docurural.category.entity.Category;
import co.edu.docurural.document.dto.DocumentDetailResponseDto;
import co.edu.docurural.document.dto.DocumentSummaryResponseDto;
import co.edu.docurural.document.entity.Document;
import co.edu.docurural.document.enums.DocumentApprovalEventType;
import co.edu.docurural.document.enums.DocumentStatus;
import co.edu.docurural.document.enums.DocumentWorkflowStatus;
import co.edu.docurural.document.repository.DocumentApprovalEventRepository;
import co.edu.docurural.document.repository.DocumentRepository;
import co.edu.docurural.document.repository.projection.CategoryDocumentCount;
import co.edu.docurural.shared.audit.AuditContext;
import co.edu.docurural.shared.enums.SensitivityLevel;
import co.edu.docurural.shared.exception.BusinessErrorCode;
import co.edu.docurural.shared.exception.BusinessRuleException;
import co.edu.docurural.shared.exception.ResourceNotFoundException;
import co.edu.docurural.shared.util.MessageResolver;
import co.edu.docurural.support.TestFixtures;
import co.edu.docurural.user.entity.User;
import co.edu.docurural.document.mapper.DocumentMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mapstruct.factory.Mappers;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.ArgumentCaptor;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DocumentQueryServiceTest {

    private static final Long ACTOR_ID = 10L;
    private static final AuditContext AUDIT = new AuditContext(ACTOR_ID, "127.0.0.1");

    @Mock
    DocumentRepository documentRepository;
    @Mock
    MessageResolver messageResolver;
    @Mock
    ActivityLogService activityLogService;
    @Mock
    DocumentAccessValidator documentAccessValidator;
    @Mock
    DocumentViewerResolver documentViewerResolver;
    @Mock
    DocumentApprovalEventRepository documentApprovalEventRepository;
    @Spy
    DocumentMapper documentMapper = Mappers.getMapper(DocumentMapper.class);

    @InjectMocks
    DocumentQueryServiceImpl documentQueryService;

    @BeforeEach
    void stubViewer() {
        lenient().when(documentViewerResolver.current()).thenReturn(TestFixtures.viewerEditor(ACTOR_ID));
    }

    @BeforeEach
    void stubMessageResolver() {
        lenient().when(messageResolver.get(anyString()))
                .thenAnswer(inv -> inv.getArgument(0));
        lenient().when(messageResolver.get(anyString(), any()))
                .thenAnswer(inv -> inv.getArgument(0));
    }

    // ------------------------------------------------------------------
    // findDetailById()
    // ------------------------------------------------------------------

    @Test
    void findDetailById_returnsDetail_whenDocumentActive() {
        Category category = TestFixtures.categoryActive(1L, "Actas");
        User uploader = TestFixtures.userAdmin(ACTOR_ID);
        Document doc = TestFixtures.documentActive(48L, category, uploader);

        when(documentRepository.findByIdAndStatus(48L, DocumentStatus.ACTIVE))
                .thenReturn(Optional.of(doc));

        DocumentDetailResponseDto response = documentQueryService.findDetailById(48L, AUDIT);

        assertThat(response.id()).isEqualTo(48L);
        assertThat(response.title()).isEqualTo(doc.getTitle());
        assertThat(response.category().id()).isEqualTo(1L);
        assertThat(response.category().name()).isEqualTo("Actas");
        assertThat(response.uploadedBy().id()).isEqualTo(ACTOR_ID);
        assertThat(response.uploadedBy().fullName()).isEqualTo(uploader.getFullName());
        assertThat(response.fileFormat()).isEqualTo("PDF");

        verify(activityLogService, never()).record(any(), any(), any(), anyString());
    }

    @Test
    void findDetailById_throwsResourceNotFound_whenDocumentMissing() {
        when(documentRepository.findByIdAndStatus(99L, DocumentStatus.ACTIVE))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> documentQueryService.findDetailById(99L, AUDIT))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    // ------------------------------------------------------------------
    // Conteos por categoría — consumidos por CategoryService (Principio I)
    // ------------------------------------------------------------------

    @Test
    void getActiveCountsByCategory_returnsMapKeyedByCategoryId_whenRepositoryReturnsRows() {
        when(documentRepository.countActiveByCategoryId(DocumentStatus.ACTIVE))
                .thenReturn(List.of(countRow(1L, 23L), countRow(5L, 7L)));

        Map<Long, Long> counts = documentQueryService.getActiveCountsByCategory();

        assertThat(counts).containsOnly(entry(1L, 23L), entry(5L, 7L));
    }

    @Test
    void getActiveCountsByCategory_returnsEmptyMap_whenNoActiveDocuments() {
        when(documentRepository.countActiveByCategoryId(DocumentStatus.ACTIVE))
                .thenReturn(List.of());

        assertThat(documentQueryService.getActiveCountsByCategory()).isEmpty();
    }

    @Test
    void getActiveCountByCategory_returnsRepositoryCount_whenCategoryHasActiveDocuments() {
        when(documentRepository.countByCategoryIdAndStatus(1L, DocumentStatus.ACTIVE))
                .thenReturn(15L);

        assertThat(documentQueryService.getActiveCountByCategory(1L)).isEqualTo(15L);
    }

    @Test
    void getActiveCountByCategory_returnsZero_whenCategoryHasNoActiveDocuments() {
        when(documentRepository.countByCategoryIdAndStatus(2L, DocumentStatus.ACTIVE))
                .thenReturn(0L);

        assertThat(documentQueryService.getActiveCountByCategory(2L)).isZero();
    }

    private static CategoryDocumentCount countRow(Long categoryId, long count) {
        return new CategoryDocumentCount() {
            @Override public Long getCategoryId() { return categoryId; }
            @Override public Long getCount() { return count; }
        };
    }

    @Test
    void findDetailById_returnsWorkflowStatus_whenDocumentIsDraft() {
        Document doc = TestFixtures.documentDraft(48L,
                TestFixtures.categoryRequiringApproval(1L, "Actas"), TestFixtures.userAdmin(ACTOR_ID));
        when(documentRepository.findByIdAndStatus(48L, DocumentStatus.ACTIVE)).thenReturn(Optional.of(doc));

        DocumentDetailResponseDto response = documentQueryService.findDetailById(48L, AUDIT);

        assertThat(response.workflowStatus()).isEqualTo("DRAFT");
    }

    // ------------------------------------------------------------------
    // HU-35: fecha del envío en curso en la ficha
    // ------------------------------------------------------------------

    @Test
    void findDetailById_includesSubmittedAt_whenInReview() {
        Document doc = TestFixtures.documentInReview(48L,
                TestFixtures.categoryRequiringApproval(1L, "Actas"), TestFixtures.userEditor(ACTOR_ID));
        doc.setCycleNumber(1);
        when(documentRepository.findByIdAndStatus(48L, DocumentStatus.ACTIVE)).thenReturn(Optional.of(doc));
        when(documentApprovalEventRepository.findFirstByDocumentIdAndCycleNumberAndEventType(
                48L, 1, DocumentApprovalEventType.SUBMITTED))
                .thenReturn(Optional.of(TestFixtures.approvalEventSubmitted(500L, 48L, 1, ACTOR_ID)));

        DocumentDetailResponseDto response = documentQueryService.findDetailById(48L, AUDIT);

        assertThat(response.submittedAt()).isEqualTo(TestFixtures.FIXED_CREATED_AT);
    }

    @Test
    void findDetailById_returnsNullSubmittedAt_whenInReviewWithoutEvent() {
        Document doc = TestFixtures.documentInReview(48L,
                TestFixtures.categoryRequiringApproval(1L, "Actas"), TestFixtures.userEditor(ACTOR_ID));
        doc.setCycleNumber(1);
        when(documentRepository.findByIdAndStatus(48L, DocumentStatus.ACTIVE)).thenReturn(Optional.of(doc));
        when(documentApprovalEventRepository.findFirstByDocumentIdAndCycleNumberAndEventType(
                48L, 1, DocumentApprovalEventType.SUBMITTED)).thenReturn(Optional.empty());

        assertThat(documentQueryService.findDetailById(48L, AUDIT).submittedAt()).isNull();
    }

    @Test
    void findDetailById_returnsNullSubmittedAt_whenDraft() {
        Document doc = TestFixtures.documentDraft(48L,
                TestFixtures.categoryRequiringApproval(1L, "Actas"), TestFixtures.userEditor(ACTOR_ID));
        when(documentRepository.findByIdAndStatus(48L, DocumentStatus.ACTIVE)).thenReturn(Optional.of(doc));

        assertThat(documentQueryService.findDetailById(48L, AUDIT).submittedAt()).isNull();
    }

    @ParameterizedTest
    @EnumSource(value = DocumentWorkflowStatus.class, names = {"DRAFT", "NOT_REQUIRED", "APPROVED", "ARCHIVED"})
    void findDetailById_doesNotQueryEvents_whenNotInReview(DocumentWorkflowStatus status) {
        Document doc = TestFixtures.documentActive(48L,
                TestFixtures.categoryRequiringApproval(1L, "Actas"), TestFixtures.userEditor(ACTOR_ID));
        doc.setWorkflowStatus(status);
        when(documentRepository.findByIdAndStatus(48L, DocumentStatus.ACTIVE)).thenReturn(Optional.of(doc));

        documentQueryService.findDetailById(48L, AUDIT);

        verifyNoInteractions(documentApprovalEventRepository);
    }

    // ------------------------------------------------------------------
    // HU-42: conteos y recientes visibles para el dashboard
    // ------------------------------------------------------------------

    @Test
    void countVisible_countsWithVisibilitySpecification() {
        when(documentViewerResolver.current()).thenReturn(TestFixtures.viewerReader(ACTOR_ID));
        when(documentRepository.count(any(Specification.class))).thenReturn(7L);

        long total = documentQueryService.countVisible();

        assertThat(total).isEqualTo(7L);
        verify(documentViewerResolver).current();
    }

    @Test
    void countVisibleUploadedSince_countsWithVisibilityAndDate() {
        when(documentViewerResolver.current()).thenReturn(TestFixtures.viewerEditor(ACTOR_ID));
        when(documentRepository.count(any(Specification.class))).thenReturn(3L);

        long total = documentQueryService.countVisibleUploadedSince(LocalDateTime.of(2026, 11, 1, 0, 0));

        assertThat(total).isEqualTo(3L);
        verify(documentRepository).count(any(Specification.class));
    }

    @Test
    void countVisibleByCategory_returnsOneEntryPerCategoryId() {
        when(documentViewerResolver.current()).thenReturn(TestFixtures.viewerAdmin(ACTOR_ID));
        when(documentRepository.count(any(Specification.class))).thenReturn(4L, 0L);

        Map<Long, Long> counts = documentQueryService.countVisibleByCategory(List.of(1L, 2L));

        assertThat(counts).containsExactly(entry(1L, 4L), entry(2L, 0L));
        verify(documentViewerResolver, times(1)).current();
    }

    @Test
    void countVisibleByCategory_returnsEmptyMap_whenNoCategoryIds() {
        when(documentViewerResolver.current()).thenReturn(TestFixtures.viewerAdmin(ACTOR_ID));

        assertThat(documentQueryService.countVisibleByCategory(List.of())).isEmpty();

        verify(documentRepository, never()).count(any(Specification.class));
    }

    @Test
    void findRecentVisible_requestsFirstPageSortedByCreatedAtDesc() {
        when(documentViewerResolver.current()).thenReturn(TestFixtures.viewerAdmin(ACTOR_ID));
        when(documentRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));

        documentQueryService.findRecentVisible(10);

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(documentRepository).findAll(any(Specification.class), pageableCaptor.capture());
        Pageable pageable = pageableCaptor.getValue();
        assertThat(pageable.getPageNumber()).isZero();
        assertThat(pageable.getPageSize()).isEqualTo(10);
        assertThat(pageable.getSort()).isEqualTo(Sort.by(Sort.Direction.DESC, "createdAt"));
    }

    @Test
    void findRecentVisible_mapsToSummary() {
        Document doc = TestFixtures.documentDraft(48L,
                TestFixtures.categoryRequiringApproval(1L, "Actas"), TestFixtures.userAdmin(ACTOR_ID));
        Page<Document> page = new PageImpl<>(List.of(doc));
        when(documentViewerResolver.current()).thenReturn(TestFixtures.viewerAdmin(ACTOR_ID));
        when(documentRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(page);

        List<DocumentSummaryResponseDto> recent = documentQueryService.findRecentVisible(10);

        assertThat(recent).hasSize(1);
        assertThat(recent.get(0).id()).isEqualTo(48L);
        assertThat(recent.get(0).category()).isEqualTo("Actas");
        assertThat(recent.get(0).workflowStatus()).isEqualTo("DRAFT");
    }

    // ------------------------------------------------------------------
    // findDetailById() — indicador canApprove (HU-37/HU-38 criterio 1)
    // ------------------------------------------------------------------

    private static final Long APPROVER_ID = 20L;
    private static final Long AUTHOR_ID = 30L;
    private static final Category APPROVAL_CATEGORY = TestFixtures.categoryRequiringApproval(1L, "Actas");

    private Document stubInReview() {
        Document document = TestFixtures.documentInReview(48L, APPROVAL_CATEGORY, TestFixtures.userEditor(AUTHOR_ID));
        when(documentRepository.findByIdAndStatus(48L, DocumentStatus.ACTIVE)).thenReturn(Optional.of(document));
        return document;
    }

    @Test
    void findDetailById_returnsCanApproveTrue_whenApproverIsNotAuthorAndDocumentInReview() {
        Document document = stubInReview();
        when(documentViewerResolver.current()).thenReturn(TestFixtures.viewerApprover(APPROVER_ID));

        DocumentDetailResponseDto response = documentQueryService.findDetailById(48L, AUDIT);

        assertThat(response.canApprove()).isTrue();
        InOrder order = inOrder(documentAccessValidator, documentViewerResolver);
        order.verify(documentAccessValidator).validateAccess(document, AUDIT);
        order.verify(documentViewerResolver).current();
    }

    @ParameterizedTest
    @EnumSource(value = SensitivityLevel.class, names = {"RESTRICTED", "CONFIDENTIAL"})
    void findDetailById_returnsCanApproveTrue_whenAdminApproverAndDocumentSensitive(SensitivityLevel level) {
        Document document = TestFixtures.documentInReviewWithSensitivity(
                48L, APPROVAL_CATEGORY, TestFixtures.userEditor(AUTHOR_ID), level);
        when(documentRepository.findByIdAndStatus(48L, DocumentStatus.ACTIVE)).thenReturn(Optional.of(document));
        when(documentViewerResolver.current()).thenReturn(TestFixtures.viewerAdminApprover(APPROVER_ID));

        assertThat(documentQueryService.findDetailById(48L, AUDIT).canApprove()).isTrue();
    }

    @Test
    void findDetailById_returnsCanApproveFalse_whenViewerIsAuthorApprover() {
        stubInReview();
        when(documentViewerResolver.current()).thenReturn(TestFixtures.viewerApprover(AUTHOR_ID));

        assertThat(documentQueryService.findDetailById(48L, AUDIT).canApprove()).isFalse();
    }

    @Test
    void findDetailById_returnsCanApproveFalse_whenAdminWithoutPermission() {
        stubInReview();
        when(documentViewerResolver.current()).thenReturn(TestFixtures.viewerAdmin(APPROVER_ID));

        assertThat(documentQueryService.findDetailById(48L, AUDIT).canApprove()).isFalse();
    }

    @Test
    void findDetailById_returnsCanApproveFalse_whenEditorWithoutPermission() {
        stubInReview();
        when(documentViewerResolver.current()).thenReturn(TestFixtures.viewerEditor(APPROVER_ID));

        assertThat(documentQueryService.findDetailById(48L, AUDIT).canApprove()).isFalse();
    }

    @Test
    void findDetailById_returnsCanApproveFalse_whenReader() {
        Document document = TestFixtures.documentApproved(48L, APPROVAL_CATEGORY, TestFixtures.userEditor(AUTHOR_ID));
        when(documentRepository.findByIdAndStatus(48L, DocumentStatus.ACTIVE)).thenReturn(Optional.of(document));
        when(documentViewerResolver.current()).thenReturn(TestFixtures.viewerReader(APPROVER_ID));

        assertThat(documentQueryService.findDetailById(48L, AUDIT).canApprove()).isFalse();
    }

    @ParameterizedTest
    @EnumSource(value = DocumentWorkflowStatus.class, names = {"NOT_REQUIRED", "DRAFT", "APPROVED", "ARCHIVED"})
    void findDetailById_returnsCanApproveFalse_whenDocumentNotInReview(DocumentWorkflowStatus status) {
        Document document = stubInReview();
        document.setWorkflowStatus(status);
        when(documentViewerResolver.current()).thenReturn(TestFixtures.viewerAdminApprover(APPROVER_ID));

        assertThat(documentQueryService.findDetailById(48L, AUDIT).canApprove()).isFalse();
    }

    @Test
    void findDetailById_returnsCanApproveFalse_whenPermissionRevokedWithValidSession() {
        stubInReview();
        // El resolver lee can_approve de la base en cada llamada: la segunda consulta ya ve el permiso retirado.
        when(documentViewerResolver.current())
                .thenReturn(TestFixtures.viewerApprover(APPROVER_ID))
                .thenReturn(TestFixtures.viewerEditor(APPROVER_ID));

        assertThat(documentQueryService.findDetailById(48L, AUDIT).canApprove()).isTrue();
        assertThat(documentQueryService.findDetailById(48L, AUDIT).canApprove()).isFalse();
    }

    @Test
    void findDetailById_returnsCanApproveFalse_whenUserDeactivated() {
        stubInReview();
        // Un usuario inactivo no llega aquí (JwtAuthenticationFilter lo rechaza); si llegara,
        // isActiveApprover exige ACTIVE y el visor resulta sin permiso de aprobar.
        when(documentViewerResolver.current()).thenReturn(TestFixtures.viewerEditor(APPROVER_ID));

        assertThat(documentQueryService.findDetailById(48L, AUDIT).canApprove()).isFalse();
    }

    @Test
    void findDetailById_doesNotRecordActivity_whenComputingCanApprove() {
        stubInReview();
        when(documentViewerResolver.current()).thenReturn(TestFixtures.viewerApprover(APPROVER_ID));

        documentQueryService.findDetailById(48L, AUDIT);

        verifyNoInteractions(activityLogService);
    }

    @Test
    void findDetailById_doesNotComputeCanApprove_whenAccessDenied() {
        Document document = stubInReview();
        BusinessRuleException denied = new BusinessRuleException(BusinessErrorCode.FORBIDDEN, "document.access.forbidden");
        doThrow(denied).when(documentAccessValidator).validateAccess(document, AUDIT);

        assertThatThrownBy(() -> documentQueryService.findDetailById(48L, AUDIT)).isSameAs(denied);

        verify(documentViewerResolver, never()).current();
        verify(documentMapper, never()).toDetailResponse(any(), any(), anyBoolean());
    }
}
