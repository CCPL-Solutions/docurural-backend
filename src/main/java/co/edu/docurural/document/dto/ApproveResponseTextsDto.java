package co.edu.docurural.document.dto;

import jakarta.annotation.Nullable;

/**
 * Textos ya resueltos que completan la respuesta de la aprobación (HU-37). Agrupa los mensajes para
 * que el mapper no supere los tres parámetros.
 *
 * @param fileHashNote "Sin hash disponible" si el documento no tiene huella; {@code null} si la tiene
 * @param message      mensaje de confirmación
 */
public record ApproveResponseTextsDto(@Nullable String fileHashNote, String message) {
}
