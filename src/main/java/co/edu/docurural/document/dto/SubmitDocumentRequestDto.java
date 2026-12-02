package co.edu.docurural.document.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.annotation.Nullable;
import jakarta.validation.constraints.Size;

/**
 * Request body opcional de {@code POST /api/documents/{id}/submit} (HU-35).
 */
@Schema(description = "Solicitud de envío de un documento a revisión.")
public record SubmitDocumentRequestDto(

        @Nullable
        @Size(max = 500, message = "{validation.document.submit.note.size}")
        @Schema(description = "Nota opcional para el revisor (máx. 500 caracteres). Vacía o en blanco se guarda como ausente.",
                nullable = true, example = "Revisar la lista de asistentes de la página 2.")
        String note) {
}
