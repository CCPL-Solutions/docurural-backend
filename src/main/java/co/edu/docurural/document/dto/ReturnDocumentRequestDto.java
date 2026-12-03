package co.edu.docurural.document.dto;

import co.edu.docurural.document.dto.validation.ReturnObservations;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Request body obligatorio de {@code POST /api/documents/{id}/return} (HU-38).
 */
@Schema(description = "Solicitud de devolución de un documento con observaciones.")
public record ReturnDocumentRequestDto(

        @ReturnObservations
        @Schema(description = "Observaciones obligatorias para el autor: mínimo 10 y máximo 1000 caracteres, "
                + "sin contar espacios al inicio y al final.",
                requiredMode = Schema.RequiredMode.REQUIRED,
                example = "Falta la firma del rector en la página 2 y la fecha del acta no coincide.")
        String comment) {
}
