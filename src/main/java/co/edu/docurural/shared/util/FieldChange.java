package co.edu.docurural.shared.util;

/**
 * Cambio de un campo detectado por {@link FieldUpdater}: nombre, valor anterior y valor nuevo (HU-40).
 */
public record FieldChange(String field, Object previous, Object current) {

    /** Formato legible para la bitácora: {@code campo: anterior → nuevo}. */
    public String describe() {
        return field + ": " + previous + " → " + current;
    }
}
