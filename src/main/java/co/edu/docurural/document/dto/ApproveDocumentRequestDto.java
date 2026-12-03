package co.edu.docurural.document.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.annotation.Nullable;
import jakarta.validation.constraints.Size;

/**
 * Request body opcional de {@code POST /api/documents/{id}/approve} (HU-37).
 */
@Schema(description = "Solicitud de aprobación de un documento.")
public record ApproveDocumentRequestDto(

        @Nullable
        @Size(max = 1000, message = "{validation.document.approve.comment.size}")
        @Schema(description = "Comentario opcional del aprobador (máx. 1000 caracteres). Vacío o en blanco se guarda como ausente.",
                nullable = true, example = "Revisado contra el acta física. Conforme.")
        String comment) {
}
