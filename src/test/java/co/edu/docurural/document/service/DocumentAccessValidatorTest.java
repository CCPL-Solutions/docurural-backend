package co.edu.docurural.document.service;

import co.edu.docurural.activitylog.enums.ActivityAction;
import co.edu.docurural.activitylog.service.ActivityLogService;
import co.edu.docurural.category.entity.Category;
import co.edu.docurural.document.entity.Document;
import co.edu.docurural.document.enums.DocumentWorkflowStatus;
import co.edu.docurural.shared.audit.AuditContext;
import co.edu.docurural.shared.enums.SensitivityLevel;
import co.edu.docurural.shared.exception.BusinessErrorCode;
import co.edu.docurural.shared.exception.BusinessRuleException;
import co.edu.docurural.shared.util.MessageResolver;
import co.edu.docurural.support.TestFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DocumentAccessValidatorTest {

    private static final Long VIEWER_ID = 10L;
    private static final Long OTHER_AUTHOR_ID = 99L;
    private static final AuditContext AUDIT = new AuditContext(VIEWER_ID, "127.0.0.1");
    private static final Category CATEGORY = TestFixtures.categoryActive(1L, "Actas");

    @Mock
    ActivityLogService activityLogService;
    @Mock
    MessageResolver messageResolver;
    @Mock
    DocumentViewerResolver documentViewerResolver;

    @InjectMocks
    DocumentAccessValidator documentAccessValidator;

    @BeforeEach
    void setUpMessages() {
        lenient().when(messageResolver.get(anyString()))
                .thenAnswer(inv -> inv.getArgument(0));
    }

    private Document officialDocument(Long id, SensitivityLevel sensitivity) {
        return TestFixtures.documentActive(id, CATEGORY, TestFixtures.userEditor(OTHER_AUTHOR_ID), sensitivity);
    }

    private Document draftBy(Long id, Long authorId, SensitivityLevel sensitivity) {
        Document draft = TestFixtures.documentActive(id, CATEGORY, TestFixtures.userEditor(authorId), sensitivity);
        draft.setWorkflowStatus(DocumentWorkflowStatus.DRAFT);
        return draft;
    }

    private Document inReviewBy(Long id, Long authorId) {
        return TestFixtures.documentInReview(id, CATEGORY, TestFixtures.userEditor(authorId));
    }

    private void verifyNoDenial() {
        verify(activityLogService, never()).record(any(), any(), any(), any());
    }

    // ------------------------------------------------------------------
    // Sensibilidad (HU-29), comportamiento previo
    // ------------------------------------------------------------------

    @Test
    void validateAccess_doesNothing_whenUserIsAdmin() {
        when(documentViewerResolver.current()).thenReturn(TestFixtures.viewerAdmin(VIEWER_ID));

        documentAccessValidator.validateAccess(officialDocument(1L, SensitivityLevel.CONFIDENTIAL), AUDIT);

        verifyNoDenial();
    }

    @Test
    void validateAccess_doesNothing_whenDocumentIsInternal() {
        when(documentViewerResolver.current()).thenReturn(TestFixtures.viewerReader(VIEWER_ID));

        documentAccessValidator.validateAccess(officialDocument(1L, SensitivityLevel.INTERNAL), AUDIT);

        verifyNoDenial();
    }

    @Test
    void validateAccess_throwsExceptionAndLogs_whenDocumentRestrictedAndUserReader() {
        when(documentViewerResolver.current()).thenReturn(TestFixtures.viewerReader(VIEWER_ID));
        Document doc = officialDocument(1L, SensitivityLevel.RESTRICTED);

        assertThatThrownBy(() -> documentAccessValidator.validateAccess(doc, AUDIT))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("document.access.forbidden");

        String expectedDetail = "document_id: 1, sensitivity_level: RESTRICTED, user_role: READER";
        verify(activityLogService).record(ActivityAction.ACCESS_DENIED, AUDIT, 1L, expectedDetail);
    }

    @Test
    void validateAccess_throwsExceptionAndLogs_whenDocumentConfidentialAndUserEditor() {
        when(documentViewerResolver.current()).thenReturn(TestFixtures.viewerEditor(VIEWER_ID));
        Document doc = officialDocument(2L, SensitivityLevel.CONFIDENTIAL);

        assertThatThrownBy(() -> documentAccessValidator.validateAccess(doc, AUDIT))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("document.access.forbidden");

        String expectedDetail = "document_id: 2, sensitivity_level: CONFIDENTIAL, user_role: EDITOR";
        verify(activityLogService).record(ActivityAction.ACCESS_DENIED, AUDIT, 2L, expectedDetail);
    }

    // ------------------------------------------------------------------
    // Estado del flujo (HU-42)
    // ------------------------------------------------------------------

    @Test
    void validateAccess_throwsAndLogsWorkflowDetail_whenReaderAndDraft() {
        when(documentViewerResolver.current()).thenReturn(TestFixtures.viewerReader(VIEWER_ID));
        Document doc = draftBy(48L, OTHER_AUTHOR_ID, SensitivityLevel.INTERNAL);

        assertThatThrownBy(() -> documentAccessValidator.validateAccess(doc, AUDIT))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("document.access.forbidden")
                .satisfies(ex -> assertThat(((BusinessRuleException) ex).getCode())
                        .isEqualTo(BusinessErrorCode.FORBIDDEN));

        verify(activityLogService).record(ActivityAction.ACCESS_DENIED, AUDIT, 48L,
                "document_id: 48, workflow_status: DRAFT, user_role: READER");
    }

    @Test
    void validateAccess_throwsAndLogsWorkflowDetail_whenEditorNotAuthorAndInReview() {
        when(documentViewerResolver.current()).thenReturn(TestFixtures.viewerEditor(VIEWER_ID));
        Document doc = inReviewBy(49L, OTHER_AUTHOR_ID);

        assertThatThrownBy(() -> documentAccessValidator.validateAccess(doc, AUDIT))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("document.access.forbidden");

        verify(activityLogService).record(ActivityAction.ACCESS_DENIED, AUDIT, 49L,
                "document_id: 49, workflow_status: IN_REVIEW, user_role: EDITOR");
    }

    @Test
    void validateAccess_doesNothing_whenEditorIsAuthorOfDraft() {
        when(documentViewerResolver.current()).thenReturn(TestFixtures.viewerEditor(VIEWER_ID));

        documentAccessValidator.validateAccess(draftBy(48L, VIEWER_ID, SensitivityLevel.INTERNAL), AUDIT);

        verifyNoDenial();
    }

    @Test
    void validateAccess_doesNothing_whenApproverAndInReview() {
        when(documentViewerResolver.current()).thenReturn(TestFixtures.viewerApprover(VIEWER_ID));

        documentAccessValidator.validateAccess(inReviewBy(49L, OTHER_AUTHOR_ID), AUDIT);

        verifyNoDenial();
    }

    @Test
    void validateAccess_doesNothing_whenAdminWithoutApproveAndDraft() {
        when(documentViewerResolver.current()).thenReturn(TestFixtures.viewerAdmin(VIEWER_ID));

        documentAccessValidator.validateAccess(draftBy(48L, OTHER_AUTHOR_ID, SensitivityLevel.INTERNAL), AUDIT);

        verifyNoDenial();
    }

    @Test
    void validateAccess_doesNothing_whenReaderAndArchived() {
        when(documentViewerResolver.current()).thenReturn(TestFixtures.viewerReader(VIEWER_ID));
        Document archived = TestFixtures.documentArchived(50L, CATEGORY, TestFixtures.userEditor(OTHER_AUTHOR_ID));

        documentAccessValidator.validateAccess(archived, AUDIT);

        verifyNoDenial();
    }

    @Test
    void validateAccess_logsSensitivityDetail_whenRestrictedDraftAndEditorAuthor() {
        when(documentViewerResolver.current()).thenReturn(TestFixtures.viewerEditor(VIEWER_ID));
        Document doc = draftBy(51L, VIEWER_ID, SensitivityLevel.RESTRICTED);

        assertThatThrownBy(() -> documentAccessValidator.validateAccess(doc, AUDIT))
                .isInstanceOf(BusinessRuleException.class);

        verify(activityLogService).record(ActivityAction.ACCESS_DENIED, AUDIT, 51L,
                "document_id: 51, sensitivity_level: RESTRICTED, user_role: EDITOR");
        verify(activityLogService, times(1)).record(any(), any(), any(), any());
    }
}
