package co.edu.docurural.document.controller;

import co.edu.docurural.document.dto.ApproveDocumentRequestDto;
import co.edu.docurural.document.dto.ApproveDocumentResponseDto;
import co.edu.docurural.document.dto.BatchUploadDocumentRequestDto;
import co.edu.docurural.document.dto.BatchUploadDocumentResponseDto;
import co.edu.docurural.document.dto.DeleteDocumentResponseDto;
import co.edu.docurural.document.dto.DocumentDetailResponseDto;
import co.edu.docurural.document.dto.DocumentFileContentDto;
import co.edu.docurural.document.dto.DocumentListResponseDto;
import co.edu.docurural.document.dto.DocumentPageRequestDto;
import co.edu.docurural.document.dto.DocumentSearchFiltersDto;
import co.edu.docurural.document.dto.FilterOptionsResponseDto;
import co.edu.docurural.document.dto.ReturnDocumentRequestDto;
import co.edu.docurural.document.dto.ReturnDocumentResponseDto;
import co.edu.docurural.document.dto.SubmitDocumentRequestDto;
import co.edu.docurural.document.dto.SubmitDocumentResponseDto;
import co.edu.docurural.document.dto.UpdateDocumentMetadataRequestDto;
import co.edu.docurural.document.dto.UpdateDocumentMetadataResponseDto;
import co.edu.docurural.document.dto.UploadDocumentRequestDto;
import co.edu.docurural.document.dto.UploadDocumentResponseDto;
import co.edu.docurural.document.service.DocumentBatchService;
import co.edu.docurural.document.service.DocumentCommandService;
import co.edu.docurural.document.service.DocumentContentService;
import co.edu.docurural.document.service.DocumentQueryService;
import co.edu.docurural.document.service.DocumentSearchService;
import co.edu.docurural.document.service.DocumentWorkflowService;
import co.edu.docurural.shared.audit.AuditContext;
import co.edu.docurural.shared.audit.AuditContextResolver;
import co.edu.docurural.shared.dto.ApiErrorResponseDto;
import co.edu.docurural.shared.util.ContentDispositionResolver;
import co.edu.docurural.shared.util.FileNameSanitizer;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.Resource;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;

/**
 * Controlador REST del módulo de Documentos (DOC-01..DOC-08 / HU-09..HU-14, HU-20..HU-22).
 *
 * <p>El {@code context-path} {@code /api} se configura globalmente; el mapping incluye {@code /documents}.
 */
@RestController
@RequestMapping("/documents")
@RequiredArgsConstructor
@Slf4j
@Tag(name = "Documentos", description = "Gestión de documentos del repositorio — DOC-01..DOC-08")
@SecurityRequirement(name = "bearerAuth")
public class DocumentController {

    private final DocumentCommandService documentCommandService;
    private final DocumentQueryService documentQueryService;
    private final DocumentSearchService documentSearchService;
    private final DocumentContentService documentContentService;
    private final DocumentBatchService documentBatchService;
    private final DocumentWorkflowService documentWorkflowService;
    private final AuditContextResolver auditContextResolver;
    private final ContentDispositionResolver contentDispositionResolver;

    /**
     * DOC-01 / SRC-01 — HU-15, HU-20, HU-21, HU-22: lista y búsqueda paginada de documentos activos.
     *
     * <p>Todos los parámetros son opcionales y se combinan con AND. El parámetro {@code uploadedBy}
     * es ignorado silenciosamente para roles EDITOR y READER.
     */
    @Operation(
            summary = "Buscar y listar documentos activos",
            description = "DOC-01 / SRC-01 — HU-15, HU-20, HU-21, HU-22. Lista paginada de documentos con "
                    + "status=ACTIVE, con soporte de búsqueda por texto libre (q) y filtros opcionales "
                    + "combinables con AND, incluido el estado del flujo (workflowStatus). "
                    + "Solo se listan los documentos visibles para el usuario (HU-29, HU-42). "
                    + "El parámetro uploadedBy solo aplica para ADMIN. "
                    + "Accesible para todos los roles autenticados.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Lista de documentos retornada exitosamente",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = DocumentListResponseDto.class))),
            @ApiResponse(responseCode = "400", description = "Parámetros inválidos: q < 2 caracteres, "
                    + "dateFrom posterior a dateTo, size > 50, workflowStatus desconocido, "
                    + "o campo/dirección de ordenamiento no soportados",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class))),
            @ApiResponse(responseCode = "401", description = "Token ausente o expirado",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class))),
            @ApiResponse(responseCode = "500", description = "Error interno del servidor",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class)))
    })
    @PreAuthorize("hasAnyRole('ADMIN', 'EDITOR', 'READER')")
    @GetMapping
    public ResponseEntity<DocumentListResponseDto> list(
            @Parameter(name = "q", description = "Texto libre de búsqueda (2–100 caracteres). Busca en título, descripción y nombre del archivo.", example = "acta")
            @RequestParam(value = "q", required = false) String q,
            @Parameter(name = "categoryId", description = "ID de categoría para filtrar documentos", example = "3")
            @RequestParam(value = "categoryId", required = false) Long categoryId,
            @Parameter(name = "responsibleArea", description = "Área responsable (búsqueda parcial, insensible a mayúsculas)", example = "Rectoría")
            @RequestParam(value = "responsibleArea", required = false) String responsibleArea,
            @Parameter(name = "dateFrom", description = "Fecha mínima del documento (YYYY-MM-DD)", example = "2026-01-01")
            @RequestParam(value = "dateFrom", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFrom,
            @Parameter(name = "dateTo", description = "Fecha máxima del documento (YYYY-MM-DD)", example = "2026-05-31")
            @RequestParam(value = "dateTo", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateTo,
            @Parameter(name = "uploadedBy", description = "ID del usuario que cargó el documento. Solo aplica para ADMIN; ignorado para otros roles.", example = "1")
            @RequestParam(value = "uploadedBy", required = false) Long uploadedBy,
            @Parameter(name = "workflowStatus", description = "Estado del flujo: NOT_REQUIRED | DRAFT | IN_REVIEW | APPROVED | ARCHIVED", example = "IN_REVIEW")
            @RequestParam(value = "workflowStatus", required = false) String workflowStatus,
            @Parameter(name = "page", description = "Número de página (default 1)", example = "1")
            @RequestParam(value = "page", required = false) Integer page,
            @Parameter(name = "size", description = "Documentos por página (default 20, máx 50)", example = "20")
            @RequestParam(value = "size", required = false) Integer size,
            @Parameter(name = "sortBy", description = "Campo de ordenamiento: createdAt | title | documentDate", example = "createdAt")
            @RequestParam(value = "sortBy", required = false) String sortBy,
            @Parameter(name = "sortDir", description = "Dirección: asc | desc", example = "desc")
            @RequestParam(value = "sortDir", required = false) String sortDir,
            HttpServletRequest httpRequest) {

        AuditContext audit = auditContextResolver.resolve(httpRequest);

        log.debug("GET /documents q='{}' categoryId={} responsibleArea='{}' dateFrom={} dateTo={} "
                        + "uploadedBy={} workflowStatus={} page={} size={} sortBy={} sortDir={}",
                q, categoryId, responsibleArea, dateFrom, dateTo, uploadedBy, workflowStatus,
                page, size, sortBy, sortDir);

        DocumentSearchFiltersDto filters = new DocumentSearchFiltersDto(
                q, categoryId, responsibleArea, dateFrom, dateTo, uploadedBy, workflowStatus);
        DocumentPageRequestDto paging = new DocumentPageRequestDto(page, size, sortBy, sortDir);

        return ResponseEntity.ok(documentSearchService.search(filters, paging, audit));
    }

    /**
     * SRC-02 / HU-21: retorna las categorías activas y, solo para ADMIN, los usuarios activos
     * disponibles para poblar los selectores del panel de filtros.
     */
    @Operation(
            summary = "Obtener opciones de filtros",
            description = "SRC-02 — HU-21. Retorna categorías activas ordenadas por nombre y, "
                    + "solo para ADMIN, usuarios activos ordenados por nombre. "
                    + "Accesible para todos los roles autenticados.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Opciones de filtro retornadas exitosamente",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = FilterOptionsResponseDto.class))),
            @ApiResponse(responseCode = "401", description = "Token ausente o expirado",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class))),
            @ApiResponse(responseCode = "500", description = "Error interno del servidor",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class)))
    })
    @PreAuthorize("hasAnyRole('ADMIN', 'EDITOR', 'READER')")
    @GetMapping("/filter-options")
    public ResponseEntity<FilterOptionsResponseDto> filterOptions() {
        log.debug("GET /documents/filter-options");
        return ResponseEntity.ok(documentSearchService.getFilterOptions());
    }

    /**
     * DOC-02 / HU-11: retorna la ficha completa de metadatos de un documento activo.
     */
    @Operation(
            summary = "Obtener documento por ID",
            description = "DOC-02 — Devuelve los metadatos completos del documento. Accesible para todos los roles.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Ficha del documento retornada exitosamente",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = DocumentDetailResponseDto.class))),
            @ApiResponse(responseCode = "401", description = "Token ausente o expirado",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class))),
            @ApiResponse(responseCode = "404", description = "Documento no existe o fue eliminado",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class))),
            @ApiResponse(responseCode = "500", description = "Error interno del servidor",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class)))
    })
    @PreAuthorize("hasAnyRole('ADMIN', 'EDITOR', 'READER')")
    @GetMapping("/{id}")
    public ResponseEntity<DocumentDetailResponseDto> getById(@PathVariable Long id, HttpServletRequest httpRequest) {
        log.debug("GET /documents/{}", id);
        AuditContext audit = auditContextResolver.resolve(httpRequest);
        return ResponseEntity.ok(documentQueryService.findDetailById(id, audit));
    }

    /**
     * DOC-05 / HU-13 / HU-40: edita metadatos de un documento activo (200), según su estado en el flujo.
     */
    @Operation(
            summary = "Editar metadatos de documento",
            description = "DOC-05 — Actualiza título, descripción, categoría, área responsable y fecha del documento. "
                    + "ADMIN puede editar cualquier documento; EDITOR solo documentos propios. "
                    + "HU-40: nadie edita documentos IN_REVIEW ni ARCHIVED; un APPROVED solo lo edita un ADMIN "
                    + "con changeReason (10 a 500 caracteres).")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Metadatos actualizados exitosamente",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = UpdateDocumentMetadataResponseDto.class))),
            @ApiResponse(responseCode = "400",
                    description = "Campos inválidos, o motivo del cambio ausente/inválido en un documento aprobado",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class))),
            @ApiResponse(responseCode = "401", description = "Token ausente o expirado",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class))),
            @ApiResponse(responseCode = "403", description = "Sin permisos para editar el documento solicitado",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class))),
            @ApiResponse(responseCode = "404", description = "Documento no existe, fue eliminado o categoría inválida",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class))),
            @ApiResponse(responseCode = "409",
                    description = "El documento está en revisión, aprobado (no ADMIN) o archivado y no puede modificarse",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class))),
            @ApiResponse(responseCode = "500", description = "Error interno del servidor",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class)))
    })
    @PreAuthorize("hasAnyRole('ADMIN', 'EDITOR')")
    @PutMapping("/{id}")
    public ResponseEntity<UpdateDocumentMetadataResponseDto> updateMetadata(
            @PathVariable Long id,
            @Valid @RequestBody UpdateDocumentMetadataRequestDto request,
            HttpServletRequest httpRequest) {
        log.debug("PUT /documents/{}", id);
        UpdateDocumentMetadataResponseDto response = documentCommandService.updateMetadata(
                id, request, auditContextResolver.resolve(httpRequest));
        return ResponseEntity.ok(response);
    }

    /**
     * DOC-06 / HU-14 / HU-40: elimina lógicamente un documento en borrador o sin flujo (200).
     */
    @Operation(
            summary = "Eliminar documento (lógico)",
            description = "DOC-06 — Cambia el estado del documento de ACTIVE a DELETED. "
                    + "No elimina el archivo físico en el MVP. Solo accesible para ADMIN. "
                    + "HU-40: solo documentos DRAFT o NOT_REQUIRED.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Documento eliminado lógicamente",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = DeleteDocumentResponseDto.class))),
            @ApiResponse(responseCode = "401", description = "Token ausente o expirado",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class))),
            @ApiResponse(responseCode = "403", description = "Acceso denegado (no ADMIN)",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class))),
            @ApiResponse(responseCode = "404", description = "No existe un documento activo con el ID indicado",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class))),
            @ApiResponse(responseCode = "409",
                    description = "Solo se pueden eliminar documentos en borrador o sin flujo de aprobación",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class))),
            @ApiResponse(responseCode = "500", description = "Error interno del servidor",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class)))
    })
    @PreAuthorize("hasRole('ADMIN')")
    @DeleteMapping("/{id}")
    public ResponseEntity<DeleteDocumentResponseDto> deleteLogical(
            @PathVariable Long id,
            HttpServletRequest httpRequest) {
        log.debug("DELETE /documents/{}", id);
        DeleteDocumentResponseDto response = documentCommandService.deleteLogical(
                id, auditContextResolver.resolve(httpRequest));
        return ResponseEntity.ok(response);
    }

    /**
     * HU-35: envía a revisión un documento en Borrador (200).
     *
     * <p>El cuerpo es opcional: sin él, el envío se registra sin nota. No se declara {@code consumes}
     * para aceptar también la solicitud sin cuerpo ni {@code Content-Type}.
     */
    @Operation(
            summary = "Enviar documento a revisión",
            description = "HU-35 — Pasa un documento de DRAFT a IN_REVIEW y registra el evento SUBMITTED. "
                    + "Solo el autor o un ADMIN.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Documento enviado a revisión",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = SubmitDocumentResponseDto.class))),
            @ApiResponse(responseCode = "400", description = "La nota supera los 500 caracteres",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class))),
            @ApiResponse(responseCode = "401", description = "Token ausente o expirado",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class))),
            @ApiResponse(responseCode = "403", description = "Rol READER, documento no visible para el usuario "
                    + "o EDITOR que no es el autor",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class))),
            @ApiResponse(responseCode = "404", description = "No existe un documento activo con el ID indicado",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class))),
            @ApiResponse(responseCode = "409", description = "El documento ya no está en borrador",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class))),
            @ApiResponse(responseCode = "500", description = "Error interno del servidor",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class)))
    })
    @PreAuthorize("hasAnyRole('ADMIN', 'EDITOR')")
    @PostMapping("/{id}/submit")
    public ResponseEntity<SubmitDocumentResponseDto> submit(
            @PathVariable Long id,
            @Valid @RequestBody(required = false) SubmitDocumentRequestDto request,
            HttpServletRequest httpRequest) {
        log.debug("POST /documents/{}/submit", id);
        SubmitDocumentResponseDto response = documentWorkflowService.submitForReview(
                id, request, auditContextResolver.resolve(httpRequest));
        return ResponseEntity.ok(response);
    }

    /**
     * HU-37: aprueba un documento En revisión y registra el visto bueno digital (200).
     *
     * <p>El cuerpo es opcional: sin él, la aprobación se registra sin comentario. No se declara
     * {@code consumes} para aceptar también la solicitud sin cuerpo ni {@code Content-Type}.
     */
    @Operation(
            summary = "Aprobar documento (visto bueno digital)",
            description = "HU-37 — Pasa un documento de IN_REVIEW a APPROVED y registra el evento APPROVED con el "
                    + "ciclo vigente, el comentario y la huella SHA-256 del archivo. Solo un aprobador activo "
                    + "distinto del autor; RESTRICTED/CONFIDENTIAL solo un ADMIN aprobador.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Documento aprobado",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApproveDocumentResponseDto.class))),
            @ApiResponse(responseCode = "400", description = "El comentario supera los 1000 caracteres",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class))),
            @ApiResponse(responseCode = "401", description = "Token ausente o expirado",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class))),
            @ApiResponse(responseCode = "403", description = "Rol READER, documento no visible para el usuario, "
                    + "sin permiso de aprobar vigente o el usuario es el autor del documento",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class))),
            @ApiResponse(responseCode = "404", description = "No existe un documento activo con el ID indicado",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class))),
            @ApiResponse(responseCode = "409", description = "El documento ya fue procesado por otro usuario "
                    + "o no está en revisión",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class))),
            @ApiResponse(responseCode = "500", description = "Error interno del servidor",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class)))
    })
    @PreAuthorize("hasAnyRole('ADMIN', 'EDITOR')")
    @PostMapping("/{id}/approve")
    public ResponseEntity<ApproveDocumentResponseDto> approve(
            @PathVariable Long id,
            @Valid @RequestBody(required = false) ApproveDocumentRequestDto request,
            HttpServletRequest httpRequest) {
        log.debug("POST /documents/{}/approve", id);
        ApproveDocumentResponseDto response = documentWorkflowService.approve(
                id, request, auditContextResolver.resolve(httpRequest));
        return ResponseEntity.ok(response);
    }

    /**
     * HU-38: devuelve al autor un documento En revisión con observaciones obligatorias (200).
     *
     * <p>El cuerpo es obligatorio. Las observaciones se validan aquí, antes de cualquier regla de negocio.
     */
    @Operation(
            summary = "Devolver documento con observaciones",
            description = "HU-38 — Pasa un documento de IN_REVIEW a DRAFT y registra el evento RETURNED con el "
                    + "ciclo vigente y las observaciones (10 a 1000 caracteres). Mismas condiciones que aprobar: "
                    + "aprobador activo distinto del autor; RESTRICTED/CONFIDENTIAL solo un ADMIN aprobador.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Documento devuelto al autor",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ReturnDocumentResponseDto.class))),
            @ApiResponse(responseCode = "400", description = "Sin cuerpo, o observaciones ausentes, de menos de 10 "
                    + "o de más de 1000 caracteres",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class))),
            @ApiResponse(responseCode = "401", description = "Token ausente o expirado",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class))),
            @ApiResponse(responseCode = "403", description = "Rol READER, documento no visible para el usuario, "
                    + "sin permiso de aprobar vigente o el usuario es el autor del documento",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class))),
            @ApiResponse(responseCode = "404", description = "No existe un documento activo con el ID indicado",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class))),
            @ApiResponse(responseCode = "409", description = "El documento ya fue procesado por otro usuario "
                    + "o no está en revisión",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class))),
            @ApiResponse(responseCode = "500", description = "Error interno del servidor",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class)))
    })
    @PreAuthorize("hasAnyRole('ADMIN', 'EDITOR')")
    @PostMapping("/{id}/return")
    public ResponseEntity<ReturnDocumentResponseDto> returnToAuthor(
            @PathVariable Long id,
            @Valid @RequestBody ReturnDocumentRequestDto request,
            HttpServletRequest httpRequest) {
        log.debug("POST /documents/{}/return", id);
        ReturnDocumentResponseDto response = documentWorkflowService.returnToAuthor(
                id, request, auditContextResolver.resolve(httpRequest));
        return ResponseEntity.ok(response);
    }

    /**
     * DOC-07 / HU-11: retorna el stream binario del archivo para visualización en línea.
     *
     * <p>PDF, JPG y PNG se sirven con {@code Content-Disposition: inline} para abrir en el navegador.
     * DOCX y XLSX se sirven con {@code Content-Disposition: attachment} para forzar la descarga.
     * El evento {@code VIEW} queda registrado en {@code activity_log}.
     */
    @Operation(
            summary = "Visualizar documento",
            description = "DOC-07 — Devuelve el stream binario del archivo. PDF/JPG/PNG abren en el navegador (inline); "
                    + "DOCX/XLSX se descargan (attachment). Registra acción VIEW en activity_log.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Stream del archivo retornado exitosamente; el Content-Type varía según el formato del documento",
                    content = {
                            @Content(mediaType = "application/pdf",
                                    schema = @Schema(type = "string", format = "binary")),
                            @Content(mediaType = "image/jpeg",
                                    schema = @Schema(type = "string", format = "binary")),
                            @Content(mediaType = "image/png",
                                    schema = @Schema(type = "string", format = "binary")),
                            @Content(mediaType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                    schema = @Schema(type = "string", format = "binary")),
                            @Content(mediaType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                    schema = @Schema(type = "string", format = "binary"))
                    }),
            @ApiResponse(responseCode = "401", description = "Token ausente o expirado",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class))),
            @ApiResponse(responseCode = "404", description = "Documento no existe o archivo físico no disponible",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class))),
            @ApiResponse(responseCode = "500", description = "Error interno del servidor",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class)))
    })
    @PreAuthorize("hasAnyRole('ADMIN', 'EDITOR', 'READER')")
    @GetMapping("/{id}/view")
    public ResponseEntity<Resource> view(@PathVariable Long id, HttpServletRequest httpRequest) {
        log.debug("GET /documents/{}/view", id);
        AuditContext audit = auditContextResolver.resolve(httpRequest);
        DocumentFileContentDto content = documentContentService.openForView(id, audit);
        ContentDisposition disposition = contentDispositionResolver.forView(
                content.format(), content.originalFileName());
        return buildFileResponse(content, disposition);
    }

    /**
     * DOC-08 / HU-12: retorna el stream binario del archivo para descarga.
     *
     * <p>Siempre se sirve con {@code Content-Disposition: attachment}, independientemente del formato,
     * para forzar la descarga en el navegador.
     * El evento {@code DOWNLOAD} queda registrado en {@code activity_log}.
     */
    @Operation(
            summary = "Descargar documento",
            description = "DOC-08 — Devuelve el stream binario del archivo con Content-Disposition: attachment "
                    + "para forzar la descarga en el navegador. Accesible para todos los roles. "
                    + "Registra acción DOWNLOAD en activity_log.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Stream del archivo retornado para descarga; el Content-Type varía según el formato del documento",
                    content = {
                            @Content(mediaType = "application/pdf",
                                    schema = @Schema(type = "string", format = "binary")),
                            @Content(mediaType = "image/jpeg",
                                    schema = @Schema(type = "string", format = "binary")),
                            @Content(mediaType = "image/png",
                                    schema = @Schema(type = "string", format = "binary")),
                            @Content(mediaType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                    schema = @Schema(type = "string", format = "binary")),
                            @Content(mediaType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                    schema = @Schema(type = "string", format = "binary"))
                    }),
            @ApiResponse(responseCode = "401", description = "Token ausente o expirado",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class))),
            @ApiResponse(responseCode = "404", description = "Documento no existe o archivo físico no disponible",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class))),
            @ApiResponse(responseCode = "500", description = "Error interno del servidor",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class)))
    })
    @PreAuthorize("hasAnyRole('ADMIN', 'EDITOR', 'READER')")
    @GetMapping("/{id}/download")
    public ResponseEntity<Resource> download(@PathVariable Long id, HttpServletRequest httpRequest) {
        log.debug("GET /documents/{}/download", id);
        AuditContext audit = auditContextResolver.resolve(httpRequest);
        DocumentFileContentDto content = documentContentService.openForDownload(id, audit);
        ContentDisposition disposition = contentDispositionResolver.forDownload(content.originalFileName());
        return buildFileResponse(content, disposition);
    }

    private ResponseEntity<Resource> buildFileResponse(DocumentFileContentDto content,
                                                        ContentDisposition disposition) {
        return ResponseEntity.ok()
                .contentType(content.format().toMediaType())
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .contentLength(content.fileSizeBytes())
                .header("X-File-Name", FileNameSanitizer.forHttpHeader(content.originalFileName()))
                .header("X-File-Size", String.valueOf(content.fileSizeBytes()))
                .body(content.resource());
    }

    /**
     * DOC-03 / HU-09: carga un documento individual (201).
     */
    @Operation(
            summary = "Cargar documento",
            description = "Carga un documento al repositorio con sus metadatos. Solo accesible para roles ADMIN y EDITOR.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Documento cargado exitosamente",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = UploadDocumentResponseDto.class))),
            @ApiResponse(responseCode = "400", description = "Campos obligatorios faltantes o inválidos",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class))),
            @ApiResponse(responseCode = "401", description = "Token ausente o expirado",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class))),
            @ApiResponse(responseCode = "403", description = "Acceso denegado (rol READER)",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class))),
            @ApiResponse(responseCode = "404", description = "Categoría no existe o está inactiva",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class))),
            @ApiResponse(responseCode = "413", description = "El archivo supera el tamaño máximo de 10 MB",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class))),
            @ApiResponse(responseCode = "415", description = "Tipo de archivo no permitido",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class))),
            @ApiResponse(responseCode = "500", description = "Error interno del servidor",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class)))
    })
    @PreAuthorize("hasAnyRole('ADMIN', 'EDITOR')")
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<UploadDocumentResponseDto> upload(
            @Valid @ModelAttribute UploadDocumentRequestDto request,
            @RequestPart("file") MultipartFile file,
            HttpServletRequest httpRequest) {
        log.debug("POST /documents title='{}' categoryId={}", request.title(), request.categoryId());
        UploadDocumentResponseDto response = documentCommandService.upload(
                request, file, auditContextResolver.resolve(httpRequest));
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    /**
     * DOC-04 / HU-10: carga hasta 5 documentos en un lote.
     *
     * <p>Si el request pasa las validaciones y la categoría es válida, la respuesta retorna HTTP 200.
     * En ese caso, cada archivo se procesa de forma independiente: si un archivo falla, los demás se
     * persisten normalmente y los errores individuales se reportan en {@code results[].errorMessage}.
     * Si el request no pasa validaciones o la categoría es inválida, se retorna el
     * {@code ApiErrorResponse} correspondiente.
     */
    @Operation(
            summary = "Cargar documentos (lote)",
            description = "Carga hasta 5 documentos simultáneamente con metadatos comunes. "
                    + "Si un archivo falla (tamaño, formato), los demás se persisten. "
                    + "Solo accesible para roles ADMIN y EDITOR.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Lote procesado. Revisar results[] para el estado individual de cada archivo.",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = BatchUploadDocumentResponseDto.class))),
            @ApiResponse(responseCode = "400", description = "Más de 5 archivos, lote vacío, títulos inválidos o campos comunes faltantes",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class))),
            @ApiResponse(responseCode = "401", description = "Token ausente o expirado",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class))),
            @ApiResponse(responseCode = "403", description = "Acceso denegado (rol READER)",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class))),
            @ApiResponse(responseCode = "404", description = "La categoría indicada no existe o está inactiva",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class))),
            @ApiResponse(responseCode = "413", description = "El tamaño total del lote supera el límite del servidor",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class))),
            @ApiResponse(responseCode = "500", description = "Error interno del servidor",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrorResponseDto.class)))
    })
    @PreAuthorize("hasAnyRole('ADMIN', 'EDITOR')")
    @PostMapping(value = "/batch", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<BatchUploadDocumentResponseDto> uploadBatch(
            @Valid @ModelAttribute BatchUploadDocumentRequestDto request,
            @RequestPart("files") MultipartFile[] files,
            HttpServletRequest httpRequest) {
        log.debug("POST /documents/batch totalFiles={} categoryId={}",
                files != null ? files.length : 0, request.categoryId());
        BatchUploadDocumentResponseDto response = documentBatchService.uploadBatch(
                request, files, auditContextResolver.resolve(httpRequest));
        return ResponseEntity.ok(response);
    }
}
