package co.edu.docurural.document.entity;

import co.edu.docurural.category.entity.Category;
import co.edu.docurural.user.entity.User;
import co.edu.docurural.document.enums.DocumentFormat;
import co.edu.docurural.document.enums.DocumentStatus;
import co.edu.docurural.document.enums.DocumentWorkflowStatus;
import co.edu.docurural.shared.enums.SensitivityLevel;
import co.edu.docurural.shared.exception.BusinessErrorCode;
import co.edu.docurural.shared.exception.BusinessRuleException;
import co.edu.docurural.shared.exception.ConflictException;
import co.edu.docurural.user.enums.UserRole;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Metadatos de un documento cargado al sistema (tabla {@code documents}).
 *
 * <p>La entidad queda completa aunque los endpoints operacionales sobre documentos
 * se implementan hasta Sprint 2; se define en Sprint 1 para dejar consistentes
 * las FKs y permitir que {@code ActivityLog} la referencie.
 */
@Entity
@Table(name = "documents")
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class Document {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "title", nullable = false, length = 255)
    private String title;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false)
    private Category category;

    @Column(name = "responsible_area", nullable = false, length = 100)
    private String responsibleArea;

    @Column(name = "document_date", nullable = false)
    private LocalDate documentDate;

    @Column(name = "file_path", nullable = false, length = 500)
    private String filePath;

    @Column(name = "original_file_name", nullable = false, length = 255)
    private String originalFileName;

    @Enumerated(EnumType.STRING)
    @Column(name = "file_format", nullable = false, length = 20)
    private DocumentFormat fileFormat;

    @Column(name = "file_size_bytes", nullable = false)
    private Long fileSizeBytes;

    @Column(name = "file_hash", length = 64)
    private String fileHash;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "uploaded_by", nullable = false)
    private User uploadedBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private DocumentStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "sensitivity_level", nullable = false, length = 20)
    private SensitivityLevel sensitivityLevel;

    @Enumerated(EnumType.STRING)
    @Column(name = "workflow_status", nullable = false, length = 20)
    private DocumentWorkflowStatus workflowStatus;

    @Column(name = "cycle_number", nullable = false)
    private int cycleNumber;

    /** Garantiza que solo los documentos ACTIVE pueden editarse o descargarse. */
    public void assertEditable(String errorMessage) {
        if (this.status != DocumentStatus.ACTIVE) {
            throw new BusinessRuleException(BusinessErrorCode.FORBIDDEN, errorMessage);
        }
    }

    /**
     * DRAFT → IN_REVIEW; cada envío abre el ciclo siguiente (el primero, el 1). Autoría y acceso los
     * valida el servicio.
     *
     * @param notDraftMessage mensaje ya resuelto para el conflicto si el documento no está en DRAFT
     * @throws ConflictException si el documento no está en DRAFT
     */
    public void submitForReview(String notDraftMessage) {
        if (this.workflowStatus != DocumentWorkflowStatus.DRAFT) {
            throw new ConflictException(notDraftMessage);
        }
        this.workflowStatus = DocumentWorkflowStatus.IN_REVIEW;
        this.cycleNumber += 1;
    }

    /** En revisión: el único estado que se puede aprobar o devolver (HU-37/HU-38). */
    public boolean isInReview() {
        return this.workflowStatus == DocumentWorkflowStatus.IN_REVIEW;
    }

    /**
     * IN_REVIEW → APPROVED (visto bueno, HU-37). No abre ciclo. Acceso, permiso y autoría los valida
     * el servicio.
     *
     * @param alreadyProcessedMessage mensaje ya resuelto para el conflicto si el documento no está en
     *                                IN_REVIEW
     * @throws ConflictException si el documento no está en IN_REVIEW
     */
    public void approve(String alreadyProcessedMessage) {
        if (!isInReview()) {
            throw new ConflictException(alreadyProcessedMessage);
        }
        this.workflowStatus = DocumentWorkflowStatus.APPROVED;
    }

    /**
     * IN_REVIEW → DRAFT (devolución con observaciones, HU-38). No cambia el ciclo: lo abre el siguiente
     * envío. Acceso, permiso y autoría los valida el servicio.
     *
     * @param alreadyProcessedMessage mensaje ya resuelto para el conflicto si el documento no está en
     *                                IN_REVIEW
     * @throws ConflictException si el documento no está en IN_REVIEW
     */
    public void returnToAuthor(String alreadyProcessedMessage) {
        if (!isInReview()) {
            throw new ConflictException(alreadyProcessedMessage);
        }
        this.workflowStatus = DocumentWorkflowStatus.DRAFT;
    }

    /**
     * {@code true} si el rol no puede editar los metadatos en el estado actual del flujo (HU-40): en
     * revisión y archivado nadie; aprobado, todos salvo el ADMIN. Borrador y sin flujo siguen la regla
     * de HU-13, que valida el servicio.
     */
    public boolean isMetadataLockedFor(UserRole role) {
        return switch (this.workflowStatus) {
            case IN_REVIEW, ARCHIVED -> true;
            case APPROVED -> role != UserRole.ADMIN;
            case DRAFT, NOT_REQUIRED -> false;
        };
    }

    /** Editar un documento aprobado exige motivo del cambio (HU-40, D-04). */
    public boolean requiresChangeReason() {
        return this.workflowStatus == DocumentWorkflowStatus.APPROVED;
    }

    /** Solo se eliminan lógicamente borradores y documentos sin flujo (HU-40, D-10). */
    public boolean isDeletable() {
        return this.workflowStatus == DocumentWorkflowStatus.DRAFT
                || this.workflowStatus == DocumentWorkflowStatus.NOT_REQUIRED;
    }

    /** Marca el documento como eliminado lógicamente. */
    public void markAsDeleted() {
        this.status = DocumentStatus.DELETED;
    }

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
        if (status == null) {
            status = DocumentStatus.ACTIVE;
        }
        if (sensitivityLevel == null) {
            sensitivityLevel = SensitivityLevel.INTERNAL;
        }
        if (workflowStatus == null) {
            workflowStatus = DocumentWorkflowStatus.NOT_REQUIRED;
        }
    }
}
