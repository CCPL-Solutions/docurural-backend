package co.edu.docurural.document.service;

import co.edu.docurural.document.dto.ApproveDocumentRequestDto;
import co.edu.docurural.document.dto.ApproveDocumentResponseDto;
import co.edu.docurural.document.dto.ReturnDocumentRequestDto;
import co.edu.docurural.document.dto.ReturnDocumentResponseDto;
import co.edu.docurural.document.dto.SubmitDocumentRequestDto;
import co.edu.docurural.document.dto.SubmitDocumentResponseDto;
import co.edu.docurural.shared.audit.AuditContext;

/**
 * Transiciones del flujo de aprobación (RF-07). HU-39 añadirá archive.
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

    /**
     * Aprueba un documento En revisión (HU-37): IN_REVIEW → APPROVED y registra el evento APPROVED
     * (visto bueno) con el ciclo vigente, el comentario y la huella SHA-256 almacenada.
     *
     * <p>Valida en este orden: documento activo (404), acceso según sensibilidad y estado del flujo
     * (403 + ACCESS_DENIED), permiso de aprobar vigente (403), autoría (403) y estado IN_REVIEW (409).
     *
     * @param id      documento a aprobar
     * @param request comentario opcional del aprobador; puede ser {@code null} si se omite el cuerpo
     * @param audit   contexto de auditoría del actor
     */
    ApproveDocumentResponseDto approve(Long id, ApproveDocumentRequestDto request, AuditContext audit);

    /**
     * Devuelve al autor un documento En revisión (HU-38): IN_REVIEW → DRAFT y registra el evento
     * RETURNED con el ciclo vigente y las observaciones (ya validadas en el controlador). No cambia el
     * ciclo: lo abre el siguiente envío.
     *
     * <p>Valida en este orden: documento activo (404), acceso según sensibilidad y estado del flujo
     * (403 + ACCESS_DENIED), permiso de aprobar vigente (403), autoría (403) y estado IN_REVIEW (409).
     *
     * @param id      documento a devolver
     * @param request observaciones obligatorias para el autor
     * @param audit   contexto de auditoría del actor
     */
    ReturnDocumentResponseDto returnToAuthor(Long id, ReturnDocumentRequestDto request, AuditContext audit);
}
