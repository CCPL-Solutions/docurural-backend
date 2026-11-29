package co.edu.docurural.document.service;

import co.edu.docurural.document.dto.DocumentDetailResponseDto;
import co.edu.docurural.document.dto.DocumentSummaryResponseDto;
import co.edu.docurural.shared.audit.AuditContext;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;

public interface DocumentQueryService {

    DocumentDetailResponseDto findDetailById(Long id, AuditContext audit);

    /**
     * Conteos de documentos ACTIVE agrupados por categoría.
     * Usado por {@code CategoryService} para enriquecer el listado de categorías.
     *
     * @return mapa de {@code categoryId → count}; categorías sin documentos no aparecen.
     */
    Map<Long, Long> getActiveCountsByCategory();

    /**
     * Conteo de documentos ACTIVE de una categoría concreta.
     * Usado por {@code CategoryService} para el detalle de una categoría.
     */
    long getActiveCountByCategory(Long categoryId);

    /**
     * Total de documentos activos visibles para el usuario autenticado (HU-29 + HU-42).
     * Usado por el dashboard.
     */
    long countVisible();

    /**
     * Documentos activos visibles para el usuario autenticado, cargados desde {@code from} (inclusive).
     */
    long countVisibleUploadedSince(LocalDateTime from);

    /**
     * Documentos activos visibles para el usuario autenticado, contados por categoría.
     *
     * @return una entrada por cada id recibido (con 0 si no hay documentos visibles)
     */
    Map<Long, Long> countVisibleByCategory(Collection<Long> categoryIds);

    /**
     * Los documentos activos visibles más recientes del usuario autenticado, del más nuevo al más antiguo.
     *
     * @param limit cantidad máxima de documentos
     */
    List<DocumentSummaryResponseDto> findRecentVisible(int limit);
}
