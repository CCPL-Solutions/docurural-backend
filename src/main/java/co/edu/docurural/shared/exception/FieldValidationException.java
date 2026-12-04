package co.edu.docurural.shared.exception;

/**
 * Se lanza cuando un campo del request incumple una regla que no puede expresarse con Bean
 * Validation porque depende del estado del recurso (p. ej. el motivo del cambio, obligatorio solo
 * si el documento está aprobado, HU-40).
 *
 * <p>El {@code GlobalExceptionHandler} la traduce a 400 con el mismo formato que los errores de
 * validación: {@code fieldErrors} con el campo y su mensaje, para que el cliente pueda mostrarlo
 * bajo el control correspondiente.
 */
public class FieldValidationException extends RuntimeException {

    private final String field;

    public FieldValidationException(String field, String message) {
        super(message);
        if (field == null || field.isBlank()) {
            throw new IllegalArgumentException("field no puede ser vacío");
        }
        this.field = field;
    }

    public String getField() {
        return field;
    }
}
