package co.edu.docurural.dashboard.service;

import co.edu.docurural.category.repository.projection.CategoryNameView;
import co.edu.docurural.category.service.CategoryService;
import co.edu.docurural.dashboard.dto.CategoryDistributionItemResponseDto;
import co.edu.docurural.dashboard.dto.DashboardStatsResponseDto;
import co.edu.docurural.dashboard.dto.RecentDocumentResponseDto;
import co.edu.docurural.dashboard.dto.SummaryResponseDto;
import co.edu.docurural.dashboard.dto.TopCategoryResponseDto;
import co.edu.docurural.document.dto.DocumentSummaryResponseDto;
import co.edu.docurural.document.service.DocumentQueryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Agrega y expone los datos del dashboard (DSH-01).
 *
 * <p>Resuelve en una sola transacción de solo lectura: totales, distribución por categoría y los
 * 10 documentos más recientes (HU-24, HU-25, HU-26), todos calculados solo sobre los documentos
 * visibles para el usuario autenticado (HU-29 + HU-42). Los documentos se consultan a través de
 * {@link DocumentQueryService} y los nombres de categorías a través de {@link CategoryService}
 * para respetar la independencia de módulos.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class DashboardServiceImpl implements DashboardService {

    private static final int RECENT_DOCUMENTS_LIMIT = 10;

    private final DocumentQueryService documentQueryService;
    private final CategoryService categoryService;

    @Override
    @Transactional(readOnly = true)
    public DashboardStatsResponseDto getStats() {
        long totalActive = documentQueryService.countVisible();

        LocalDateTime firstOfMonth = LocalDate.now().withDayOfMonth(1).atStartOfDay();
        long thisMonth = documentQueryService.countVisibleUploadedSince(firstOfMonth);

        Map<Long, String> nameByCategory = categoryService
                .findAllCategoryNames(Sort.by("name")).stream()
                .collect(Collectors.toMap(CategoryNameView::getId, CategoryNameView::getName));

        Map<Long, Long> countByCategory = documentQueryService.countVisibleByCategory(nameByCategory.keySet())
                .entrySet().stream()
                .filter(entry -> entry.getValue() > 0)
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));

        TopCategoryResponseDto topCategory = buildTopCategory(countByCategory, nameByCategory, totalActive);
        List<CategoryDistributionItemResponseDto> distribution =
                buildDistribution(countByCategory, nameByCategory, totalActive);

        List<RecentDocumentResponseDto> recentDocuments =
                documentQueryService.findRecentVisible(RECENT_DOCUMENTS_LIMIT).stream()
                        .map(DashboardServiceImpl::toRecentDocumentResponse)
                        .toList();

        SummaryResponseDto summary = new SummaryResponseDto(totalActive, thisMonth, topCategory);
        return new DashboardStatsResponseDto(summary, distribution, recentDocuments);
    }

    private static TopCategoryResponseDto buildTopCategory(Map<Long, Long> countByCategory,
                                                           Map<Long, String> nameByCategory,
                                                           long totalActive) {
        if (totalActive == 0 || countByCategory.isEmpty()) {
            return null;
        }
        return countByCategory.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .map(e -> new TopCategoryResponseDto(
                        nameByCategory.getOrDefault(e.getKey(), ""),
                        e.getValue()))
                .orElse(null);
    }

    private static List<CategoryDistributionItemResponseDto> buildDistribution(
            Map<Long, Long> countByCategory,
            Map<Long, String> nameByCategory,
            long totalActive) {

        if (totalActive == 0 || countByCategory.isEmpty()) {
            return List.of();
        }
        return countByCategory.entrySet().stream()
                .filter(e -> e.getValue() > 0)
                .sorted(Comparator.comparingLong(Map.Entry<Long, Long>::getValue).reversed())
                .map(e -> {
                    double percentage = Math.round(e.getValue() * 10000.0 / totalActive) / 100.0;
                    return new CategoryDistributionItemResponseDto(
                            nameByCategory.getOrDefault(e.getKey(), ""),
                            e.getValue(),
                            percentage);
                })
                .toList();
    }

    private static RecentDocumentResponseDto toRecentDocumentResponse(DocumentSummaryResponseDto doc) {
        return new RecentDocumentResponseDto(
                doc.id(),
                doc.title(),
                doc.category(),
                doc.responsibleArea(),
                doc.fileFormat(),
                doc.createdAt());
    }
}
