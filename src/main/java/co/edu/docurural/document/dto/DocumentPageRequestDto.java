package co.edu.docurural.document.dto;

/**
 * Paginación y orden solicitados para el listado de documentos (HU-15).
 */
public record DocumentPageRequestDto(
        Integer page,
        Integer size,
        String sortBy,
        String sortDir
) {
}
