package co.edu.docurural.document.enums;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

/**
 * Estado del documento en el flujo de aprobación (RF-07). Es independiente de
 * {@link DocumentStatus}, que solo indica si el documento está vigente o eliminado.
 */
public enum DocumentWorkflowStatus {
    NOT_REQUIRED,
    DRAFT,
    IN_REVIEW,
    APPROVED,
    ARCHIVED;

    /** Estados oficiales: visibles para todos los roles, sujetos a la sensibilidad (HU-42). */
    public static final Set<DocumentWorkflowStatus> OFFICIAL =
            Collections.unmodifiableSet(EnumSet.of(NOT_REQUIRED, APPROVED, ARCHIVED));

    /** Estado con el que nace un documento según su categoría requiera aprobación (HU-33). */
    public static DocumentWorkflowStatus initialFor(boolean requiresApproval) {
        return requiresApproval ? DRAFT : NOT_REQUIRED;
    }

    /** {@code true} si el documento ya es oficial (Sin flujo, Aprobado o Archivado). */
    public boolean isOfficial() {
        return OFFICIAL.contains(this);
    }

    /**
     * Convierte el texto recibido de un cliente en un estado, sin distinguir mayúsculas.
     *
     * @return el estado, o vacío si el texto es {@code null}, está en blanco o no corresponde a ninguno
     */
    public static Optional<DocumentWorkflowStatus> parse(String value) {
        if (value == null || value.isBlank()) {
            return Optional.empty();
        }
        String normalized = value.trim();
        for (DocumentWorkflowStatus status : values()) {
            if (status.name().equalsIgnoreCase(normalized)) {
                return Optional.of(status);
            }
        }
        return Optional.empty();
    }
}
