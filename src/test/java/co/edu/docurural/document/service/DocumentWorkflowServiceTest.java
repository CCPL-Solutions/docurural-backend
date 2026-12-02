package co.edu.docurural.document.service;

import co.edu.docurural.activitylog.enums.ActivityAction;
import co.edu.docurural.activitylog.service.ActivityLogService;
import co.edu.docurural.category.entity.Category;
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
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.function.BiFunction;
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
}
