package co.edu.docurural.document.repository;

import co.edu.docurural.document.entity.Document;
import co.edu.docurural.document.enums.DocumentWorkflowStatus;
import co.edu.docurural.document.service.DocumentViewer;
import co.edu.docurural.shared.enums.SensitivityLevel;
import co.edu.docurural.support.TestFixtures;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Root;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentMatchers;
import org.springframework.data.jpa.domain.Specification;

import java.time.LocalDateTime;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * Verifica qué cláusulas arma {@code DocumentSpecifications} para cada visor. No ejecuta SQL (el
 * proyecto no tiene pruebas de integración): comprueba las llamadas a la API de Criteria.
 */
class DocumentSpecificationsTest {

    private static final Long VIEWER_ID = 10L;

    private Root<Document> root;
    private CriteriaQuery<?> query;
    private CriteriaBuilder cb;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        root = mock(Root.class, RETURNS_DEEP_STUBS);
        query = mock(CriteriaQuery.class);
        cb = mock(CriteriaBuilder.class);
    }

    static Stream<DocumentViewer> nonAdminViewers() {
        return Stream.of(
                TestFixtures.viewerApprover(VIEWER_ID),
                TestFixtures.viewerEditor(VIEWER_ID),
                TestFixtures.viewerReader(VIEWER_ID));
    }

    @Test
    void visibleTo_returnsNull_whenAdmin() {
        assertThat(DocumentSpecifications.visibleTo(TestFixtures.viewerAdmin(VIEWER_ID))).isNull();
    }

    @Test
    void visibleTo_onlyFiltersSensitivity_whenApprover() {
        Specification<Document> spec = DocumentSpecifications.visibleTo(TestFixtures.viewerApprover(VIEWER_ID));

        spec.toPredicate(root, query, cb);

        verify(cb).equal(any(), eq(SensitivityLevel.INTERNAL));
        verify(cb, never()).or(ArgumentMatchers.<Expression<Boolean>>any(), ArgumentMatchers.<Expression<Boolean>>any());
    }

    @Test
    void visibleTo_filtersSensitivityAndWorkflowOrAuthor_whenEditor() {
        Specification<Document> spec = DocumentSpecifications.visibleTo(TestFixtures.viewerEditor(VIEWER_ID));
        Path<Object> workflowStatusPath = root.get("workflowStatus");

        spec.toPredicate(root, query, cb);

        verify(cb).equal(any(), eq(SensitivityLevel.INTERNAL));
        verify(workflowStatusPath).in(DocumentWorkflowStatus.OFFICIAL);
        verify(cb).equal(any(), eq(VIEWER_ID));
        verify(cb).or(ArgumentMatchers.<Expression<Boolean>>any(), ArgumentMatchers.<Expression<Boolean>>any());
    }

    @Test
    void visibleTo_acceptsAllOfficialStatuses_whenReader() {
        Specification<Document> spec = DocumentSpecifications.visibleTo(TestFixtures.viewerReader(VIEWER_ID));
        Path<Object> workflowStatusPath = root.get("workflowStatus");

        spec.toPredicate(root, query, cb);

        assertThat(DocumentWorkflowStatus.OFFICIAL).containsExactlyInAnyOrder(
                DocumentWorkflowStatus.NOT_REQUIRED, DocumentWorkflowStatus.APPROVED,
                DocumentWorkflowStatus.ARCHIVED);
        verify(workflowStatusPath).in(DocumentWorkflowStatus.OFFICIAL);
    }

    @ParameterizedTest
    @MethodSource("nonAdminViewers")
    void visibleTo_alwaysRestrictsSensitivity_whenViewerIsNotAdmin(DocumentViewer viewer) {
        Specification<Document> spec = DocumentSpecifications.visibleTo(viewer);

        spec.toPredicate(root, query, cb);

        verify(cb).equal(any(), eq(SensitivityLevel.INTERNAL));
    }

    @Test
    void workflowStatusEquals_returnsNull_whenStatusNull() {
        assertThat(DocumentSpecifications.workflowStatusEquals(null)).isNull();
    }

    @Test
    void workflowStatusEquals_filtersByStatus_whenProvided() {
        Specification<Document> spec = DocumentSpecifications.workflowStatusEquals(DocumentWorkflowStatus.DRAFT);

        spec.toPredicate(root, query, cb);

        verify(cb).equal(any(), eq(DocumentWorkflowStatus.DRAFT));
    }

    @Test
    void createdAtGte_usesGreaterThanOrEqualTo() {
        LocalDateTime from = LocalDateTime.of(2026, 11, 1, 0, 0);
        Specification<Document> spec = DocumentSpecifications.createdAtGte(from);

        spec.toPredicate(root, query, cb);

        verify(cb).greaterThanOrEqualTo(ArgumentMatchers.<Expression<LocalDateTime>>any(), eq(from));
    }
}
