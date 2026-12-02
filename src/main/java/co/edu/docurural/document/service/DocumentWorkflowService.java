package co.edu.docurural.document.service;

import co.edu.docurural.document.dto.SubmitDocumentRequestDto;
import co.edu.docurural.document.dto.SubmitDocumentResponseDto;
import co.edu.docurural.shared.audit.AuditContext;

/**
 * Transiciones del flujo de aprobación (RF-07). HU-37/HU-38/HU-39 añadirán approve,
 * returnToAuthor y archive.
 */
public interface DocumentWorkflowService {

    /**
     * Envía a revisión un documento en Borrador (HU-35): DRAFT → IN_REVIEW, abre el ciclo
     * siguiente y registra el evento SUBMITTED.
     *
     * <p>Valida en este orden: documento activo (404), acceso según sensibilidad y estado del flujo
     * (403 + ACCESS_DENIED), autoría — ADMIN o autor — (403) y estado DRAFT (409).
     *
     * @param id      documento a enviar
     * @param request nota opcional para el revisor; puede ser {@code null} si se omite el cuerpo
     * @param audit   contexto de auditoría del actor
     */
    SubmitDocumentResponseDto submitForReview(Long id, SubmitDocumentRequestDto request, AuditContext audit);
}
