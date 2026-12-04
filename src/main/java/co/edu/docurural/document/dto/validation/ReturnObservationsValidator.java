package co.edu.docurural.document.dto.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

/**
 * Validador asociado a {@link ReturnObservations}. Mide el texto sin espacios externos y emite como
 * máximo una violación, en este orden: ausentes o en blanco, menos de {@code min}, más de {@code max}.
 */
public class ReturnObservationsValidator implements ConstraintValidator<ReturnObservations, String> {

    private static final String REQUIRED = "{validation.document.return.comment.required}";
    private static final String TOO_SHORT = "{validation.document.return.comment.min}";
    private static final String TOO_LONG = "{validation.document.return.comment.max}";

    private int min;
    private int max;

    @Override
    public void initialize(ReturnObservations annotation) {
        this.min = annotation.min();
        this.max = annotation.max();
    }

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        String trimmed = value == null ? "" : value.strip();
        if (trimmed.isEmpty()) {
            return reject(context, REQUIRED);
        }
        if (trimmed.length() < min) {
            return reject(context, TOO_SHORT);
        }
        if (trimmed.length() > max) {
            return reject(context, TOO_LONG);
        }
        return true;
    }

    private static boolean reject(ConstraintValidatorContext context, String messageTemplate) {
        context.disableDefaultConstraintViolation();
        context.buildConstraintViolationWithTemplate(messageTemplate).addConstraintViolation();
        return false;
    }
}
