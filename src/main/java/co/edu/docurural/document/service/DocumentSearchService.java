package co.edu.docurural.document.service;

import co.edu.docurural.document.dto.DocumentListResponseDto;
import co.edu.docurural.document.dto.DocumentPageRequestDto;
import co.edu.docurural.document.dto.DocumentSearchFiltersDto;
import co.edu.docurural.document.dto.FilterOptionsResponseDto;
import co.edu.docurural.shared.audit.AuditContext;

public interface DocumentSearchService {

    /**
     * Lista y busca documentos visibles para el usuario autenticado (HU-15, HU-20, HU-21, HU-42).
     * Los documentos que el usuario no puede ver se excluyen sin dejar rastro en el resultado.
     */
    DocumentListResponseDto search(
            DocumentSearchFiltersDto filters, DocumentPageRequestDto paging, AuditContext audit);

    /**
     * Opciones del panel de filtros según lo que el usuario autenticado puede ver.
     */
    FilterOptionsResponseDto getFilterOptions();
}
