package co.edu.docurural.document.entity;

import co.edu.docurural.document.enums.DocumentApprovalEventType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Evento del flujo de aprobación de un documento (tabla {@code document_approval_events}).
 *
 * <p>Es un registro solo de adición: no tiene setters y ninguna columna es actualizable, porque el
 * historial del trámite (HU-41) no debe poder reescribirse. {@code documentId} y {@code userId} son
 * identificadores planos y no {@code @ManyToOne}: así el módulo {@code document} no necesita el
 * repositorio del módulo {@code user} para registrar quién ejecutó la acción.
 */
@Entity
@Table(name = "document_approval_events")
@Getter
@Builder
@AllArgsConstructor
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DocumentApprovalEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "document_id", nullable = false, updatable = false)
    private Long documentId;

    @Column(name = "cycle_number", nullable = false, updatable = false)
    private int cycleNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false, updatable = false, length = 30)
    private DocumentApprovalEventType eventType;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Column(name = "comment", updatable = false, columnDefinition = "TEXT")
    private String comment;

    @Column(name = "file_hash_at_event", updatable = false, length = 64)
    private String fileHashAtEvent;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
    }
}
