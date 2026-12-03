package co.edu.docurural.document.service;

import co.edu.docurural.document.dto.DocumentDetailResponseDto;
import co.edu.docurural.document.dto.DocumentSummaryResponseDto;
import co.edu.docurural.document.entity.Document;
import co.edu.docurural.document.entity.DocumentApprovalEvent;
import co.edu.docurural.document.enums.DocumentApprovalEventType;
import co.edu.docurural.document.enums.DocumentStatus;
import co.edu.docurural.document.enums.DocumentWorkflowStatus;
import co.edu.docurural.document.mapper.DocumentMapper;
import co.edu.docurural.document.repository.DocumentApprovalEventRepository;
import co.edu.docurural.document.repository.DocumentRepository;
import co.edu.docurural.document.repository.DocumentSpecifications;
import co.edu.docurural.document.repository.projection.CategoryDocumentCount;
import co.edu.docurural.shared.audit.AuditContext;
import co.edu.docurural.shared.exception.ResourceNotFoundException;
import co.edu.docurural.shared.util.MessageResolver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Consultas de solo lectura sobre documentos (DOC-02 / HU-11).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class DocumentQueryServiceImpl implements DocumentQueryService {

    private final DocumentRepository documentRepository;
    private final MessageResolver messageResolver;
    private final DocumentMapper documentMapper;
    private final DocumentAccessValidator documentAccessValidator;
    private final DocumentViewerResolver documentViewerResolver;
    private final DocumentApprovalEventRepository documentApprovalEventRepository;

    @Override
    @Transactional(readOnly = true)
    public DocumentDetailResponseDto findDetailById(Long id, AuditContext audit) {
        Document document = documentRepository.findByIdAndStatus(id, DocumentStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException(
                        messageResolver.get("document.not-found", id)));

        documentAccessValidator.validateAccess(document, audit);

        // Después del control de acceso: si no puede ver el documento, el 403 y su ACCESS_DENIED
        // ocurren antes y el indicador no se calcula.
        boolean canApprove = documentViewerResolver.current().canResolveReviewOf(document);

        return documentMapper.toDetailResponse(document, currentSubmissionDate(document), canApprove);
    }

    /** Fecha del envío del ciclo en curso; solo existe mientras el documento está En revisión (HU-35). */
    private LocalDateTime currentSubmissionDate(Document document) {
        if (document.getWorkflowStatus() != DocumentWorkflowStatus.IN_REVIEW) {
            return null;
        }
        return documentApprovalEventRepository.findFirstByDocumentIdAndCycleNumberAndEventType(
                        document.getId(), document.getCycleNumber(), DocumentApprovalEventType.SUBMITTED)
                .map(DocumentApprovalEvent::getCreatedAt)
                .orElse(null);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, Long> getActiveCountsByCategory() {
        return documentRepository.countActiveByCategoryId(DocumentStatus.ACTIVE).stream()
                .collect(Collectors.toMap(
                        CategoryDocumentCount::getCategoryId,
                        CategoryDocumentCount::getCount));
    }

    @Override
    @Transactional(readOnly = true)
    public long getActiveCountByCategory(Long categoryId) {
        return documentRepository.countByCategoryIdAndStatus(categoryId, DocumentStatus.ACTIVE);
    }

    @Override
    @Transactional(readOnly = true)
    public long countVisible() {
        return documentRepository.count(visibleActiveDocuments());
    }

    @Override
    @Transactional(readOnly = true)
    public long countVisibleUploadedSince(LocalDateTime from) {
        return documentRepository.count(
                visibleActiveDocuments().and(DocumentSpecifications.createdAtGte(from)));
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, Long> countVisibleByCategory(Collection<Long> categoryIds) {
        Specification<Document> visible = visibleActiveDocuments();
        Map<Long, Long> countsByCategory = new LinkedHashMap<>();
        for (Long categoryId : categoryIds) {
            countsByCategory.put(categoryId,
                    documentRepository.count(visible.and(DocumentSpecifications.categoryIdEquals(categoryId))));
        }
        return countsByCategory;
    }

    @Override
    @Transactional(readOnly = true)
    public List<DocumentSummaryResponseDto> findRecentVisible(int limit) {
        PageRequest firstPage = PageRequest.of(0, limit, Sort.by(Sort.Direction.DESC, "createdAt"));
        return documentRepository.findAll(visibleActiveDocuments(), firstPage)
                .map(documentMapper::toSummaryResponse)
                .getContent();
    }

    private Specification<Document> visibleActiveDocuments() {
        return Specification.where(DocumentSpecifications.isActive())
                .and(DocumentSpecifications.visibleTo(documentViewerResolver.current()));
    }
}
