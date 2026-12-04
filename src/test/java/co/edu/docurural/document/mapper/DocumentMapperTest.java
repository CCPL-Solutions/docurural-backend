package co.edu.docurural.document.mapper;

import co.edu.docurural.document.dto.DocumentDetailResponseDto;
import co.edu.docurural.document.dto.DocumentListResponseDto;
import co.edu.docurural.document.dto.ApproveDocumentResponseDto;
import co.edu.docurural.document.dto.ApproveResponseTextsDto;
import co.edu.docurural.document.dto.ReturnDocumentResponseDto;
import co.edu.docurural.document.dto.SubmitDocumentResponseDto;
import co.edu.docurural.document.dto.UpdateDocumentMetadataResponseDto;
import co.edu.docurural.document.dto.UploadDocumentResponseDto;
import co.edu.docurural.document.entity.Document;
import co.edu.docurural.document.entity.DocumentApprovalEvent;
import co.edu.docurural.document.enums.DocumentApprovalEventType;
import co.edu.docurural.document.enums.DocumentWorkflowStatus;
import co.edu.docurural.document.enums.DocumentFormat;
import co.edu.docurural.support.TestFixtures;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DocumentMapperTest {

    private final DocumentMapper mapper = Mappers.getMapper(DocumentMapper.class);

    @Test
    void toUploadResponse_mapsAllFieldsCorrectly() {
        var category = TestFixtures.categoryActive(1L, "Actas");
        var user = TestFixtures.userAdmin(10L);
        Document doc = TestFixtures.documentActive(48L, category, user);

        UploadDocumentResponseDto response = mapper.toUploadResponse(doc, "Documento cargado exitosamente");

        assertThat(response.id()).isEqualTo(48L);
        assertThat(response.title()).isEqualTo("Acta Consejo Directivo Marzo 2026");
        assertThat(response.category()).isEqualTo("Actas");
        assertThat(response.responsibleArea()).isEqualTo("Rectoría");
        assertThat(response.fileFormat()).isEqualTo(DocumentFormat.PDF.name());
        assertThat(response.fileSizeBytes()).isEqualTo(524288L);
        assertThat(response.originalFileName()).isEqualTo("acta.pdf");
        assertThat(response.createdAt()).isEqualTo(TestFixtures.FIXED_CREATED_AT);
        assertThat(response.message()).isEqualTo("Documento cargado exitosamente");
    }

    @Test
    void toUploadResponse_nullFileFormat_returnsNullFormatField() {
        var category = TestFixtures.categoryActive(1L, "Actas");
        var user = TestFixtures.userAdmin(10L);
        Document doc = TestFixtures.documentActive(1L, category, user);
        doc.setFileFormat(null);

        UploadDocumentResponseDto response = mapper.toUploadResponse(doc, "ok");

        assertThat(response.fileFormat()).isNull();
    }

    @Test
    void toUploadResponse_throwsOnNullDocument() {
        assertThatThrownBy(() -> mapper.toUploadResponse(null, "msg"))
                .isInstanceOf(NullPointerException.class);
    }

    // ------------------------------------------------------------------
    // toDetailResponse()
    // ------------------------------------------------------------------

    @Test
    void toDetailResponse_mapsAllFields_whenDocumentValid() {
        var category = TestFixtures.categoryActive(1L, "Actas", "Actas de reuniones");
        var user = TestFixtures.userAdmin(10L);
        Document doc = TestFixtures.documentActive(48L, category, user);
        doc.setFileHash("3a6eb0790f39ac87c94f3856b2dd2c5d110e6811602261a9a923d3bb23adc8b7");

        DocumentDetailResponseDto response = mapper.toDetailResponse(doc, null, false);

        assertThat(response.id()).isEqualTo(48L);
        assertThat(response.title()).isEqualTo(doc.getTitle());
        assertThat(response.description()).isEqualTo(doc.getDescription());
        assertThat(response.category().id()).isEqualTo(1L);
        assertThat(response.category().name()).isEqualTo("Actas");
        assertThat(response.responsibleArea()).isEqualTo(doc.getResponsibleArea());
        assertThat(response.documentDate()).isEqualTo(doc.getDocumentDate());
        assertThat(response.fileFormat()).isEqualTo(DocumentFormat.PDF.name());
        assertThat(response.fileSizeBytes()).isEqualTo(doc.getFileSizeBytes());
        assertThat(response.originalFileName()).isEqualTo(doc.getOriginalFileName());
        assertThat(response.uploadedBy().id()).isEqualTo(10L);
        assertThat(response.uploadedBy().fullName()).isEqualTo(user.getFullName());
        assertThat(response.createdAt()).isEqualTo(TestFixtures.FIXED_CREATED_AT);
        assertThat(response.fileHash()).isEqualTo("3a6eb0790f39ac87c94f3856b2dd2c5d110e6811602261a9a923d3bb23adc8b7");
    }

    @Test
    void toDetailResponse_mapsCanApprove_whenTrue() {
        Document doc = TestFixtures.documentInReview(48L, TestFixtures.categoryActive(1L, "Actas"),
                TestFixtures.userEditor(10L));

        DocumentDetailResponseDto withIndicator = mapper.toDetailResponse(doc, null, true);

        assertThat(withIndicator.canApprove()).isTrue();
        assertThat(withIndicator).usingRecursiveComparison().ignoringFields("canApprove")
                .isEqualTo(mapper.toDetailResponse(doc, null, false));
    }

    @Test
    void toDetailResponse_mapsCanApprove_whenFalse() {
        Document doc = TestFixtures.documentInReview(48L, TestFixtures.categoryActive(1L, "Actas"),
                TestFixtures.userEditor(10L));

        assertThat(mapper.toDetailResponse(doc, null, false).canApprove()).isFalse();
    }

    @Test
    void toDetailResponse_mapsDescriptionAsNull_whenAbsent() {
        var category = TestFixtures.categoryActive(1L, "Actas");
        var user = TestFixtures.userAdmin(10L);
        Document doc = TestFixtures.documentActive(48L, category, user);
        doc.setDescription(null);

        DocumentDetailResponseDto response = mapper.toDetailResponse(doc, null, false);

        assertThat(response.description()).isNull();
    }

    @Test
    void toDetailResponse_throwsOnNullDocument() {
        assertThatThrownBy(() -> mapper.toDetailResponse(null, null, false))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void toUpdateMetadataResponse_mapsAllFieldsCorrectly() {
        var category = TestFixtures.categoryActive(1L, "Actas");
        var user = TestFixtures.userAdmin(10L);
        Document doc = TestFixtures.documentActive(47L, category, user);
        doc.setTitle("Acta Consejo Directivo Marzo 2026 - Revisado");

        UpdateDocumentMetadataResponseDto response =
                mapper.toUpdateMetadataResponse(doc, "Documento actualizado exitosamente");

        assertThat(response.id()).isEqualTo(47L);
        assertThat(response.title()).isEqualTo("Acta Consejo Directivo Marzo 2026 - Revisado");
        assertThat(response.category()).isEqualTo("Actas");
        assertThat(response.responsibleArea()).isEqualTo("Rectoría");
        assertThat(response.documentDate()).isEqualTo(doc.getDocumentDate());
        assertThat(response.message()).isEqualTo("Documento actualizado exitosamente");
    }

    @Test
    void toUpdateMetadataResponse_throwsOnNullDocument() {
        assertThatThrownBy(() -> mapper.toUpdateMetadataResponse(null, "ok"))
                .isInstanceOf(NullPointerException.class);
    }

    // ------------------------------------------------------------------
    // toListResponse()
    // ------------------------------------------------------------------

    @Test
    void toListResponse_mapsAllFieldsCorrectly() {
        var category = TestFixtures.categoryActive(1L, "Actas");
        var user = TestFixtures.userAdmin(10L);
        Document doc = TestFixtures.documentActive(47L, category, user);

        PageRequest pageRequest = PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<Document> page = new PageImpl<>(List.of(doc), pageRequest, 1L);

        DocumentListResponseDto response = mapper.toListResponse(page, 1, 20);

        assertThat(response.totalDocuments()).isEqualTo(1);
        assertThat(response.totalPages()).isEqualTo(1);
        assertThat(response.currentPage()).isEqualTo(1);
        assertThat(response.pageSize()).isEqualTo(20);
        assertThat(response.documents()).hasSize(1);

        var summary = response.documents().get(0);
        assertThat(summary.id()).isEqualTo(47L);
        assertThat(summary.title()).isEqualTo(doc.getTitle());
        assertThat(summary.category()).isEqualTo("Actas");
        assertThat(summary.responsibleArea()).isEqualTo(doc.getResponsibleArea());
        assertThat(summary.documentDate()).isEqualTo(doc.getDocumentDate());
        assertThat(summary.fileFormat()).isEqualTo(DocumentFormat.PDF);
        assertThat(summary.fileSizeBytes()).isEqualTo(doc.getFileSizeBytes());
        assertThat(summary.uploadedBy()).isEqualTo(user.getFullName());
        assertThat(summary.createdAt()).isEqualTo(TestFixtures.FIXED_CREATED_AT);
    }

    @Test
    void toListResponse_returnsEmptyListAndZeroTotals_whenPageIsEmpty() {
        Page<Document> page = new PageImpl<>(List.of(), PageRequest.of(0, 20), 0L);

        DocumentListResponseDto response = mapper.toListResponse(page, 1, 20);

        assertThat(response.totalDocuments()).isEqualTo(0);
        assertThat(response.totalPages()).isEqualTo(0);
        assertThat(response.currentPage()).isEqualTo(1);
        assertThat(response.pageSize()).isEqualTo(20);
        assertThat(response.documents()).isEmpty();
    }

    @Test
    void toListResponse_throwsOnNullPage() {
        assertThatThrownBy(() -> mapper.toListResponse(null, 1, 20))
                .isInstanceOf(NullPointerException.class);
    }

    // ------------------------------------------------------------------
    // HU-33 - estado del flujo de aprobación
    // ------------------------------------------------------------------

    @Test
    void toUploadResponse_mapsWorkflowStatus_whenDraft() {
        Document doc = TestFixtures.documentDraft(48L,
                TestFixtures.categoryRequiringApproval(1L, "Actas"), TestFixtures.userEditor(20L));

        UploadDocumentResponseDto response = mapper.toUploadResponse(doc, "Documento cargado como borrador");

        assertThat(response.workflowStatus()).isEqualTo("DRAFT");
    }

    @Test
    void toUploadResponse_mapsNullWorkflowStatus_whenStatusIsNull() {
        Document doc = TestFixtures.documentActive(48L,
                TestFixtures.categoryActive(1L, "Actas"), TestFixtures.userAdmin(10L));
        doc.setWorkflowStatus(null);

        UploadDocumentResponseDto response = mapper.toUploadResponse(doc, "ok");

        assertThat(response.workflowStatus()).isNull();
    }

    @Test
    void toDetailResponse_mapsWorkflowStatus_whenDraft() {
        Document doc = TestFixtures.documentDraft(48L,
                TestFixtures.categoryRequiringApproval(1L, "Actas"), TestFixtures.userEditor(20L));

        DocumentDetailResponseDto response = mapper.toDetailResponse(doc, null, false);

        assertThat(response.workflowStatus()).isEqualTo("DRAFT");
    }

    @Test
    void toDetailResponse_mapsNullWorkflowStatus_whenStatusIsNull() {
        Document doc = TestFixtures.documentActive(48L,
                TestFixtures.categoryActive(1L, "Actas"), TestFixtures.userAdmin(10L));
        doc.setWorkflowStatus(null);

        assertThat(mapper.toDetailResponse(doc, null, false).workflowStatus()).isNull();
    }

    @Test
    void toDetailResponse_mapsSubmittedAt_whenProvided() {
        Document doc = TestFixtures.documentInReview(48L,
                TestFixtures.categoryRequiringApproval(1L, "Actas"), TestFixtures.userEditor(20L));
        LocalDateTime submittedAt = LocalDateTime.of(2026, 11, 29, 10, 15, 30);

        DocumentDetailResponseDto response = mapper.toDetailResponse(doc, submittedAt, false);

        assertThat(response.submittedAt()).isEqualTo(submittedAt);
        assertThat(response.id()).isEqualTo(48L);
        assertThat(response.createdAt()).isEqualTo(TestFixtures.FIXED_CREATED_AT);
    }

    @Test
    void toDetailResponse_leavesSubmittedAtNull_whenNull() {
        Document doc = TestFixtures.documentDraft(48L,
                TestFixtures.categoryRequiringApproval(1L, "Actas"), TestFixtures.userEditor(20L));

        assertThat(mapper.toDetailResponse(doc, null, false).submittedAt()).isNull();
    }

    @Test
    void toSubmitResponse_mapsIdStatusCycleDateAndMessage() {
        Document doc = TestFixtures.documentInReview(48L,
                TestFixtures.categoryRequiringApproval(1L, "Actas"), TestFixtures.userEditor(20L));
        doc.setCycleNumber(2);
        DocumentApprovalEvent event = TestFixtures.approvalEventSubmitted(500L, 48L, 2, 20L);

        SubmitDocumentResponseDto response = mapper.toSubmitResponse(doc, event, "Documento enviado a revisión");

        assertThat(response.id()).isEqualTo(48L);
        assertThat(response.workflowStatus()).isEqualTo("IN_REVIEW");
        assertThat(response.cycleNumber()).isEqualTo(2);
        assertThat(response.submittedAt()).isEqualTo(TestFixtures.FIXED_CREATED_AT);
        assertThat(response.message()).isEqualTo("Documento enviado a revisión");
    }

    private static DocumentApprovalEvent approvedEvent(String fileHash) {
        return DocumentApprovalEvent.builder()
                .id(501L)
                .documentId(48L)
                .cycleNumber(2)
                .eventType(DocumentApprovalEventType.APPROVED)
                .userId(7L)
                .comment("Conforme")
                .fileHashAtEvent(fileHash)
                .createdAt(TestFixtures.FIXED_CREATED_AT)
                .build();
    }

    private static Document approvedDocument() {
        Document doc = TestFixtures.documentInReviewInCycle(48L,
                TestFixtures.categoryRequiringApproval(1L, "Actas"), TestFixtures.userEditor(20L), 2);
        doc.setWorkflowStatus(DocumentWorkflowStatus.APPROVED);
        return doc;
    }

    @Test
    void toApproveResponse_mapsAllFields_whenHashPresent() {
        String hash = "9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08";

        ApproveDocumentResponseDto response = mapper.toApproveResponse(approvedDocument(), approvedEvent(hash),
                new ApproveResponseTextsDto(null, "Documento aprobado"));

        assertThat(response.id()).isEqualTo(48L);
        assertThat(response.workflowStatus()).isEqualTo("APPROVED");
        assertThat(response.cycleNumber()).isEqualTo(2);
        assertThat(response.approvedBy()).isEqualTo(7L);
        assertThat(response.approvedAt()).isEqualTo(TestFixtures.FIXED_CREATED_AT);
        assertThat(response.comment()).isEqualTo("Conforme");
        assertThat(response.fileHash()).isEqualTo(hash);
        assertThat(response.fileHashNote()).isNull();
        assertThat(response.message()).isEqualTo("Documento aprobado");
    }

    @Test
    void toApproveResponse_mapsNullHashAndNote_whenHashAbsent() {
        ApproveDocumentResponseDto response = mapper.toApproveResponse(approvedDocument(), approvedEvent(null),
                new ApproveResponseTextsDto("Sin hash disponible", "Documento aprobado"));

        assertThat(response.fileHash()).isNull();
        assertThat(response.fileHashNote()).isEqualTo("Sin hash disponible");
    }

    @Test
    void toReturnResponse_mapsAllFields() {
        Document doc = TestFixtures.documentDraftInCycle(48L,
                TestFixtures.categoryRequiringApproval(1L, "Actas"), TestFixtures.userEditor(20L), 2);
        DocumentApprovalEvent event = DocumentApprovalEvent.builder()
                .id(502L)
                .documentId(48L)
                .cycleNumber(2)
                .eventType(DocumentApprovalEventType.RETURNED)
                .userId(7L)
                .comment("Falta la firma del rector en la página 2.")
                .createdAt(TestFixtures.FIXED_CREATED_AT)
                .build();

        ReturnDocumentResponseDto response = mapper.toReturnResponse(doc, event,
                "Documento devuelto al autor con sus observaciones");

        assertThat(response.id()).isEqualTo(48L);
        assertThat(response.workflowStatus()).isEqualTo("DRAFT");
        assertThat(response.cycleNumber()).isEqualTo(2);
        assertThat(response.returnedBy()).isEqualTo(7L);
        assertThat(response.returnedAt()).isEqualTo(TestFixtures.FIXED_CREATED_AT);
        assertThat(response.comment()).isEqualTo("Falta la firma del rector en la página 2.");
        assertThat(response.message()).isEqualTo("Documento devuelto al autor con sus observaciones");
    }

    @Test
    void toUpdateMetadataResponse_mapsWorkflowStatus_whenNotRequired() {
        Document doc = TestFixtures.documentActive(48L,
                TestFixtures.categoryActive(1L, "Actas"), TestFixtures.userAdmin(10L));

        UpdateDocumentMetadataResponseDto response = mapper.toUpdateMetadataResponse(doc, "ok");

        assertThat(response.workflowStatus()).isEqualTo("NOT_REQUIRED");
    }

    @Test
    void toUpdateMetadataResponse_mapsNullWorkflowStatus_whenStatusIsNull() {
        Document doc = TestFixtures.documentActive(48L,
                TestFixtures.categoryActive(1L, "Actas"), TestFixtures.userAdmin(10L));
        doc.setWorkflowStatus(null);

        assertThat(mapper.toUpdateMetadataResponse(doc, "ok").workflowStatus()).isNull();
    }

    @Test
    void toSummaryResponse_mapsWorkflowStatus_whenInReview() {
        Document doc = TestFixtures.documentInReview(48L,
                TestFixtures.categoryRequiringApproval(1L, "Actas"), TestFixtures.userAdmin(10L));

        assertThat(mapper.toSummaryResponse(doc).workflowStatus()).isEqualTo("IN_REVIEW");
    }

    @Test
    void toSummaryResponse_mapsNullWorkflowStatus_whenAbsent() {
        Document doc = TestFixtures.documentActive(48L,
                TestFixtures.categoryActive(1L, "Actas"), TestFixtures.userAdmin(10L));
        doc.setWorkflowStatus(null);

        assertThat(mapper.toSummaryResponse(doc).workflowStatus()).isNull();
    }
}
