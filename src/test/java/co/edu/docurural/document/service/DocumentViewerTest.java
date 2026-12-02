package co.edu.docurural.document.service;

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
}
