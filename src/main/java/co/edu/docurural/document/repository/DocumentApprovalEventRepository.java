package co.edu.docurural.document.repository;

import co.edu.docurural.document.entity.DocumentApprovalEvent;
import co.edu.docurural.document.enums.DocumentApprovalEventType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface DocumentApprovalEventRepository extends JpaRepository<DocumentApprovalEvent, Long> {

    /** Fecha del envío del ciclo en curso (ficha, HU-35). */
    Optional<DocumentApprovalEvent> findFirstByDocumentIdAndCycleNumberAndEventType(
            Long documentId, int cycleNumber, DocumentApprovalEventType eventType);
}
