package co.edu.docurural.document.dto;

import java.time.LocalDate;

/**
 * Criterios de búsqueda y filtrado del listado de documentos (HU-20, HU-21, HU-42).
 */
public record DocumentSearchFiltersDto(
        String q,
        Long categoryId,
        String responsibleArea,
        LocalDate dateFrom,
        LocalDate dateTo,
        Long uploadedBy,
        String workflowStatus
) {
}
