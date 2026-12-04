package co.edu.docurural.document.service;

import co.edu.docurural.activitylog.enums.ActivityAction;
import co.edu.docurural.activitylog.service.ActivityLogService;
import co.edu.docurural.category.entity.Category;
import co.edu.docurural.document.dto.ApproveDocumentResponseDto;
import co.edu.docurural.document.dto.ReturnDocumentResponseDto;
import co.edu.docurural.document.dto.SubmitDocumentResponseDto;
import co.edu.docurural.document.entity.Document;
import co.edu.docurural.document.entity.DocumentApprovalEvent;
import co.edu.docurural.document.enums.DocumentApprovalEventType;
import co.edu.docurural.document.enums.DocumentStatus;
import co.edu.docurural.document.enums.DocumentWorkflowStatus;
import co.edu.docurural.document.mapper.DocumentMapper;
import co.edu.docurural.document.repository.DocumentApprovalEventRepository;
import co.edu.docurural.document.repository.DocumentRepository;
import co.edu.docurural.shared.audit.AuditContext;
import co.edu.docurural.shared.enums.SensitivityLevel;
import co.edu.docurural.shared.exception.BusinessErrorCode;
import co.edu.docurural.shared.exception.BusinessRuleException;
import co.edu.docurural.shared.exception.ConflictException;
import co.edu.docurural.shared.exception.ResourceNotFoundException;
import co.edu.docurural.shared.util.MessageResolver;
import co.edu.docurural.support.TestFixtures;
import co.edu.docurural.user.entity.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DocumentWorkflowServiceTest {

    private static final Long AUTHOR_ID = 10L;
    private static final Long OTHER_EDITOR_ID = 20L;
    private static final Long ADMIN_ID = 1L;
    private static final Long DOCUMENT_ID = 48L;
    private static final AuditContext AUDIT = new AuditContext(AUTHOR_ID, "127.0.0.1");
    private static final AuditContext ADMIN_AUDIT = new AuditContext(ADMIN_ID, "127.0.0.1");
    private static final AuditContext OTHER_AUDIT = new AuditContext(OTHER_EDITOR_ID, "127.0.0.1");
    private static final Long APPROVER_ID = OTHER_EDITOR_ID;
    private static final AuditContext APPROVER_AUDIT = OTHER_AUDIT;
    private static final String FILE_HASH = "9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08";
    private static final String OBSERVATIONS = "Falta la firma del rector en la página 2.";

    @Mock
    DocumentRepository documentRepository;
    @Mock
    DocumentApprovalEventRepository eventRepository;
    @Mock
    DocumentAccessValidator documentAccessValidator;
    @Mock
    DocumentViewerResolver documentViewerResolver;
    @Mock
    ActivityLogService activityLogService;
    @Mock
    MessageResolver messageResolver;
    @Spy
    DocumentMapper documentMapper = Mappers.getMapper(DocumentMapper.class);

    @InjectMocks
    DocumentWorkflowServiceImpl service;

    private final Category category = TestFixtures.categoryRequiringApproval(1L, "Actas");
    private final User author = TestFixtures.userEditor(AUTHOR_ID);

    @BeforeEach
    void stubCollaborators() {
        lenient().when(messageResolver.get(anyString())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(messageResolver.get(anyString(), any())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(eventRepository.save(any(DocumentApprovalEvent.class))).thenAnswer(inv -> {
            DocumentApprovalEvent event = inv.getArgument(0);
            return DocumentApprovalEvent.builder()
                    .id(500L)
                    .documentId(event.getDocumentId())
                    .cycleNumber(event.getCycleNumber())
                    .eventType(event.getEventType())
                    .userId(event.getUserId())
                    .comment(event.getComment())
                    .fileHashAtEvent(event.getFileHashAtEvent())
                    .createdAt(TestFixtures.FIXED_CREATED_AT)
                    .build();
        });
        lenient().when(documentViewerResolver.current()).thenReturn(TestFixtures.viewerEditor(AUTHOR_ID));
    }

    private Document givenLocked(Document document) {
        when(documentRepository.findForUpdateByIdAndStatus(DOCUMENT_ID, DocumentStatus.ACTIVE))
                .thenReturn(Optional.of(document));
        return document;
    }

    private DocumentApprovalEvent capturedEvent() {
        ArgumentCaptor<DocumentApprovalEvent> captor = ArgumentCaptor.forClass(DocumentApprovalEvent.class);
        verify(eventRepository).save(captor.capture());
        return captor.getValue();
    }

    private void verifyNothingPersisted() {
        verify(documentRepository, never()).save(any());
        verify(eventRepository, never()).save(any());
        verify(activityLogService, never()).record(any(), any(), anyLong(), anyString());
    }

    // ------------------------------------------------------------------
    // US1 — el autor envía su borrador
    // ------------------------------------------------------------------

    @Test
    void submitForReview_movesToInReview_whenAuthorSubmitsDraft() {
        Document document = givenLocked(TestFixtures.documentDraft(DOCUMENT_ID, category, author));

        service.submitForReview(DOCUMENT_ID, TestFixtures.submitDocumentRequest(null), AUDIT);

        assertThat(document.getWorkflowStatus()).isEqualTo(DocumentWorkflowStatus.IN_REVIEW);
        assertThat(document.getCycleNumber()).isEqualTo(1);
        verify(documentRepository).save(document);
    }

    @Test
    void submitForReview_recordsSubmittedEvent_withNoteAndCycle() {
        givenLocked(TestFixtures.documentDraft(DOCUMENT_ID, category, author));

        service.submitForReview(DOCUMENT_ID, TestFixtures.submitDocumentRequest("Revisar pág. 2"), AUDIT);

        DocumentApprovalEvent event = capturedEvent();
        assertThat(event.getDocumentId()).isEqualTo(DOCUMENT_ID);
        assertThat(event.getCycleNumber()).isEqualTo(1);
        assertThat(event.getEventType()).isEqualTo(DocumentApprovalEventType.SUBMITTED);
        assertThat(event.getUserId()).isEqualTo(AUTHOR_ID);
        assertThat(event.getComment()).isEqualTo("Revisar pág. 2");
        assertThat(event.getFileHashAtEvent()).isNull();
    }

    @Test
    void submitForReview_storesNullNote_whenNoteIsBlank() {
        givenLocked(TestFixtures.documentDraft(DOCUMENT_ID, category, author));

        service.submitForReview(DOCUMENT_ID, TestFixtures.submitDocumentRequest("   "), AUDIT);

        assertThat(capturedEvent().getComment()).isNull();
    }

    @Test
    void submitForReview_storesNullNote_whenRequestIsNull() {
        givenLocked(TestFixtures.documentDraft(DOCUMENT_ID, category, author));

        service.submitForReview(DOCUMENT_ID, null, AUDIT);

        assertThat(capturedEvent().getComment()).isNull();
    }

    @Test
    void submitForReview_trimsNote_whenNoteHasSurroundingSpaces() {
        givenLocked(TestFixtures.documentDraft(DOCUMENT_ID, category, author));

        service.submitForReview(DOCUMENT_ID, TestFixtures.submitDocumentRequest("  Revisar firmas  "), AUDIT);

        assertThat(capturedEvent().getComment()).isEqualTo("Revisar firmas");
    }

    @Test
    void submitForReview_logsSubmitDoc_withCycleDetail() {
        givenLocked(TestFixtures.documentDraft(DOCUMENT_ID, category, author));

        service.submitForReview(DOCUMENT_ID, null, AUDIT);

        verify(activityLogService).record(ActivityAction.SUBMIT_DOC, AUDIT, DOCUMENT_ID, "cycle_number: 1");
    }

    @Test
    void submitForReview_returnsResponse_withStatusCycleDateAndMessage() {
        givenLocked(TestFixtures.documentDraft(DOCUMENT_ID, category, author));

        SubmitDocumentResponseDto response = service.submitForReview(DOCUMENT_ID, null, AUDIT);

        assertThat(response.id()).isEqualTo(DOCUMENT_ID);
        assertThat(response.workflowStatus()).isEqualTo("IN_REVIEW");
        assertThat(response.cycleNumber()).isEqualTo(1);
        assertThat(response.submittedAt()).isEqualTo(TestFixtures.FIXED_CREATED_AT);
        assertThat(response.message()).isEqualTo("document.submitted.success");
    }

    @Test
    void submitForReview_throwsIllegalArgument_whenAuditIsNull() {
        assertThatThrownBy(() -> service.submitForReview(DOCUMENT_ID, null, null))
                .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(documentRepository, eventRepository, activityLogService);
    }

    // ------------------------------------------------------------------
    // US2 — solo el autor o un ADMIN
    // ------------------------------------------------------------------

    @Test
    void submitForReview_succeeds_whenAdminSubmitsOthersDraft() {
        Document document = givenLocked(TestFixtures.documentDraft(DOCUMENT_ID, category, author));
        when(documentViewerResolver.current()).thenReturn(TestFixtures.viewerAdmin(ADMIN_ID));

        service.submitForReview(DOCUMENT_ID, null, ADMIN_AUDIT);

        assertThat(document.getWorkflowStatus()).isEqualTo(DocumentWorkflowStatus.IN_REVIEW);
        assertThat(capturedEvent().getUserId()).isEqualTo(ADMIN_ID);
    }

    @Test
    void submitForReview_throwsForbidden_whenEditorIsNotAuthor() {
        Document document = givenLocked(TestFixtures.documentDraft(DOCUMENT_ID, category, author));
        when(documentViewerResolver.current()).thenReturn(TestFixtures.viewerEditor(OTHER_EDITOR_ID));

        assertThatThrownBy(() -> service.submitForReview(DOCUMENT_ID, null, OTHER_AUDIT))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("document.submit.forbidden")
                .extracting("code").isEqualTo(BusinessErrorCode.FORBIDDEN);

        assertThat(document.getWorkflowStatus()).isEqualTo(DocumentWorkflowStatus.DRAFT);
        verifyNothingPersisted();
    }

    @Test
    void submitForReview_throwsForbidden_whenApproverIsNotAuthor() {
        Document document = givenLocked(TestFixtures.documentDraft(DOCUMENT_ID, category, author));
        when(documentViewerResolver.current()).thenReturn(TestFixtures.viewerApprover(OTHER_EDITOR_ID));

        assertThatThrownBy(() -> service.submitForReview(DOCUMENT_ID, null, OTHER_AUDIT))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("document.submit.forbidden");

        assertThat(document.getWorkflowStatus()).isEqualTo(DocumentWorkflowStatus.DRAFT);
        verifyNothingPersisted();
    }

    @Test
    void submitForReview_propagatesAccessDenied_whenDocumentNotVisible() {
        Document document = givenLocked(TestFixtures.documentDraft(DOCUMENT_ID, category, author));
        doThrow(new BusinessRuleException(BusinessErrorCode.FORBIDDEN, "document.access.forbidden"))
                .when(documentAccessValidator).validateAccess(document, AUDIT);

        assertThatThrownBy(() -> service.submitForReview(DOCUMENT_ID, null, AUDIT))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("document.access.forbidden");

        verify(documentViewerResolver, never()).current();
        verifyNothingPersisted();
    }

    @Test
    void submitForReview_checksAccessBeforeAuthorship() {
        Document document = givenLocked(TestFixtures.documentDraft(DOCUMENT_ID, category, author));

        service.submitForReview(DOCUMENT_ID, null, AUDIT);

        InOrder order = inOrder(documentAccessValidator, documentViewerResolver);
        order.verify(documentAccessValidator).validateAccess(document, AUDIT);
        order.verify(documentViewerResolver).current();
    }

    // ------------------------------------------------------------------
    // US3 — conflicto de estado y documento inexistente
    // ------------------------------------------------------------------

    static Stream<BiFunction<Category, User, Document>> nonDraftDocuments() {
        return Stream.of(
                (c, u) -> TestFixtures.documentInReview(DOCUMENT_ID, c, u),
                (c, u) -> TestFixtures.documentApproved(DOCUMENT_ID, c, u),
                (c, u) -> TestFixtures.documentArchived(DOCUMENT_ID, c, u),
                (c, u) -> TestFixtures.documentActive(DOCUMENT_ID, c, u));
    }

    @ParameterizedTest
    @MethodSource("nonDraftDocuments")
    void submitForReview_throwsConflict_whenNotDraft(BiFunction<Category, User, Document> factory) {
        Document document = givenLocked(factory.apply(category, author));
        DocumentWorkflowStatus originalStatus = document.getWorkflowStatus();
        int originalCycle = document.getCycleNumber();

        assertThatThrownBy(() -> service.submitForReview(DOCUMENT_ID, null, AUDIT))
                .isInstanceOf(ConflictException.class)
                .hasMessage("document.workflow.not-draft");

        assertThat(document.getWorkflowStatus()).isEqualTo(originalStatus);
        assertThat(document.getCycleNumber()).isEqualTo(originalCycle);
        verifyNothingPersisted();
    }

    @Test
    void submitForReview_throwsNotFound_whenDocumentMissingOrDeleted() {
        when(documentRepository.findForUpdateByIdAndStatus(DOCUMENT_ID, DocumentStatus.ACTIVE))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.submitForReview(DOCUMENT_ID, null, AUDIT))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("document.not-found");

        verifyNoInteractions(documentAccessValidator);
        verifyNothingPersisted();
    }

    @Test
    void submitForReview_locksRowWithActiveStatus() {
        givenLocked(TestFixtures.documentDraft(DOCUMENT_ID, category, author));

        service.submitForReview(DOCUMENT_ID, null, AUDIT);

        verify(documentRepository).findForUpdateByIdAndStatus(DOCUMENT_ID, DocumentStatus.ACTIVE);
        verify(documentRepository, never()).findByIdAndStatus(any(), any());
    }

    @Test
    void submitForReview_checksAuthorshipBeforeState() {
        givenLocked(TestFixtures.documentInReview(DOCUMENT_ID, category, author));
        when(documentViewerResolver.current()).thenReturn(TestFixtures.viewerEditor(OTHER_EDITOR_ID));

        assertThatThrownBy(() -> service.submitForReview(DOCUMENT_ID, null, OTHER_AUDIT))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("document.submit.forbidden");
    }

    // ------------------------------------------------------------------
    // US4 — ciclos de revisión numerados
    // ------------------------------------------------------------------

    @Test
    void submitForReview_opensCycleOne_whenFirstSubmission() {
        Document document = givenLocked(TestFixtures.documentDraft(DOCUMENT_ID, category, author));
        assertThat(document.getCycleNumber()).isZero();

        service.submitForReview(DOCUMENT_ID, null, AUDIT);

        assertThat(document.getCycleNumber()).isEqualTo(1);
        assertThat(capturedEvent().getCycleNumber()).isEqualTo(1);
        verify(activityLogService).record(ActivityAction.SUBMIT_DOC, AUDIT, DOCUMENT_ID, "cycle_number: 1");
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 5})
    void submitForReview_opensNextCycle_whenResubmittedAfterReturn(int previousCycle) {
        Document document = givenLocked(
                TestFixtures.documentDraftInCycle(DOCUMENT_ID, category, author, previousCycle));
        int expected = previousCycle + 1;

        SubmitDocumentResponseDto response = service.submitForReview(DOCUMENT_ID, null, AUDIT);

        assertThat(document.getCycleNumber()).isEqualTo(expected);
        assertThat(capturedEvent().getCycleNumber()).isEqualTo(expected);
        assertThat(response.cycleNumber()).isEqualTo(expected);
        verify(activityLogService).record(ActivityAction.SUBMIT_DOC, AUDIT, DOCUMENT_ID, "cycle_number: " + expected);
    }

    @Test
    void submitForReview_neverUpdatesOrDeletesExistingEvents() {
        givenLocked(TestFixtures.documentDraftInCycle(DOCUMENT_ID, category, author, 1));

        service.submitForReview(DOCUMENT_ID, null, AUDIT);

        verify(eventRepository, times(1)).save(any(DocumentApprovalEvent.class));
        verifyNoMoreInteractions(eventRepository);
    }

    // ==================================================================
    // HU-37 — aprobación (visto bueno digital)
    // ==================================================================

    private Document givenInReviewWithHash() {
        Document document = TestFixtures.documentInReviewInCycle(DOCUMENT_ID, category, author, 1);
        document.setFileHash(FILE_HASH);
        return givenLocked(document);
    }

    private void givenViewer(DocumentViewer viewer) {
        when(documentViewerResolver.current()).thenReturn(viewer);
    }

    // ------------------------------------------------------------------
    // US1 — el aprobador da su visto bueno
    // ------------------------------------------------------------------

    @Test
    void approve_movesToApproved_whenApproverIsNotAuthor() {
        Document document = givenInReviewWithHash();
        givenViewer(TestFixtures.viewerApprover(APPROVER_ID));

        service.approve(DOCUMENT_ID, TestFixtures.approveDocumentRequest("Conforme"), APPROVER_AUDIT);

        assertThat(document.getWorkflowStatus()).isEqualTo(DocumentWorkflowStatus.APPROVED);
        verify(documentRepository).save(document);
    }

    @Test
    void approve_keepsCycleNumber_whenApproving() {
        Document document = givenInReviewWithHash();
        givenViewer(TestFixtures.viewerApprover(APPROVER_ID));

        service.approve(DOCUMENT_ID, null, APPROVER_AUDIT);

        assertThat(document.getCycleNumber()).isEqualTo(1);
    }

    @Test
    void approve_recordsApprovedEvent_withCycleCommentAndHash() {
        givenInReviewWithHash();
        givenViewer(TestFixtures.viewerApprover(APPROVER_ID));

        service.approve(DOCUMENT_ID, TestFixtures.approveDocumentRequest("Conforme"), APPROVER_AUDIT);

        DocumentApprovalEvent event = capturedEvent();
        assertThat(event.getDocumentId()).isEqualTo(DOCUMENT_ID);
        assertThat(event.getCycleNumber()).isEqualTo(1);
        assertThat(event.getEventType()).isEqualTo(DocumentApprovalEventType.APPROVED);
        assertThat(event.getUserId()).isEqualTo(APPROVER_ID);
        assertThat(event.getComment()).isEqualTo("Conforme");
        assertThat(event.getFileHashAtEvent()).isEqualTo(FILE_HASH);
    }

    @Test
    void approve_recordsEventWithoutHash_andReturnsNoHashNote_whenFileHashIsNull() {
        givenLocked(TestFixtures.documentInReviewInCycle(DOCUMENT_ID, category, author, 1));
        givenViewer(TestFixtures.viewerApprover(APPROVER_ID));

        ApproveDocumentResponseDto response = service.approve(DOCUMENT_ID, null, APPROVER_AUDIT);

        assertThat(capturedEvent().getFileHashAtEvent()).isNull();
        assertThat(response.fileHash()).isNull();
        assertThat(response.fileHashNote()).isEqualTo("document.approval.no-hash");
        verify(activityLogService).record(ActivityAction.APPROVE_DOC, APPROVER_AUDIT, DOCUMENT_ID,
                "cycle_number: 1; file_hash: none");
    }

    @Test
    void approve_returnsNullNote_whenHashExists() {
        givenInReviewWithHash();
        givenViewer(TestFixtures.viewerApprover(APPROVER_ID));

        ApproveDocumentResponseDto response = service.approve(DOCUMENT_ID, null, APPROVER_AUDIT);

        assertThat(response.fileHash()).isEqualTo(FILE_HASH);
        assertThat(response.fileHashNote()).isNull();
    }

    @Test
    void approve_storesNullComment_whenCommentIsBlank() {
        givenInReviewWithHash();
        givenViewer(TestFixtures.viewerApprover(APPROVER_ID));

        service.approve(DOCUMENT_ID, TestFixtures.approveDocumentRequest("   "), APPROVER_AUDIT);

        assertThat(capturedEvent().getComment()).isNull();
    }

    @Test
    void approve_storesNullComment_whenRequestIsNull() {
        givenInReviewWithHash();
        givenViewer(TestFixtures.viewerApprover(APPROVER_ID));

        service.approve(DOCUMENT_ID, null, APPROVER_AUDIT);

        assertThat(capturedEvent().getComment()).isNull();
    }

    @Test
    void approve_trimsComment_whenCommentHasSurroundingSpaces() {
        givenInReviewWithHash();
        givenViewer(TestFixtures.viewerApprover(APPROVER_ID));

        service.approve(DOCUMENT_ID, TestFixtures.approveDocumentRequest("  Conforme  "), APPROVER_AUDIT);

        assertThat(capturedEvent().getComment()).isEqualTo("Conforme");
    }

    @Test
    void approve_logsApproveDoc_withCycleAndHashDetail() {
        givenInReviewWithHash();
        givenViewer(TestFixtures.viewerApprover(APPROVER_ID));

        service.approve(DOCUMENT_ID, null, APPROVER_AUDIT);

        verify(activityLogService).record(ActivityAction.APPROVE_DOC, APPROVER_AUDIT, DOCUMENT_ID,
                "cycle_number: 1; file_hash: " + FILE_HASH);
    }

    @Test
    void approve_returnsResponse_withApproverDateAndMessage() {
        givenInReviewWithHash();
        givenViewer(TestFixtures.viewerApprover(APPROVER_ID));

        ApproveDocumentResponseDto response =
                service.approve(DOCUMENT_ID, TestFixtures.approveDocumentRequest("Conforme"), APPROVER_AUDIT);

        assertThat(response.id()).isEqualTo(DOCUMENT_ID);
        assertThat(response.workflowStatus()).isEqualTo("APPROVED");
        assertThat(response.cycleNumber()).isEqualTo(1);
        assertThat(response.approvedBy()).isEqualTo(APPROVER_ID);
        assertThat(response.approvedAt()).isEqualTo(TestFixtures.FIXED_CREATED_AT);
        assertThat(response.comment()).isEqualTo("Conforme");
        assertThat(response.message()).isEqualTo("document.approved.success");
    }

    @Test
    void approve_throwsIllegalArgument_whenAuditIsNull() {
        assertThatThrownBy(() -> service.approve(DOCUMENT_ID, null, null))
                .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(documentRepository, eventRepository, activityLogService);
    }

    // ------------------------------------------------------------------
    // US2 — solo un aprobador autorizado, distinto del autor
    // ------------------------------------------------------------------

    @Test
    void approve_throwsForbidden_whenEditorLacksApprovalPermission() {
        Document document = givenInReviewWithHash();
        givenViewer(TestFixtures.viewerEditor(APPROVER_ID));

        assertThatThrownBy(() -> service.approve(DOCUMENT_ID, null, APPROVER_AUDIT))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("document.approve.forbidden")
                .extracting("code").isEqualTo(BusinessErrorCode.FORBIDDEN);

        assertThat(document.getWorkflowStatus()).isEqualTo(DocumentWorkflowStatus.IN_REVIEW);
        verifyNothingPersisted();
    }

    @Test
    void approve_throwsForbidden_whenAdminLacksApprovalPermission() {
        Document document = givenInReviewWithHash();
        givenViewer(TestFixtures.viewerAdmin(ADMIN_ID));

        assertThatThrownBy(() -> service.approve(DOCUMENT_ID, null, ADMIN_AUDIT))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("document.approve.forbidden");

        assertThat(document.getWorkflowStatus()).isEqualTo(DocumentWorkflowStatus.IN_REVIEW);
        verifyNothingPersisted();
    }

    @Test
    void approve_throwsForbidden_whenApproverIsAuthor() {
        Document document = givenInReviewWithHash();
        givenViewer(TestFixtures.viewerApprover(AUTHOR_ID));

        assertThatThrownBy(() -> service.approve(DOCUMENT_ID, null, AUDIT))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("document.approve.own-document")
                .extracting("code").isEqualTo(BusinessErrorCode.FORBIDDEN);

        assertThat(document.getWorkflowStatus()).isEqualTo(DocumentWorkflowStatus.IN_REVIEW);
        verifyNothingPersisted();
    }

    @Test
    void approve_throwsForbidden_whenAdminApproverIsAuthor() {
        User adminAuthor = TestFixtures.userAdmin(ADMIN_ID);
        Document document = TestFixtures.documentInReviewInCycle(DOCUMENT_ID, category, adminAuthor, 1);
        givenLocked(document);
        givenViewer(TestFixtures.viewerAdminApprover(ADMIN_ID));

        assertThatThrownBy(() -> service.approve(DOCUMENT_ID, null, ADMIN_AUDIT))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("document.approve.own-document");

        verifyNothingPersisted();
    }

    @Test
    void approve_succeeds_whenAdminApproverIsNotAuthor() {
        Document document = givenInReviewWithHash();
        givenViewer(TestFixtures.viewerAdminApprover(ADMIN_ID));

        service.approve(DOCUMENT_ID, null, ADMIN_AUDIT);

        assertThat(document.getWorkflowStatus()).isEqualTo(DocumentWorkflowStatus.APPROVED);
        assertThat(capturedEvent().getUserId()).isEqualTo(ADMIN_ID);
    }

    @Test
    void approve_propagatesAccessDenied_andSkipsPermissionCheck_whenDocumentNotVisible() {
        Document document = givenInReviewWithHash();
        doThrow(new BusinessRuleException(BusinessErrorCode.FORBIDDEN, "document.access.forbidden"))
                .when(documentAccessValidator).validateAccess(document, APPROVER_AUDIT);

        assertThatThrownBy(() -> service.approve(DOCUMENT_ID, null, APPROVER_AUDIT))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("document.access.forbidden");

        verify(documentViewerResolver, never()).current();
        verifyNothingPersisted();
    }

    @Test
    void approve_checksAccessBeforePermission() {
        Document document = givenInReviewWithHash();
        givenViewer(TestFixtures.viewerApprover(APPROVER_ID));

        service.approve(DOCUMENT_ID, null, APPROVER_AUDIT);

        InOrder order = inOrder(documentAccessValidator, documentViewerResolver);
        order.verify(documentAccessValidator).validateAccess(document, APPROVER_AUDIT);
        order.verify(documentViewerResolver).current();
    }

    // ------------------------------------------------------------------
    // US3 — conflicto de estado y documento inexistente
    // ------------------------------------------------------------------

    static Stream<BiFunction<Category, User, Document>> notInReviewDocuments() {
        return Stream.of(
                (c, u) -> TestFixtures.documentDraft(DOCUMENT_ID, c, u),
                (c, u) -> TestFixtures.documentApproved(DOCUMENT_ID, c, u),
                (c, u) -> TestFixtures.documentArchived(DOCUMENT_ID, c, u),
                (c, u) -> TestFixtures.documentActive(DOCUMENT_ID, c, u));
    }

    @ParameterizedTest
    @MethodSource("notInReviewDocuments")
    void approve_throwsConflict_whenNotInReview(BiFunction<Category, User, Document> factory) {
        Document document = givenLocked(factory.apply(category, author));
        DocumentWorkflowStatus originalStatus = document.getWorkflowStatus();
        givenViewer(TestFixtures.viewerApprover(APPROVER_ID));

        assertThatThrownBy(() -> service.approve(DOCUMENT_ID, null, APPROVER_AUDIT))
                .isInstanceOf(ConflictException.class)
                .hasMessage("document.workflow.already-processed");

        assertThat(document.getWorkflowStatus()).isEqualTo(originalStatus);
        verifyNothingPersisted();
    }

    @Test
    void approve_throwsForbiddenNotConflict_whenUnauthorizedUserTargetsApprovedDocument() {
        givenLocked(TestFixtures.documentApproved(DOCUMENT_ID, category, author));
        givenViewer(TestFixtures.viewerEditor(APPROVER_ID));

        assertThatThrownBy(() -> service.approve(DOCUMENT_ID, null, APPROVER_AUDIT))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("document.approve.forbidden");
    }

    @Test
    void approve_throwsNotFound_whenDocumentMissingOrDeleted() {
        when(documentRepository.findForUpdateByIdAndStatus(DOCUMENT_ID, DocumentStatus.ACTIVE))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.approve(DOCUMENT_ID, null, APPROVER_AUDIT))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("document.not-found");

        verifyNoInteractions(documentAccessValidator);
        verifyNothingPersisted();
    }

    @Test
    void approve_locksRow_viaFindForUpdate() {
        givenInReviewWithHash();
        givenViewer(TestFixtures.viewerApprover(APPROVER_ID));

        service.approve(DOCUMENT_ID, null, APPROVER_AUDIT);

        verify(documentRepository).findForUpdateByIdAndStatus(DOCUMENT_ID, DocumentStatus.ACTIVE);
        verify(documentRepository, never()).findByIdAndStatus(any(), any());
    }

    // ==================================================================
    // HU-38 — devolución con observaciones
    // ==================================================================

    private Document givenInReview() {
        return givenLocked(TestFixtures.documentInReviewInCycle(DOCUMENT_ID, category, author, 1));
    }

    private ReturnDocumentResponseDto returnAsApprover() {
        return service.returnToAuthor(DOCUMENT_ID, TestFixtures.returnDocumentRequest(OBSERVATIONS), APPROVER_AUDIT);
    }

    // ------------------------------------------------------------------
    // US1 — el aprobador devuelve al autor
    // ------------------------------------------------------------------

    @Test
    void returnToAuthor_movesToDraft_whenApproverIsNotAuthor() {
        Document document = givenInReview();
        givenViewer(TestFixtures.viewerApprover(APPROVER_ID));

        returnAsApprover();

        assertThat(document.getWorkflowStatus()).isEqualTo(DocumentWorkflowStatus.DRAFT);
        verify(documentRepository).save(document);
    }

    @Test
    void returnToAuthor_keepsCycleNumber_whenReturning() {
        Document document = givenInReview();
        givenViewer(TestFixtures.viewerApprover(APPROVER_ID));

        returnAsApprover();

        assertThat(document.getCycleNumber()).isEqualTo(1);
    }

    @Test
    void returnToAuthor_recordsReturnedEvent_withCycleAndObservations() {
        givenInReview().setFileHash(FILE_HASH);
        givenViewer(TestFixtures.viewerApprover(APPROVER_ID));

        returnAsApprover();

        DocumentApprovalEvent event = capturedEvent();
        assertThat(event.getDocumentId()).isEqualTo(DOCUMENT_ID);
        assertThat(event.getCycleNumber()).isEqualTo(1);
        assertThat(event.getEventType()).isEqualTo(DocumentApprovalEventType.RETURNED);
        assertThat(event.getUserId()).isEqualTo(APPROVER_ID);
        assertThat(event.getComment()).isEqualTo(OBSERVATIONS);
        assertThat(event.getFileHashAtEvent()).isNull();
    }

    @Test
    void returnToAuthor_trimsObservations_whenSurroundedBySpaces() {
        givenInReview();
        givenViewer(TestFixtures.viewerApprover(APPROVER_ID));

        service.returnToAuthor(DOCUMENT_ID, TestFixtures.returnDocumentRequest("  " + OBSERVATIONS + "  "),
                APPROVER_AUDIT);

        assertThat(capturedEvent().getComment()).isEqualTo(OBSERVATIONS);
    }

    @Test
    void returnToAuthor_logsReturnDoc_withCycleDetail() {
        givenInReview();
        givenViewer(TestFixtures.viewerApprover(APPROVER_ID));

        returnAsApprover();

        verify(activityLogService).record(ActivityAction.RETURN_DOC, APPROVER_AUDIT, DOCUMENT_ID, "cycle_number: 1");
    }

    @Test
    void returnToAuthor_returnsResponse_withReturnerDateAndMessage() {
        givenInReview();
        givenViewer(TestFixtures.viewerApprover(APPROVER_ID));

        ReturnDocumentResponseDto response = returnAsApprover();

        assertThat(response.id()).isEqualTo(DOCUMENT_ID);
        assertThat(response.workflowStatus()).isEqualTo("DRAFT");
        assertThat(response.cycleNumber()).isEqualTo(1);
        assertThat(response.returnedBy()).isEqualTo(APPROVER_ID);
        assertThat(response.returnedAt()).isEqualTo(TestFixtures.FIXED_CREATED_AT);
        assertThat(response.comment()).isEqualTo(OBSERVATIONS);
        assertThat(response.message()).isEqualTo("document.returned.success");
    }

    @Test
    void returnToAuthor_allowsResubmission_inNextCycle() {
        Document document = givenInReview();
        givenViewer(TestFixtures.viewerApprover(APPROVER_ID));
        returnAsApprover();

        givenViewer(TestFixtures.viewerEditor(AUTHOR_ID));
        service.submitForReview(DOCUMENT_ID, null, AUDIT);

        assertThat(document.getWorkflowStatus()).isEqualTo(DocumentWorkflowStatus.IN_REVIEW);
        assertThat(document.getCycleNumber()).isEqualTo(2);
        verify(eventRepository, times(2)).save(any(DocumentApprovalEvent.class));
    }

    @Test
    void returnToAuthor_throwsIllegalArgument_whenAuditIsNull() {
        assertThatThrownBy(() -> service.returnToAuthor(DOCUMENT_ID,
                TestFixtures.returnDocumentRequest(OBSERVATIONS), null))
                .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(documentRepository, eventRepository, activityLogService);
    }

    // ------------------------------------------------------------------
    // US3 — solo un aprobador autorizado, distinto del autor
    // ------------------------------------------------------------------

    @Test
    void returnToAuthor_throwsForbidden_whenEditorLacksApprovalPermission() {
        Document document = givenInReview();
        givenViewer(TestFixtures.viewerEditor(APPROVER_ID));

        assertThatThrownBy(this::returnAsApprover)
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("document.approve.forbidden")
                .extracting("code").isEqualTo(BusinessErrorCode.FORBIDDEN);

        assertThat(document.getWorkflowStatus()).isEqualTo(DocumentWorkflowStatus.IN_REVIEW);
        verifyNothingPersisted();
    }

    @Test
    void returnToAuthor_throwsForbidden_whenAdminLacksApprovalPermission() {
        Document document = givenInReview();
        givenViewer(TestFixtures.viewerAdmin(ADMIN_ID));

        assertThatThrownBy(() -> service.returnToAuthor(DOCUMENT_ID,
                TestFixtures.returnDocumentRequest(OBSERVATIONS), ADMIN_AUDIT))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("document.approve.forbidden");

        assertThat(document.getWorkflowStatus()).isEqualTo(DocumentWorkflowStatus.IN_REVIEW);
        verifyNothingPersisted();
    }

    @Test
    void returnToAuthor_throwsForbidden_whenApproverIsAuthor() {
        Document document = givenInReview();
        givenViewer(TestFixtures.viewerApprover(AUTHOR_ID));

        assertThatThrownBy(() -> service.returnToAuthor(DOCUMENT_ID,
                TestFixtures.returnDocumentRequest(OBSERVATIONS), AUDIT))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("document.approve.own-document")
                .extracting("code").isEqualTo(BusinessErrorCode.FORBIDDEN);

        assertThat(document.getWorkflowStatus()).isEqualTo(DocumentWorkflowStatus.IN_REVIEW);
        verifyNothingPersisted();
    }

    @Test
    void returnToAuthor_throwsForbidden_whenAdminApproverIsAuthor() {
        User adminAuthor = TestFixtures.userAdmin(ADMIN_ID);
        givenLocked(TestFixtures.documentInReviewInCycle(DOCUMENT_ID, category, adminAuthor, 1));
        givenViewer(TestFixtures.viewerAdminApprover(ADMIN_ID));

        assertThatThrownBy(() -> service.returnToAuthor(DOCUMENT_ID,
                TestFixtures.returnDocumentRequest(OBSERVATIONS), ADMIN_AUDIT))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("document.approve.own-document");

        verifyNothingPersisted();
    }

    @Test
    void returnToAuthor_succeeds_whenAdminApproverIsNotAuthor() {
        Document document = givenInReview();
        givenViewer(TestFixtures.viewerAdminApprover(ADMIN_ID));

        service.returnToAuthor(DOCUMENT_ID, TestFixtures.returnDocumentRequest(OBSERVATIONS), ADMIN_AUDIT);

        assertThat(document.getWorkflowStatus()).isEqualTo(DocumentWorkflowStatus.DRAFT);
        assertThat(capturedEvent().getUserId()).isEqualTo(ADMIN_ID);
    }

    @Test
    void returnToAuthor_propagatesAccessDenied_andSkipsPermissionCheck_whenDocumentNotVisible() {
        Document document = givenInReview();
        doThrow(new BusinessRuleException(BusinessErrorCode.FORBIDDEN, "document.access.forbidden"))
                .when(documentAccessValidator).validateAccess(document, APPROVER_AUDIT);

        assertThatThrownBy(this::returnAsApprover)
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("document.access.forbidden");

        verify(documentViewerResolver, never()).current();
        verifyNothingPersisted();
    }

    // ------------------------------------------------------------------
    // US4 — conflicto de estado y documento inexistente
    // ------------------------------------------------------------------

    @ParameterizedTest
    @MethodSource("notInReviewDocuments")
    void returnToAuthor_throwsConflict_whenNotInReview(BiFunction<Category, User, Document> factory) {
        Document document = givenLocked(factory.apply(category, author));
        DocumentWorkflowStatus originalStatus = document.getWorkflowStatus();
        givenViewer(TestFixtures.viewerApprover(APPROVER_ID));

        assertThatThrownBy(this::returnAsApprover)
                .isInstanceOf(ConflictException.class)
                .hasMessage("document.workflow.already-processed");

        assertThat(document.getWorkflowStatus()).isEqualTo(originalStatus);
        verifyNothingPersisted();
    }

    @Test
    void returnToAuthor_throwsConflict_whenReturnedTwice() {
        givenInReview();
        givenViewer(TestFixtures.viewerApprover(APPROVER_ID));
        returnAsApprover();

        assertThatThrownBy(this::returnAsApprover)
                .isInstanceOf(ConflictException.class)
                .hasMessage("document.workflow.already-processed");

        verify(eventRepository, times(1)).save(any(DocumentApprovalEvent.class));
        verify(activityLogService, times(1)).record(any(), any(), anyLong(), anyString());
    }

    @Test
    void approve_throwsConflict_whenDocumentAlreadyReturned() {
        Document document = givenInReview();
        givenViewer(TestFixtures.viewerApprover(APPROVER_ID));
        returnAsApprover();

        assertThatThrownBy(() -> service.approve(DOCUMENT_ID, null, APPROVER_AUDIT))
                .isInstanceOf(ConflictException.class)
                .hasMessage("document.workflow.already-processed");

        assertThat(document.getWorkflowStatus()).isEqualTo(DocumentWorkflowStatus.DRAFT);
        assertThat(capturedEvent().getEventType()).isEqualTo(DocumentApprovalEventType.RETURNED);
    }

    @Test
    void returnToAuthor_throwsForbiddenNotConflict_whenUnauthorizedUserTargetsApprovedDocument() {
        givenLocked(TestFixtures.documentApproved(DOCUMENT_ID, category, author));
        givenViewer(TestFixtures.viewerEditor(APPROVER_ID));

        assertThatThrownBy(this::returnAsApprover)
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("document.approve.forbidden");
    }

    @Test
    void returnToAuthor_throwsNotFound_whenDocumentMissingOrDeleted() {
        when(documentRepository.findForUpdateByIdAndStatus(DOCUMENT_ID, DocumentStatus.ACTIVE))
                .thenReturn(Optional.empty());

        assertThatThrownBy(this::returnAsApprover)
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("document.not-found");

        verifyNoInteractions(documentAccessValidator);
        verifyNothingPersisted();
    }

    @Test
    void returnToAuthor_locksRow_viaFindForUpdate() {
        givenInReview();
        givenViewer(TestFixtures.viewerApprover(APPROVER_ID));

        returnAsApprover();

        verify(documentRepository).findForUpdateByIdAndStatus(DOCUMENT_ID, DocumentStatus.ACTIVE);
        verify(documentRepository, never()).findByIdAndStatus(any(), any());
    }

    // ------------------------------------------------------------------
    // Coherencia del indicador canApprove con aprobar y devolver (spec 008, FR-004)
    // ------------------------------------------------------------------

    static Stream<Arguments> reviewResolutionMatrix() {
        List<Function<Long, DocumentViewer>> viewers = List.of(
                TestFixtures::viewerReader, TestFixtures::viewerEditor, TestFixtures::viewerAdmin,
                TestFixtures::viewerApprover, TestFixtures::viewerAdminApprover);
        return viewers.stream().flatMap(viewer -> Stream.of(true, false).flatMap(viewerIsAuthor ->
                Stream.of(DocumentWorkflowStatus.values()).flatMap(status ->
                        Stream.of(SensitivityLevel.values()).map(level -> {
                            DocumentViewer resolved = viewer.apply(APPROVER_ID);
                            return Arguments.of(resolved.role() + (resolved.activeApprover() ? "+approver" : ""),
                                    resolved, viewerIsAuthor, status, level);
                        }))));
    }

    @ParameterizedTest(name = "{0} author={2} {3} {4}")
    @MethodSource("reviewResolutionMatrix")
    void canResolveReviewOf_matchesApproveAndReturnOutcome_forEveryViewerAndDocument(
            String label, DocumentViewer viewer, boolean viewerIsAuthor,
            DocumentWorkflowStatus status, SensitivityLevel level) {
        // Validador de acceso real: la sensibilidad (HU-29) y la visibilidad por estado (HU-42) se evalúan de verdad.
        DocumentAccessValidator realAccessValidator =
                new DocumentAccessValidator(activityLogService, messageResolver, documentViewerResolver);
        DocumentWorkflowServiceImpl workflow = new DocumentWorkflowServiceImpl(documentRepository, eventRepository,
                realAccessValidator, documentViewerResolver, activityLogService, messageResolver, documentMapper);
        Long authorId = viewerIsAuthor ? APPROVER_ID : AUTHOR_ID;
        Document forApprove = documentFor(authorId, status, level);
        Document forReturn = documentFor(authorId, status, level);
        when(documentViewerResolver.current()).thenReturn(viewer);
        when(documentRepository.findForUpdateByIdAndStatus(DOCUMENT_ID, DocumentStatus.ACTIVE))
                .thenReturn(Optional.of(forApprove), Optional.of(forReturn));

        boolean expected = viewer.canResolveReviewOf(documentFor(authorId, status, level));

        assertThat(succeeds(() -> workflow.approve(DOCUMENT_ID,
                TestFixtures.approveDocumentRequest(null), APPROVER_AUDIT)))
                .as("approve").isEqualTo(expected);
        assertThat(succeeds(() -> workflow.returnToAuthor(DOCUMENT_ID,
                TestFixtures.returnDocumentRequest(OBSERVATIONS), APPROVER_AUDIT)))
                .as("returnToAuthor").isEqualTo(expected);
    }

    private Document documentFor(Long authorId, DocumentWorkflowStatus status, SensitivityLevel level) {
        Document document = TestFixtures.documentInReviewWithSensitivity(
                DOCUMENT_ID, category, TestFixtures.userEditor(authorId), level);
        document.setWorkflowStatus(status);
        return document;
    }

    /** true si la transición se acepta; false si se rechaza por acceso, permiso, autoría (403) o estado (409). */
    private static boolean succeeds(Runnable transition) {
        try {
            transition.run();
            return true;
        } catch (BusinessRuleException | ConflictException rejected) {
            return false;
        }
    }
}
