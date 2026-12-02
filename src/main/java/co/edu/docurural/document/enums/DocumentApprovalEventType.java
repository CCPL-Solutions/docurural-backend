package co.edu.docurural.document.enums;

/**
 * Tipo de evento del flujo de aprobación (tabla {@code document_approval_events}).
 * HU-35 solo genera SUBMITTED.
 */
public enum DocumentApprovalEventType {
    SUBMITTED,
    RETURNED,
    APPROVED,
    ARCHIVED,
    METADATA_CHANGED
}
