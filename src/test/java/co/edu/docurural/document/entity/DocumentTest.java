package co.edu.docurural.document.entity;

import co.edu.docurural.category.entity.Category;
import co.edu.docurural.document.enums.DocumentWorkflowStatus;
import co.edu.docurural.support.TestFixtures;
import co.edu.docurural.user.enums.UserRole;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;

/** Reglas de edición y eliminación por estado del flujo (HU-40). */
class DocumentTest {

    private static final Category CATEGORY = TestFixtures.categoryRequiringApproval(1L, "Actas");

    private static Document documentIn(DocumentWorkflowStatus workflowStatus) {
        Document document = TestFixtures.documentActive(48L, CATEGORY, TestFixtures.userEditor(33L));
        document.setWorkflowStatus(workflowStatus);
        return document;
    }

    @ParameterizedTest(name = "{0} con rol {1} → bloqueado={2}")
    @CsvSource({
            "NOT_REQUIRED, ADMIN,  false",
            "NOT_REQUIRED, EDITOR, false",
            "NOT_REQUIRED, READER, false",
            "DRAFT,        ADMIN,  false",
            "DRAFT,        EDITOR, false",
            "DRAFT,        READER, false",
            "IN_REVIEW,    ADMIN,  true",
            "IN_REVIEW,    EDITOR, true",
            "IN_REVIEW,    READER, true",
            "APPROVED,     ADMIN,  false",
            "APPROVED,     EDITOR, true",
            "APPROVED,     READER, true",
            "ARCHIVED,     ADMIN,  true",
            "ARCHIVED,     EDITOR, true",
            "ARCHIVED,     READER, true"
    })
    void isMetadataLockedFor_followsStateRoleMatrix(DocumentWorkflowStatus workflowStatus, UserRole role,
                                                    boolean expected) {
        assertThat(documentIn(workflowStatus).isMetadataLockedFor(role)).isEqualTo(expected);
    }

    @ParameterizedTest
    @EnumSource(DocumentWorkflowStatus.class)
    void requiresChangeReason_isTrueOnlyWhenApproved(DocumentWorkflowStatus workflowStatus) {
        assertThat(documentIn(workflowStatus).requiresChangeReason())
                .isEqualTo(workflowStatus == DocumentWorkflowStatus.APPROVED);
    }

    @ParameterizedTest
    @EnumSource(DocumentWorkflowStatus.class)
    void isDeletable_isTrueOnlyWhenDraftOrNotRequired(DocumentWorkflowStatus workflowStatus) {
        assertThat(documentIn(workflowStatus).isDeletable())
                .isEqualTo(workflowStatus == DocumentWorkflowStatus.DRAFT
                        || workflowStatus == DocumentWorkflowStatus.NOT_REQUIRED);
    }
}
