package co.edu.docurural.document.service;

import co.edu.docurural.activitylog.enums.ActivityAction;
import co.edu.docurural.activitylog.service.ActivityLogService;
import co.edu.docurural.document.entity.Document;
import co.edu.docurural.shared.audit.AuditContext;
import co.edu.docurural.shared.exception.BusinessErrorCode;
import co.edu.docurural.shared.exception.BusinessRuleException;
import co.edu.docurural.shared.util.MessageResolver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Validador para controlar el acceso directo a un documento según su sensibilidad (HU-29) y su
 * estado en el flujo de aprobación (HU-42).
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class DocumentAccessValidator {

    private final ActivityLogService activityLogService;
    private final MessageResolver messageResolver;
    private final DocumentViewerResolver documentViewerResolver;

    /**
     * Valida si el usuario actual puede acceder al documento solicitado. La sensibilidad se evalúa
     * primero (HU-29 prevalece); luego, el estado del flujo. Si no tiene permiso, registra la acción
     * ACCESS_DENIED en activity_log y lanza una excepción.
     *
     * @param document el documento que se desea acceder
     * @param audit    el contexto de auditoría actual
     * @throws BusinessRuleException si el usuario no tiene permisos
     */
    public void validateAccess(Document document, AuditContext audit) {
        DocumentViewer viewer = documentViewerResolver.current();

        if (!viewer.canSeeSensitivity(document.getSensitivityLevel())) {
            String detail = String.format("document_id: %d, sensitivity_level: %s, user_role: %s",
                    document.getId(), document.getSensitivityLevel().name(), viewer.role().name());
            deny(document, audit, detail);
        }

        if (!viewer.canSeeWorkflowOf(document.getWorkflowStatus(), document.getUploadedBy().getId())) {
            String detail = String.format("document_id: %d, workflow_status: %s, user_role: %s",
                    document.getId(), document.getWorkflowStatus().name(), viewer.role().name());
            deny(document, audit, detail);
        }
    }

    private void deny(Document document, AuditContext audit, String detail) {
        activityLogService.record(ActivityAction.ACCESS_DENIED, audit, document.getId(), detail);

        log.warn("Acceso denegado a documento. {}", detail);

        throw new BusinessRuleException(BusinessErrorCode.FORBIDDEN,
                messageResolver.get("document.access.forbidden"));
    }
}
