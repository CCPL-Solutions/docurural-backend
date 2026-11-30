package co.edu.docurural.document.service;

import co.edu.docurural.activitylog.enums.ActivityAction;
import co.edu.docurural.activitylog.service.ActivityLogService;
import co.edu.docurural.document.dto.SubmitDocumentRequestDto;
import co.edu.docurural.document.dto.SubmitDocumentResponseDto;
import co.edu.docurural.document.entity.Document;
import co.edu.docurural.document.entity.DocumentApprovalEvent;
import co.edu.docurural.document.enums.DocumentApprovalEventType;
import co.edu.docurural.document.enums.DocumentStatus;
import co.edu.docurural.document.mapper.DocumentMapper;
import co.edu.docurural.document.repository.DocumentApprovalEventRepository;
import co.edu.docurural.document.repository.DocumentRepository;
import co.edu.docurural.shared.audit.AuditContext;
import co.edu.docurural.shared.exception.BusinessErrorCode;
import co.edu.docurural.shared.exception.BusinessRuleException;
import co.edu.docurural.shared.exception.ResourceNotFoundException;
import co.edu.docurural.shared.util.MessageResolver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Transiciones del flujo de aprobación de documentos (RF-07).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class DocumentWorkflowServiceImpl implements DocumentWorkflowService {

    private final DocumentRepository documentRepository;
    private final DocumentApprovalEventRepository documentApprovalEventRepository;
    private final DocumentAccessValidator documentAccessValidator;
    private final DocumentViewerResolver documentViewerResolver;
    private final ActivityLogService activityLogService;
    private final MessageResolver messageResolver;
    private final DocumentMapper documentMapper;

    @Override
    @Transactional
    public SubmitDocumentResponseDto submitForReview(Long id, SubmitDocumentRequestDto request, AuditContext audit) {
        Long actorId = requireActorUserId(audit);

        Document document = documentRepository.findForUpdateByIdAndStatus(id, DocumentStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException(
                        messageResolver.get("document.not-found", id)));

        documentAccessValidator.validateAccess(document, audit);
        assertCanSubmit(document);
        document.submitForReview(messageResolver.get("document.workflow.not-draft"));

        documentRepository.save(document);
        DocumentApprovalEvent event = documentApprovalEventRepository.save(DocumentApprovalEvent.builder()
                .documentId(document.getId())
                .cycleNumber(document.getCycleNumber())
                .eventType(DocumentApprovalEventType.SUBMITTED)
                .userId(actorId)
                .comment(normalizeNote(request))
                .build());

        activityLogService.record(ActivityAction.SUBMIT_DOC, audit, document.getId(),
                "cycle_number: " + document.getCycleNumber());

        log.info("Documento enviado a revisión: documentId={} cycleNumber={} submittedBy={}",
                document.getId(), document.getCycleNumber(), actorId);

        return documentMapper.toSubmitResponse(document, event, messageResolver.get("document.submitted.success"));
    }

    /** El permiso de aprobar no autoriza a enviar documentos ajenos (HU-35 criterio 6). */
    private void assertCanSubmit(Document document) {
        DocumentViewer viewer = documentViewerResolver.current();
        if (!viewer.isAdmin() && !viewer.userId().equals(document.getUploadedBy().getId())) {
            throw new BusinessRuleException(BusinessErrorCode.FORBIDDEN,
                    messageResolver.get("document.submit.forbidden"));
        }
    }

    private static String normalizeNote(SubmitDocumentRequestDto request) {
        if (request == null || request.note() == null || request.note().isBlank()) {
            return null;
        }
        return request.note().trim();
    }

    private static Long requireActorUserId(AuditContext audit) {
        if (audit == null) throw new IllegalArgumentException("audit no puede ser null");
        return audit.requireActorUserId();
    }
}
