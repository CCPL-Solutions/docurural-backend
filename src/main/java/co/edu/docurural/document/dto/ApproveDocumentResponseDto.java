package co.edu.docurural.document.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

@Schema(description = "Resultado de la aprobación de un documento (visto bueno digital).")
public record ApproveDocumentResponseDto(
        @Schema(description = "Identificador único del documento.", example = "48")
        Long id,
        @Schema(description = "Estado del documento en el flujo de aprobación tras aprobarlo.", example = "APPROVED")
        String workflowStatus,
        @Schema(description = "Ciclo de revisión en el que se aprobó.", example = "1")
        int cycleNumber,
        @Schema(description = "Id del usuario que dio el visto bueno.", example = "7")
        Long approvedBy,
        @Schema(description = "Fecha y hora de la aprobación.", example = "2026-12-02T09:40:12")
        LocalDateTime approvedAt,
        @Schema(description = "Comentario del aprobador.", nullable = true,
                example = "Revisado contra el acta física. Conforme.")
        String comment,
        @Schema(description = "Huella SHA-256 del archivo vigente al aprobar; null si el documento no tiene huella.",
                nullable = true, example = "9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08")
        String fileHash,
        @Schema(description = "\"Sin hash disponible\" cuando fileHash es null; null en otro caso.",
                nullable = true, example = "Sin hash disponible")
        String fileHashNote,
        @Schema(description = "Mensaje de confirmación.", example = "Documento aprobado")
        String message) {
}
