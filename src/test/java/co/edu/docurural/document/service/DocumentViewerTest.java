package co.edu.docurural.document.service;

import co.edu.docurural.category.entity.Category;
import co.edu.docurural.document.entity.Document;
import co.edu.docurural.document.enums.DocumentWorkflowStatus;
import co.edu.docurural.shared.enums.SensitivityLevel;
import co.edu.docurural.support.TestFixtures;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class DocumentViewerTest {

    private static final Long VIEWER_ID = 10L;
    private static final Long OTHER_AUTHOR_ID = 99L;

    static Stream<Arguments> sensitivityMatrix() {
        return Stream.of(
                Arguments.of("admin", TestFixtures.viewerAdmin(VIEWER_ID), SensitivityLevel.INTERNAL, true),
                Arguments.of("admin", TestFixtures.viewerAdmin(VIEWER_ID), SensitivityLevel.RESTRICTED, true),
                Arguments.of("admin", TestFixtures.viewerAdmin(VIEWER_ID), SensitivityLevel.CONFIDENTIAL, true),
                Arguments.of("approver", TestFixtures.viewerApprover(VIEWER_ID), SensitivityLevel.INTERNAL, true),
                Arguments.of("approver", TestFixtures.viewerApprover(VIEWER_ID), SensitivityLevel.RESTRICTED, false),
                Arguments.of("approver", TestFixtures.viewerApprover(VIEWER_ID), SensitivityLevel.CONFIDENTIAL, false),
                Arguments.of("editor", TestFixtures.viewerEditor(VIEWER_ID), SensitivityLevel.INTERNAL, true),
                Arguments.of("editor", TestFixtures.viewerEditor(VIEWER_ID), SensitivityLevel.RESTRICTED, false),
                Arguments.of("editor", TestFixtures.viewerEditor(VIEWER_ID), SensitivityLevel.CONFIDENTIAL, false),
                Arguments.of("reader", TestFixtures.viewerReader(VIEWER_ID), SensitivityLevel.INTERNAL, true),
                Arguments.of("reader", TestFixtures.viewerReader(VIEWER_ID), SensitivityLevel.RESTRICTED, false),
                Arguments.of("reader", TestFixtures.viewerReader(VIEWER_ID), SensitivityLevel.CONFIDENTIAL, false));
    }

    @ParameterizedTest(name = "{0} / {2} -> {3}")
    @MethodSource("sensitivityMatrix")
    void canSeeSensitivity_followsHu29Matrix(String label, DocumentViewer viewer,
                                             SensitivityLevel level, boolean expected) {
        assertThat(viewer.canSeeSensitivity(level)).isEqualTo(expected);
    }

    @ParameterizedTest
    @EnumSource(DocumentWorkflowStatus.class)
    void canSeeWorkflowOf_returnsTrueForEveryStatus_whenAdmin(DocumentWorkflowStatus status) {
        assertThat(TestFixtures.viewerAdmin(VIEWER_ID).canSeeWorkflowOf(status, OTHER_AUTHOR_ID)).isTrue();
    }

    @ParameterizedTest
    @EnumSource(DocumentWorkflowStatus.class)
    void canSeeWorkflowOf_returnsTrueForEveryStatus_whenActiveApprover(DocumentWorkflowStatus status) {
        assertThat(TestFixtures.viewerApprover(VIEWER_ID).canSeeWorkflowOf(status, OTHER_AUTHOR_ID)).isTrue();
    }

    @ParameterizedTest
    @EnumSource(DocumentWorkflowStatus.class)
    void canSeeWorkflowOf_returnsTrueForEveryStatus_whenAuthor(DocumentWorkflowStatus status) {
        assertThat(TestFixtures.viewerEditor(VIEWER_ID).canSeeWorkflowOf(status, VIEWER_ID)).isTrue();
    }

    @ParameterizedTest
    @EnumSource(value = DocumentWorkflowStatus.class, names = {"NOT_REQUIRED", "APPROVED", "ARCHIVED"})
    void canSeeWorkflowOf_returnsTrueForOfficialStatuses_whenNotAuthorNorApprover(DocumentWorkflowStatus status) {
        assertThat(TestFixtures.viewerEditor(VIEWER_ID).canSeeWorkflowOf(status, OTHER_AUTHOR_ID)).isTrue();
        assertThat(TestFixtures.viewerReader(VIEWER_ID).canSeeWorkflowOf(status, OTHER_AUTHOR_ID)).isTrue();
    }

    @ParameterizedTest
    @EnumSource(value = DocumentWorkflowStatus.class, names = {"DRAFT", "IN_REVIEW"})
    void canSeeWorkflowOf_returnsFalseForUnofficialStatuses_whenNotAuthorNorApprover(DocumentWorkflowStatus status) {
        assertThat(TestFixtures.viewerEditor(VIEWER_ID).canSeeWorkflowOf(status, OTHER_AUTHOR_ID)).isFalse();
        assertThat(TestFixtures.viewerReader(VIEWER_ID).canSeeWorkflowOf(status, OTHER_AUTHOR_ID)).isFalse();
    }

    @Test
    void canSeeSensitivity_returnsFalse_whenAuthorEditorAndRestrictedDraft() {
        DocumentViewer author = TestFixtures.viewerEditor(VIEWER_ID);

        assertThat(author.canSeeWorkflowOf(DocumentWorkflowStatus.DRAFT, VIEWER_ID)).isTrue();
        assertThat(author.canSeeSensitivity(SensitivityLevel.RESTRICTED)).isFalse();
    }

    @Test
    void canSeeSensitivity_returnsFalse_whenApproverEditorAndConfidential() {
        DocumentViewer approver = TestFixtures.viewerApprover(VIEWER_ID);

        assertThat(approver.canSeeWorkflowOf(DocumentWorkflowStatus.IN_REVIEW, OTHER_AUTHOR_ID)).isTrue();
        assertThat(approver.canSeeSensitivity(SensitivityLevel.CONFIDENTIAL)).isFalse();
    }

    @Test
    void visibleWorkflowStatuses_returnsOfficialOnly_whenReader() {
        assertThat(TestFixtures.viewerReader(VIEWER_ID).visibleWorkflowStatuses())
                .containsExactly(DocumentWorkflowStatus.NOT_REQUIRED,
                        DocumentWorkflowStatus.APPROVED, DocumentWorkflowStatus.ARCHIVED);
    }

    @Test
    void visibleWorkflowStatuses_returnsAllFive_whenEditor() {
        assertThat(TestFixtures.viewerEditor(VIEWER_ID).visibleWorkflowStatuses())
                .containsExactlyElementsOf(List.of(DocumentWorkflowStatus.values()));
    }

    @Test
    void visibleWorkflowStatuses_returnsAllFive_whenAdmin() {
        assertThat(TestFixtures.viewerAdmin(VIEWER_ID).visibleWorkflowStatuses())
                .hasSize(5);
    }

    @Test
    void parse_returnsStatus_whenCaseDiffers() {
        assertThat(DocumentWorkflowStatus.parse(" in_review ")).contains(DocumentWorkflowStatus.IN_REVIEW);
    }

    @Test
    void parse_returnsEmpty_whenUnknown() {
        assertThat(DocumentWorkflowStatus.parse("FOO")).isEmpty();
    }

    @Test
    void parse_returnsEmpty_whenBlankOrNull() {
        assertThat(DocumentWorkflowStatus.parse("  ")).isEmpty();
        assertThat(DocumentWorkflowStatus.parse(null)).isEmpty();
    }

    // ------------------------------------------------------------------
    // isAuthorOf() / canResolveReviewOf() — HU-37/HU-38 criterio 1
    // ------------------------------------------------------------------

    private static final Category CATEGORY = TestFixtures.categoryRequiringApproval(1L, "Actas");

    private static Document inReviewBy(Long authorId) {
        return TestFixtures.documentInReview(48L, CATEGORY, TestFixtures.userEditor(authorId));
    }

    private static Document inReviewBy(Long authorId, SensitivityLevel level) {
        return TestFixtures.documentInReviewWithSensitivity(48L, CATEGORY, TestFixtures.userEditor(authorId), level);
    }

    @Test
    void isAuthorOf_returnsTrue_whenViewerUploadedDocument() {
        assertThat(TestFixtures.viewerApprover(VIEWER_ID).isAuthorOf(inReviewBy(VIEWER_ID))).isTrue();
    }

    @Test
    void isAuthorOf_returnsFalse_whenOtherUserUploadedDocument() {
        assertThat(TestFixtures.viewerApprover(VIEWER_ID).isAuthorOf(inReviewBy(OTHER_AUTHOR_ID))).isFalse();
    }

    @Test
    void canResolveReviewOf_returnsTrue_whenEditorApproverIsNotAuthorAndDocumentInReview() {
        assertThat(TestFixtures.viewerApprover(VIEWER_ID).canResolveReviewOf(inReviewBy(OTHER_AUTHOR_ID))).isTrue();
    }

    @Test
    void canResolveReviewOf_returnsTrue_whenAdminApproverIsNotAuthorAndDocumentInReview() {
        assertThat(TestFixtures.viewerAdminApprover(VIEWER_ID).canResolveReviewOf(inReviewBy(OTHER_AUTHOR_ID)))
                .isTrue();
    }

    @ParameterizedTest
    @EnumSource(value = SensitivityLevel.class, names = {"RESTRICTED", "CONFIDENTIAL"})
    void canResolveReviewOf_returnsTrue_whenAdminApproverAndDocumentSensitive(SensitivityLevel level) {
        assertThat(TestFixtures.viewerAdminApprover(VIEWER_ID).canResolveReviewOf(inReviewBy(OTHER_AUTHOR_ID, level)))
                .isTrue();
    }

    @ParameterizedTest
    @EnumSource(value = SensitivityLevel.class, names = {"RESTRICTED", "CONFIDENTIAL"})
    void canResolveReviewOf_returnsFalse_whenEditorApproverAndDocumentSensitive(SensitivityLevel level) {
        assertThat(TestFixtures.viewerApprover(VIEWER_ID).canResolveReviewOf(inReviewBy(OTHER_AUTHOR_ID, level)))
                .isFalse();
    }

    @Test
    void canResolveReviewOf_returnsFalse_whenEditorApproverIsAuthor() {
        assertThat(TestFixtures.viewerApprover(VIEWER_ID).canResolveReviewOf(inReviewBy(VIEWER_ID))).isFalse();
    }

    @Test
    void canResolveReviewOf_returnsFalse_whenAdminApproverIsAuthorOfRestrictedDocument() {
        assertThat(TestFixtures.viewerAdminApprover(VIEWER_ID)
                .canResolveReviewOf(inReviewBy(VIEWER_ID, SensitivityLevel.RESTRICTED))).isFalse();
    }

    @Test
    void canResolveReviewOf_returnsFalse_whenAdminWithoutPermission() {
        assertThat(TestFixtures.viewerAdmin(VIEWER_ID).canResolveReviewOf(inReviewBy(OTHER_AUTHOR_ID))).isFalse();
    }

    @Test
    void canResolveReviewOf_returnsFalse_whenEditorWithoutPermission() {
        assertThat(TestFixtures.viewerEditor(VIEWER_ID).canResolveReviewOf(inReviewBy(OTHER_AUTHOR_ID))).isFalse();
    }

    @Test
    void canResolveReviewOf_returnsFalse_whenReader() {
        assertThat(TestFixtures.viewerReader(VIEWER_ID).canResolveReviewOf(inReviewBy(OTHER_AUTHOR_ID))).isFalse();
    }

    @ParameterizedTest
    @EnumSource(value = DocumentWorkflowStatus.class, names = {"NOT_REQUIRED", "DRAFT", "APPROVED", "ARCHIVED"})
    void canResolveReviewOf_returnsFalse_whenDocumentNotInReview(DocumentWorkflowStatus status) {
        Document document = inReviewBy(OTHER_AUTHOR_ID);
        document.setWorkflowStatus(status);

        assertThat(TestFixtures.viewerAdminApprover(VIEWER_ID).canResolveReviewOf(document)).isFalse();
    }
}
