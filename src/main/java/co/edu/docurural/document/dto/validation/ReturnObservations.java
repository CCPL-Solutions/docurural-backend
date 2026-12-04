package co.edu.docurural.document.dto.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Observaciones obligatorias de una devolución (HU-38): entre {@link #min()} y {@link #max()}
 * caracteres, medidos sin espacios al inicio y al final.
 *
 * <p>Reporta una única violación con el mensaje que corresponde (ausentes, demasiado cortas o
 * demasiado largas), para que el cliente reciba siempre el texto exacto de la HU. {@code min} y
 * {@code max} quedan disponibles para interpolar en los mensajes.
 */
@Target({ElementType.FIELD, ElementType.RECORD_COMPONENT, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = ReturnObservationsValidator.class)
public @interface ReturnObservations {

    String message() default "{validation.document.return.comment.required}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    /** Longitud mínima, sin espacios externos. */
    int min() default 10;

    /** Longitud máxima, sin espacios externos. */
    int max() default 1000;
}
