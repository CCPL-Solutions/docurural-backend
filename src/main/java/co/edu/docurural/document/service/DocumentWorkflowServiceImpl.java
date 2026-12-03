package co.edu.docurural.document.service;

import co.edu.docurural.activitylog.enums.ActivityAction;
import co.edu.docurural.activitylog.service.ActivityLogService;
import co.edu.docurural.document.dto.ApproveDocumentRequestDto;
import co.edu.docurural.document.dto.ApproveDocumentResponseDto;
import co.edu.docurural.document.dto.ApproveResponseTextsDto;
import co.edu.docurural.document.dto.ReturnDocumentRequestDto;
import co.edu.docurural.document.dto.ReturnDocumentResponseDto;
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

        Document document = findActiveForUpdate(id);

        documentAccessValidator.validateAccess(document, audit);
        assertCanSubmit(document);
        document.submitForReview(messageResolver.get("document.workflow.not-draft"));

        documentRepository.save(document);
        DocumentApprovalEvent event = documentApprovalEventRepository.save(
                newEvent(document, DocumentApprovalEventType.SUBMITTED, actorId)
                        .comment(normalizeOptionalText(request == null ? null : request.note()))
                        .build());

        activityLogService.record(ActivityAction.SUBMIT_DOC, audit, document.getId(),
                "cycle_number: " + document.getCycleNumber());

        log.info("Documento enviado a revisión: documentId={} cycleNumber={} submittedBy={}",
                document.getId(), document.getCycleNumber(), actorId);

        return documentMapper.toSubmitResponse(document, event, messageResolver.get("document.submitted.success"));
    }

    @Override
    @Transactional
    public ApproveDocumentResponseDto approve(Long id, ApproveDocumentRequestDto request, AuditContext audit) {
        Long actorId = requireActorUserId(audit);

        Document document = findActiveForUpdate(id);

        documentAccessValidator.validateAccess(document, audit);
        assertCanResolveReview(document);
        document.approve(messageResolver.get("document.workflow.already-processed"));

        documentRepository.save(document);
        String fileHash = document.getFileHash();
        DocumentApprovalEvent event = documentApprovalEventRepository.save(
                newEvent(document, DocumentApprovalEventType.APPROVED, actorId)
                        .comment(normalizeOptionalText(request == null ? null : request.comment()))
                        .fileHashAtEvent(fileHash)
                        .build());

        activityLogService.record(ActivityAction.APPROVE_DOC, audit, document.getId(),
                "cycle_number: " + document.getCycleNumber() + "; file_hash: " + (fileHash != null ? fileHash : "none"));

        log.info("Documento aprobado: documentId={} cycleNumber={} approvedBy={}",
                document.getId(), document.getCycleNumber(), actorId);

        String fileHashNote = fileHash == null ? messageResolver.get("document.approval.no-hash") : null;
        return documentMapper.toApproveResponse(document, event,
                new ApproveResponseTextsDto(fileHashNote, messageResolver.get("document.approved.success")));
    }

    @Override
    @Transactional
    public ReturnDocumentResponseDto returnToAuthor(Long id, ReturnDocumentRequestDto request, AuditContext audit) {
        Long actorId = requireActorUserId(audit);

        Document document = findActiveForUpdate(id);

        documentAccessValidator.validateAccess(document, audit);
        assertCanResolveReview(document);
        document.returnToAuthor(messageResolver.get("document.workflow.already-processed"));

        documentRepository.save(document);
        DocumentApprovalEvent event = documentApprovalEventRepository.save(
                newEvent(document, DocumentApprovalEventType.RETURNED, actorId)
                        .comment(request.comment().strip())
                        .build());

        activityLogService.record(ActivityAction.RETURN_DOC, audit, document.getId(),
                "cycle_number: " + document.getCycleNumber());

        log.info("Documento devuelto al autor: documentId={} cycleNumber={} returnedBy={}",
                document.getId(), document.getCycleNumber(), actorId);

        return documentMapper.toReturnResponse(document, event, messageResolver.get("document.returned.success"));
    }

    /** Evento del flujo en el ciclo vigente del documento; cada transición completa comentario y huella. */
    private static DocumentApprovalEvent.DocumentApprovalEventBuilder newEvent(
            Document document, DocumentApprovalEventType type, Long actorId) {
        return DocumentApprovalEvent.builder()
                .documentId(document.getId())
                .cycleNumber(document.getCycleNumber())
                .eventType(type)
                .userId(actorId);
    }

    /** Bloquea la fila del documento activo para serializar las transiciones del flujo. */
    private Document findActiveForUpdate(Long id) {
        return documentRepository.findForUpdateByIdAndStatus(id, DocumentStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException(
                        messageResolver.get("document.not-found", id)));
    }

    /**
     * Aprobar y devolver exigen lo mismo, con los mismos mensajes (HU-38 criterio 6): aprobador activo,
     * leído de la base en cada solicitud ({@link DocumentViewerResolver}), y distinto del autor (D-03).
     * La restricción de sensibilidad ya la aplicó {@code validateAccess}: un no-ADMIN no ve
     * RESTRICTED/CONFIDENTIAL (HU-29).
     */
    private void assertCanResolveReview(Document document) {
        DocumentViewer viewer = documentViewerResolver.current();
        if (!viewer.activeApprover()) {
            throw new BusinessRuleException(BusinessErrorCode.FORBIDDEN,
                    messageResolver.get("document.approve.forbidden"));
        }
        if (viewer.userId().equals(document.getUploadedBy().getId())) {
            throw new BusinessRuleException(BusinessErrorCode.FORBIDDEN,
                    messageResolver.get("document.approve.own-document"));
        }
    }

    /** El permiso de aprobar no autoriza a enviar documentos ajenos (HU-35 criterio 6). */
    private void assertCanSubmit(Document document) {
        DocumentViewer viewer = documentViewerResolver.current();
        if (!viewer.isAdmin() && !viewer.userId().equals(document.getUploadedBy().getId())) {
            throw new BusinessRuleException(BusinessErrorCode.FORBIDDEN,
                    messageResolver.get("document.submit.forbidden"));
        }
    }

    /** Nota o comentario opcional: vacío o en blanco se guarda como ausente. */
    private static String normalizeOptionalText(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        return text.trim();
    }

    private static Long requireActorUserId(AuditContext audit) {
        if (audit == null) throw new IllegalArgumentException("audit no puede ser null");
        return audit.requireActorUserId();
    }
}
