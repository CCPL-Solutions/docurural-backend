package co.edu.docurural.document.dto.validation;

import co.edu.docurural.document.dto.ReturnDocumentRequestDto;
import co.edu.docurural.support.TestFixtures;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ReturnObservationsValidatorTest {

    private static final String REQUIRED = "{validation.document.return.comment.required}";
    private static final String TOO_SHORT = "{validation.document.return.comment.min}";
    private static final String TOO_LONG = "{validation.document.return.comment.max}";

    private static ValidatorFactory validatorFactory;
    private static Validator validator;

    @BeforeAll
    static void setUpValidator() {
        validatorFactory = Validation.buildDefaultValidatorFactory();
        validator = validatorFactory.getValidator();
    }

    @AfterAll
    static void closeValidator() {
        validatorFactory.close();
    }

    private static Set<ConstraintViolation<ReturnDocumentRequestDto>> validate(String comment) {
        return validator.validate(TestFixtures.returnDocumentRequest(comment));
    }

    private static void assertSingleViolation(String comment, String expectedTemplate) {
        Set<ConstraintViolation<ReturnDocumentRequestDto>> violations = validate(comment);

        assertThat(violations).hasSize(1);
        ConstraintViolation<ReturnDocumentRequestDto> violation = violations.iterator().next();
        assertThat(violation.getMessageTemplate()).isEqualTo(expectedTemplate);
        assertThat(violation.getPropertyPath()).hasToString("comment");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"     ", "                    ", "\t\n  "})
    void validate_reportsRequired_whenCommentIsNullEmptyOrBlank(String comment) {
        assertSingleViolation(comment, REQUIRED);
    }

    @Test
    void validate_reportsMin_whenCommentHasNineChars() {
        assertSingleViolation("123456789", TOO_SHORT);
    }

    @Test
    void validate_reportsMin_whenTrimmedCommentIsShort() {
        assertSingleViolation("   corto      ", TOO_SHORT);
    }

    @Test
    void validate_passes_whenCommentHasTenChars() {
        assertThat(validate("1234567890")).isEmpty();
    }

    @Test
    void validate_passes_whenCommentHas1000Chars() {
        assertThat(validate("a".repeat(1000))).isEmpty();
    }

    @Test
    void validate_passes_whenSurroundingSpacesExceedMax() {
        assertThat(validate(" " + "a".repeat(1000) + " ")).isEmpty();
    }

    @Test
    void validate_reportsMax_whenCommentHas1001Chars() {
        assertSingleViolation("a".repeat(1001), TOO_LONG);
    }
}
