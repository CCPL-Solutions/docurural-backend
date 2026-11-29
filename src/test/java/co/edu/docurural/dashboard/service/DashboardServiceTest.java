package co.edu.docurural.dashboard.service;

import co.edu.docurural.category.repository.projection.CategoryNameView;
import co.edu.docurural.category.service.CategoryService;
import co.edu.docurural.dashboard.dto.CategoryDistributionItemResponseDto;
import co.edu.docurural.dashboard.dto.DashboardStatsResponseDto;
import co.edu.docurural.document.dto.DocumentSummaryResponseDto;
import co.edu.docurural.document.enums.DocumentFormat;
import co.edu.docurural.document.service.DocumentQueryService;
import co.edu.docurural.support.TestFixtures;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Sort;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DashboardServiceTest {

    private static final int RECENT_LIMIT = 10;

    @Mock
    DocumentQueryService documentQueryService;
    @Mock
    CategoryService categoryService;

    @InjectMocks
    DashboardServiceImpl dashboardService;

    // -------------------------------------------------------------------------
    // Helpers de stub
    // -------------------------------------------------------------------------

    private void stubEmpty() {
        stubTotals(0L, 0L);
        when(documentQueryService.countVisibleByCategory(anyCollection())).thenReturn(Map.of());
        when(documentQueryService.findRecentVisible(RECENT_LIMIT)).thenReturn(List.of());
        when(categoryService.findAllCategoryNames(any(Sort.class))).thenReturn(List.of());
    }

    private void stubTotals(long total, long thisMonth) {
        when(documentQueryService.countVisible()).thenReturn(total);
        when(documentQueryService.countVisibleUploadedSince(any(LocalDateTime.class))).thenReturn(thisMonth);
    }

    /** Conteos por categoría en el orden dado, como los devuelve el servicio de documentos. */
    private static Map<Long, Long> counts(long... idCountPairs) {
        Map<Long, Long> counts = new LinkedHashMap<>();
        for (int i = 0; i < idCountPairs.length; i += 2) {
            counts.put(idCountPairs[i], idCountPairs[i + 1]);
        }
        return counts;
    }

    private static DocumentSummaryResponseDto summary(Long id, String category) {
        return new DocumentSummaryResponseDto(id, "Acta Consejo Directivo Marzo 2026", category, "Rectoría",
                LocalDate.of(2026, 3, 15), DocumentFormat.PDF, 524288L, "Ana Admin",
                TestFixtures.FIXED_CREATED_AT, "INTERNAL", "NOT_REQUIRED");
    }

    /** Projection anónima ligera id/name para el stub del dashboard. */
    private static CategoryNameView nameView(Long id, String name) {
        return new CategoryNameView() {
            @Override public Long getId() { return id; }
            @Override public String getName() { return name; }
        };
    }

    // -------------------------------------------------------------------------
    // Repositorio vacío
    // -------------------------------------------------------------------------

    @Test
    void getStats_returnsZeroAndNullTop_whenRepositoryIsEmpty() {
        stubEmpty();

        DashboardStatsResponseDto result = dashboardService.getStats();

        assertThat(result.summary().totalActiveDocuments()).isZero();
        assertThat(result.summary().documentsUploadedThisMonth()).isZero();
        assertThat(result.summary().topCategory()).isNull();
        assertThat(result.categoryDistribution()).isEmpty();
        assertThat(result.recentDocuments()).isEmpty();
    }

    // -------------------------------------------------------------------------
    // Repositorio con datos
    // -------------------------------------------------------------------------

    @Test
    void getStats_returnsAggregateWithTopCategory_whenRepositoryHasDocuments() {
        stubTotals(29L, 5L);
        when(documentQueryService.countVisibleByCategory(anyCollection())).thenReturn(counts(1L, 18L, 2L, 11L));
        when(documentQueryService.findRecentVisible(RECENT_LIMIT)).thenReturn(List.of(summary(1L, "Actas")));
        when(categoryService.findAllCategoryNames(any(Sort.class)))
                .thenReturn(List.of(nameView(1L, "Actas"), nameView(2L, "Informes")));

        DashboardStatsResponseDto result = dashboardService.getStats();

        assertThat(result.summary().totalActiveDocuments()).isEqualTo(29L);
        assertThat(result.summary().documentsUploadedThisMonth()).isEqualTo(5L);
        assertThat(result.summary().topCategory()).isNotNull();
        assertThat(result.summary().topCategory().name()).isEqualTo("Actas");
        assertThat(result.summary().topCategory().count()).isEqualTo(18L);
        assertThat(result.recentDocuments()).hasSize(1);
    }

    // -------------------------------------------------------------------------
    // Cálculo de porcentajes
    // -------------------------------------------------------------------------

    @Test
    void getStats_calculatesPercentagesWithTwoDecimals() {
        stubTotals(47L, 0L);
        when(documentQueryService.countVisibleByCategory(anyCollection()))
                .thenReturn(counts(1L, 18L, 2L, 11L, 3L, 8L, 4L, 6L, 5L, 4L));
        when(documentQueryService.findRecentVisible(RECENT_LIMIT)).thenReturn(List.of());
        when(categoryService.findAllCategoryNames(any(Sort.class)))
                .thenReturn(List.of(
                        nameView(1L, "Actas"), nameView(2L, "Circulares"),
                        nameView(3L, "Contratos"), nameView(4L, "Informes"), nameView(5L, "PRAE")));

        DashboardStatsResponseDto result = dashboardService.getStats();

        List<CategoryDistributionItemResponseDto> dist = result.categoryDistribution();
        assertThat(dist.get(0).categoryName()).isEqualTo("Actas");
        assertThat(dist.get(0).percentage()).isEqualTo(38.30);
        assertThat(dist.get(1).percentage()).isEqualTo(23.40);
        assertThat(dist.get(2).percentage()).isEqualTo(17.02);
        assertThat(dist.get(3).percentage()).isEqualTo(12.77);
        assertThat(dist.get(4).percentage()).isEqualTo(8.51);
    }

    // -------------------------------------------------------------------------
    // Categorías sin documentos no aparecen en la distribución
    // -------------------------------------------------------------------------

    @Test
    void getStats_excludesCategoriesWithoutActiveDocuments() {
        stubTotals(10L, 0L);
        when(documentQueryService.countVisibleByCategory(anyCollection())).thenReturn(counts(1L, 10L, 2L, 0L));
        when(documentQueryService.findRecentVisible(RECENT_LIMIT)).thenReturn(List.of());
        when(categoryService.findAllCategoryNames(any(Sort.class)))
                .thenReturn(List.of(nameView(1L, "Actas"), nameView(2L, "Sin Documentos")));

        DashboardStatsResponseDto result = dashboardService.getStats();

        assertThat(result.categoryDistribution()).hasSize(1);
        assertThat(result.categoryDistribution().get(0).categoryName()).isEqualTo("Actas");
    }

    // -------------------------------------------------------------------------
    // Documentos ACTIVE cuya categoría está INACTIVE siguen contando
    // -------------------------------------------------------------------------

    @Test
    void getStats_includesDocumentsFromInactiveCategories() {
        stubTotals(3L, 0L);
        when(documentQueryService.countVisibleByCategory(anyCollection())).thenReturn(counts(99L, 3L));
        when(documentQueryService.findRecentVisible(RECENT_LIMIT)).thenReturn(List.of());
        when(categoryService.findAllCategoryNames(any(Sort.class)))
                .thenReturn(List.of(nameView(99L, "Categoría Inactiva")));

        DashboardStatsResponseDto result = dashboardService.getStats();

        assertThat(result.categoryDistribution()).hasSize(1);
        assertThat(result.categoryDistribution().get(0).categoryName()).isEqualTo("Categoría Inactiva");
        assertThat(result.summary().topCategory()).isNotNull();
        assertThat(result.summary().topCategory().name()).isEqualTo("Categoría Inactiva");
    }

    // -------------------------------------------------------------------------
    // Documentos recientes — mapeo de campos
    // -------------------------------------------------------------------------

    @Test
    void getStats_recentDocumentsMapOnlySpecFields() {
        DocumentSummaryResponseDto doc = summary(42L, "Actas");
        stubTotals(1L, 0L);
        when(documentQueryService.countVisibleByCategory(anyCollection())).thenReturn(counts(1L, 1L));
        when(documentQueryService.findRecentVisible(RECENT_LIMIT)).thenReturn(List.of(doc));
        when(categoryService.findAllCategoryNames(any(Sort.class)))
                .thenReturn(List.of(nameView(1L, "Actas")));

        DashboardStatsResponseDto result = dashboardService.getStats();

        assertThat(result.recentDocuments()).hasSize(1);
        var recent = result.recentDocuments().get(0);
        assertThat(recent.id()).isEqualTo(42L);
        assertThat(recent.title()).isEqualTo(doc.title());
        assertThat(recent.category()).isEqualTo("Actas");
        assertThat(recent.responsibleArea()).isEqualTo(doc.responsibleArea());
        assertThat(recent.fileFormat()).isEqualTo(doc.fileFormat());
        assertThat(recent.createdAt()).isEqualTo(TestFixtures.FIXED_CREATED_AT);
    }

    // -------------------------------------------------------------------------
    // Distribución ordenada por count DESC
    // -------------------------------------------------------------------------

    @Test
    void getStats_distributionOrderedByCountDesc() {
        stubTotals(15L, 0L);
        when(documentQueryService.countVisibleByCategory(anyCollection()))
                .thenReturn(counts(3L, 7L, 1L, 5L, 2L, 3L));
        when(documentQueryService.findRecentVisible(RECENT_LIMIT)).thenReturn(List.of());
        when(categoryService.findAllCategoryNames(any(Sort.class)))
                .thenReturn(List.of(nameView(1L, "A"), nameView(2L, "B"), nameView(3L, "C")));

        DashboardStatsResponseDto result = dashboardService.getStats();

        List<CategoryDistributionItemResponseDto> dist = result.categoryDistribution();
        assertThat(dist.get(0).categoryName()).isEqualTo("C");
        assertThat(dist.get(1).categoryName()).isEqualTo("A");
        assertThat(dist.get(2).categoryName()).isEqualTo("B");
    }

    // -------------------------------------------------------------------------
    // HU-42: solo se consultan los documentos visibles
    // -------------------------------------------------------------------------

    @Test
    void getStats_requestsRecentVisibleWithLimit10() {
        stubEmpty();

        dashboardService.getStats();

        verify(documentQueryService).findRecentVisible(10);
    }

    @Test
    @SuppressWarnings("unchecked")
    void getStats_passesAllCategoryIdsToCountVisibleByCategory() {
        stubTotals(0L, 0L);
        when(documentQueryService.countVisibleByCategory(anyCollection())).thenReturn(Map.of());
        when(documentQueryService.findRecentVisible(RECENT_LIMIT)).thenReturn(List.of());
        when(categoryService.findAllCategoryNames(any(Sort.class)))
                .thenReturn(List.of(nameView(1L, "A"), nameView(2L, "B")));

        dashboardService.getStats();

        ArgumentCaptor<Collection<Long>> idsCaptor = ArgumentCaptor.forClass(Collection.class);
        verify(documentQueryService).countVisibleByCategory(idsCaptor.capture());
        assertThat(idsCaptor.getValue()).containsExactlyInAnyOrder(1L, 2L);
    }
}
