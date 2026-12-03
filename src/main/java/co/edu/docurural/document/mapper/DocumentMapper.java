package co.edu.docurural.document.mapper;

import co.edu.docurural.document.dto.ActiveFiltersResponseDto;
import co.edu.docurural.document.dto.ApproveDocumentResponseDto;
import co.edu.docurural.document.dto.ApproveResponseTextsDto;
import co.edu.docurural.document.dto.DeleteDocumentResponseDto;
import co.edu.docurural.document.dto.DocumentDetailResponseDto;
import co.edu.docurural.document.dto.DocumentListResponseDto;
import co.edu.docurural.document.dto.DocumentSummaryResponseDto;
import co.edu.docurural.document.dto.ReturnDocumentResponseDto;
import co.edu.docurural.document.dto.SubmitDocumentResponseDto;
import co.edu.docurural.document.dto.UpdateDocumentMetadataResponseDto;
import co.edu.docurural.document.dto.UploadDocumentResponseDto;
import co.edu.docurural.document.entity.Document;
import co.edu.docurural.document.entity.DocumentApprovalEvent;
import org.mapstruct.BeforeMapping;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.springframework.data.domain.Page;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

@Mapper(componentModel = "spring")
public abstract class DocumentMapper {

    @BeforeMapping
    protected void requireNonNull(Document document) {
        Objects.requireNonNull(document, "document no puede ser null");
    }

    @Mapping(source = "document.category.name", target = "category")
    @Mapping(target = "fileFormat",
            expression = "java(document.getFileFormat() != null ? document.getFileFormat().name() : null)")
    @Mapping(target = "sensitivityLevel",
            expression = "java(document.getSensitivityLevel() != null ? document.getSensitivityLevel().name() : null)")
    @Mapping(target = "workflowStatus",
            expression = "java(document.getWorkflowStatus() != null ? document.getWorkflowStatus().name() : null)")
    public abstract UploadDocumentResponseDto toUploadResponse(Document document, String message);

    @Mapping(source = "document.category.id", target = "category.id")
    @Mapping(source = "document.category.name", target = "category.name")
    @Mapping(source = "document.uploadedBy.id", target = "uploadedBy.id")
    @Mapping(source = "document.uploadedBy.fullName", target = "uploadedBy.fullName")
    @Mapping(source = "document.id", target = "id")
    @Mapping(source = "document.createdAt", target = "createdAt")
    @Mapping(target = "fileFormat",
            expression = "java(document.getFileFormat() != null ? document.getFileFormat().name() : null)")
    @Mapping(target = "sensitivityLevel",
            expression = "java(document.getSensitivityLevel() != null ? document.getSensitivityLevel().name() : null)")
    @Mapping(target = "workflowStatus",
            expression = "java(document.getWorkflowStatus() != null ? document.getWorkflowStatus().name() : null)")
    @Mapping(target = "submittedAt", source = "submittedAt")
    @Mapping(target = "canApprove", source = "canApprove")
    public abstract DocumentDetailResponseDto toDetailResponse(Document document, LocalDateTime submittedAt,
                                                               boolean canApprove);

    @Mapping(source = "document.category.name", target = "category")
    @Mapping(target = "sensitivityLevel",
            expression = "java(document.getSensitivityLevel() != null ? document.getSensitivityLevel().name() : null)")
    @Mapping(target = "workflowStatus",
            expression = "java(document.getWorkflowStatus() != null ? document.getWorkflowStatus().name() : null)")
    public abstract UpdateDocumentMetadataResponseDto toUpdateMetadataResponse(Document document, String message);

    public abstract DeleteDocumentResponseDto toDeleteResponse(Document document, String message);

    @Mapping(target = "id", source = "document.id")
    @Mapping(target = "workflowStatus",
            expression = "java(document.getWorkflowStatus() != null ? document.getWorkflowStatus().name() : null)")
    @Mapping(target = "cycleNumber", source = "document.cycleNumber")
    @Mapping(target = "submittedAt", source = "event.createdAt")
    @Mapping(target = "message", source = "message")
    public abstract SubmitDocumentResponseDto toSubmitResponse(Document document, DocumentApprovalEvent event,
                                                               String message);

    @Mapping(target = "id", source = "document.id")
    @Mapping(target = "workflowStatus",
            expression = "java(document.getWorkflowStatus() != null ? document.getWorkflowStatus().name() : null)")
    @Mapping(target = "cycleNumber", source = "event.cycleNumber")
    @Mapping(target = "approvedBy", source = "event.userId")
    @Mapping(target = "approvedAt", source = "event.createdAt")
    @Mapping(target = "comment", source = "event.comment")
    @Mapping(target = "fileHash", source = "event.fileHashAtEvent")
    @Mapping(target = "fileHashNote", source = "texts.fileHashNote")
    @Mapping(target = "message", source = "texts.message")
    public abstract ApproveDocumentResponseDto toApproveResponse(Document document, DocumentApprovalEvent event,
                                                                 ApproveResponseTextsDto texts);

    @Mapping(target = "id", source = "document.id")
    @Mapping(target = "workflowStatus",
            expression = "java(document.getWorkflowStatus() != null ? document.getWorkflowStatus().name() : null)")
    @Mapping(target = "cycleNumber", source = "event.cycleNumber")
    @Mapping(target = "returnedBy", source = "event.userId")
    @Mapping(target = "returnedAt", source = "event.createdAt")
    @Mapping(target = "comment", source = "event.comment")
    @Mapping(target = "message", source = "message")
    public abstract ReturnDocumentResponseDto toReturnResponse(Document document, DocumentApprovalEvent event,
                                                               String message);

    public DocumentListResponseDto toListResponse(Page<Document> page, int requestedPage, int requestedSize) {
        return toListResponse(page, requestedPage, requestedSize, null, null);
    }

    public DocumentListResponseDto toListResponse(
            Page<Document> page, int requestedPage, int requestedSize,
            String searchTerm, ActiveFiltersResponseDto activeFilters) {
        Objects.requireNonNull(page, "page no puede ser null");

        List<DocumentSummaryResponseDto> documents = page.getContent().stream()
                .map(this::toSummaryResponse)
                .toList();

        return new DocumentListResponseDto(
                (int) page.getTotalElements(),
                page.getTotalPages(),
                requestedPage,
                requestedSize,
                searchTerm,
                activeFilters,
                documents
        );
    }

    @Mapping(source = "category.name", target = "category")
    @Mapping(source = "uploadedBy.fullName", target = "uploadedBy")
    @Mapping(target = "sensitivityLevel",
            expression = "java(document.getSensitivityLevel() != null ? document.getSensitivityLevel().name() : null)")
    @Mapping(target = "workflowStatus",
            expression = "java(document.getWorkflowStatus() != null ? document.getWorkflowStatus().name() : null)")
    public abstract DocumentSummaryResponseDto toSummaryResponse(Document document);
}
