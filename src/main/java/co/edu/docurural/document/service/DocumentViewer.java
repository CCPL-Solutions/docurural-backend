package co.edu.docurural.document.service;

import co.edu.docurural.document.entity.Document;
import co.edu.docurural.document.enums.DocumentWorkflowStatus;
import co.edu.docurural.shared.enums.SensitivityLevel;
import co.edu.docurural.user.enums.UserRole;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * Regla única de visibilidad de documentos (HU-29 + HU-42): quién puede ver qué según la
 * sensibilidad del documento y su estado en el flujo de aprobación.
 *
 * @param userId         usuario que consulta
 * @param role           rol del usuario
 * @param activeApprover {@code true} si es un usuario activo con permiso de aprobar (HU-32), sea ADMIN o EDITOR
 */
public record DocumentViewer(Long userId, UserRole role, boolean activeApprover) {

    public DocumentViewer {
        Objects.requireNonNull(userId, "userId no puede ser null");
        Objects.requireNonNull(role, "role no puede ser null");
    }

    public boolean isAdmin() {
        return role == UserRole.ADMIN;
    }

    /** HU-29: solo un ADMIN ve documentos RESTRICTED o CONFIDENTIAL, en cualquier estado. */
    public boolean canSeeSensitivity(SensitivityLevel level) {
        return isAdmin() || level == SensitivityLevel.INTERNAL;
    }

    /** Ve los borradores y documentos en revisión de cualquier autor. */
    public boolean canSeeAllUnofficial() {
        return isAdmin() || activeApprover;
    }

    /** D-06: los no oficiales solo los ven su autor, los aprobadores activos y los ADMIN. */
    public boolean canSeeWorkflowOf(DocumentWorkflowStatus status, Long authorId) {
        return status.isOfficial() || canSeeAllUnofficial() || userId.equals(authorId);
    }

    /** D-03: nadie aprueba ni devuelve un documento que cargó, aunque tenga el permiso. */
    public boolean isAuthorOf(Document document) {
        return userId.equals(document.getUploadedBy().getId());
    }

    /**
     * Si el usuario puede aprobar o devolver el documento ahora mismo (HU-37/HU-38, criterio 1).
     * Combina las mismas piezas que comprueban las transiciones —sensibilidad (HU-29, vía
     * {@link DocumentAccessValidator}), permiso vigente, autoría y estado—, así que no puede divergir
     * de ellas. Puro: no lanza ni registra nada. La visibilidad por estado no se repite: un aprobador
     * activo ve todos los documentos no oficiales.
     */
    public boolean canResolveReviewOf(Document document) {
        return document.isInReview()
                && canSeeSensitivity(document.getSensitivityLevel())
                && activeApprover
                && !isAuthorOf(document);
    }

    /** Estados que el usuario puede ofrecer como filtro: un READER solo los oficiales. */
    public List<DocumentWorkflowStatus> visibleWorkflowStatuses() {
        if (role == UserRole.READER) {
            return Arrays.stream(DocumentWorkflowStatus.values())
                    .filter(DocumentWorkflowStatus::isOfficial)
                    .toList();
        }
        return List.of(DocumentWorkflowStatus.values());
    }
}
