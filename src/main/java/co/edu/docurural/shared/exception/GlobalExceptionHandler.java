package co.edu.docurural.shared.exception;

import co.edu.docurural.shared.dto.ApiErrorResponseDto;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.MessageSource;
import org.springframework.context.NoSuchMessageException;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Manejador centralizado de excepciones para toda la capa web.
 *
 * <p>Traduce cualquier {@link Throwable} propagado desde controllers/services/filtros
 * a la estructura estándar {@link ApiErrorResponseDto} definida en
 * {@code docs/api-rest-sprint1.md} sección 1.2:
 *
 * <pre>
 * {
 *   "timestamp": "2026-04-17T10:30:00",
 *   "status": 400,
 *   "error": "Bad Request",
 *   "message": "Descripción legible del error",
 *   "fieldErrors": { "campo": "mensaje" }   // solo en validación
 * }
 * </pre>
 *
 * <p>Principios aplicados:
 * <ul>
 *   <li>Los mensajes siempre están en español y coinciden literalmente con los
 *       textos del contrato de API.</li>
 *   <li>Los errores 4xx se logean como {@code warn}/{@code debug}; los 5xx como
 *       {@code error} con stack trace completo.</li>
 *   <li>El mensaje del 500 nunca expone detalles internos: solo
 *       "Error inesperado del servidor". El detalle real vive en los logs.</li>
 *   <li>{@code AuthenticationException} y {@code AccessDeniedException} lanzadas
 *       por {@code @PreAuthorize} dentro de un controller llegan aquí; las
 *       producidas antes de entrar al controller (filtros JWT) las atienden el
 *       {@code AuthenticationEntryPoint} y el {@code AccessDeniedHandler}
 *       declarados en {@code SecurityConfig}, que emiten el mismo formato JSON.</li>
 * </ul>
 */
@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler {

    private final MessageSource messageSource;

    public GlobalExceptionHandler(MessageSource messageSource) {
        this.messageSource = messageSource;
    }

    /**
     * {@link MethodArgumentNotValidException} es lanzada por {@code @Valid} en request bodies.
     * Se traduce a 400 con el mapa {@code fieldErrors} extraído del {@link org.springframework.validation.BindingResult}.
     * Si hay errores globales (p.ej. {@code @PasswordsMatch} a nivel de clase) se agregan
     * con la clave {@code _global} o el nombre del campo objetivo del {@code ObjectError}.
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiErrorResponseDto> handleValidation(
            MethodArgumentNotValidException ex, HttpServletRequest request) {

        Map<String, String> fieldErrors = new LinkedHashMap<>();
        for (FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
            // Preservar el primer mensaje por campo si hay varias violaciones.
            fieldErrors.putIfAbsent(fieldError.getField(), fieldError.getDefaultMessage());
        }
        ex.getBindingResult().getGlobalErrors().forEach(globalError -> {
            String key = globalError.getObjectName() == null ? "_global" : globalError.getObjectName();
            fieldErrors.putIfAbsent(key, globalError.getDefaultMessage());
        });

        log.warn("Validación fallida en {} {}: {}",
                request.getMethod(), request.getRequestURI(), fieldErrors);

        ApiErrorResponseDto body = ApiErrorResponseDto.ofValidation(
                HttpStatus.BAD_REQUEST.value(),
                HttpStatus.BAD_REQUEST.getReasonPhrase(),
                resolve("error.validation"),
                fieldErrors);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body);
    }

    /**
     * {@link HttpMessageNotReadableException} cubre cuerpos JSON mal formados y
     * valores inválidos de enum que Jackson rechaza antes de llegar a Bean Validation
     * (p. ej. {@code {"status":"FOO"}} en {@code PATCH /users/{id}/status}).
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiErrorResponseDto> handleHttpMessageNotReadable(
            HttpMessageNotReadableException ex, HttpServletRequest request) {
        log.warn("Cuerpo de petición inválido en {} {}: {}",
                request.getMethod(), request.getRequestURI(), ex.getMostSpecificCause().getMessage());
        return buildResponse(HttpStatus.BAD_REQUEST, resolve("error.bad-request-body"));
    }

    /**
     * Archivo multipart supera el límite configurado en {@code spring.servlet.multipart.max-file-size} -> 413.
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiErrorResponseDto> handleMaxUploadSize(
            MaxUploadSizeExceededException ex, HttpServletRequest request) {
        log.warn("Archivo demasiado grande en {} {}: {}", request.getMethod(), request.getRequestURI(), ex.getMessage());
        return buildResponse(HttpStatus.PAYLOAD_TOO_LARGE, resolve("document.file.too-large"));
    }

    /**
     * Part {@code file} ausente en un request multipart (p. ej. {@code POST /documents}
     * sin el part {@code file}) -> 400 con el mensaje de campo requerido.
     */
    @ExceptionHandler(MissingServletRequestPartException.class)
    public ResponseEntity<ApiErrorResponseDto> handleMissingRequestPart(
            MissingServletRequestPartException ex, HttpServletRequest request) {
        log.warn("Part faltante en {} {}: {}", request.getMethod(), request.getRequestURI(), ex.getMessage());
        Map<String, String> fieldErrors = Map.of(ex.getRequestPartName(),
                resolve("validation.document.file.required"));
        ApiErrorResponseDto body = ApiErrorResponseDto.ofValidation(
                HttpStatus.BAD_REQUEST.value(),
                HttpStatus.BAD_REQUEST.getReasonPhrase(),
                resolve("error.validation"),
                fieldErrors);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body);
    }

    /**
     * Errores de binding en {@code @ModelAttribute} (p. ej. tipo de dato inválido en
     * los campos de texto del request multipart) -> 400 con mapa {@code fieldErrors}.
     * {@link MethodArgumentNotValidException} extiende {@link org.springframework.validation.BindException}
     * pero tiene su propio handler más específico; este captura el resto de subtipos.
     */
    @ExceptionHandler(org.springframework.validation.BindException.class)
    public ResponseEntity<ApiErrorResponseDto> handleBindException(
            org.springframework.validation.BindException ex, HttpServletRequest request) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        for (FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
            fieldErrors.putIfAbsent(fieldError.getField(), fieldError.getDefaultMessage());
        }
        ex.getBindingResult().getGlobalErrors().forEach(globalError -> {
            String key = globalError.getObjectName() == null ? "_global" : globalError.getObjectName();
            fieldErrors.putIfAbsent(key, globalError.getDefaultMessage());
        });
        log.warn("Binding fallido en {} {}: {}", request.getMethod(), request.getRequestURI(), fieldErrors);
        ApiErrorResponseDto body = ApiErrorResponseDto.ofValidation(
                HttpStatus.BAD_REQUEST.value(),
                HttpStatus.BAD_REQUEST.getReasonPhrase(),
                resolve("error.validation"),
                fieldErrors);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body);
    }

    /**
     * Regla de un campo que depende del estado del recurso (HU-40) -> 400 con {@code fieldErrors},
     * igual que la validación de Bean Validation.
     */
    @ExceptionHandler(FieldValidationException.class)
    public ResponseEntity<ApiErrorResponseDto> handleFieldValidation(
            FieldValidationException ex, HttpServletRequest request) {
        log.warn("Validación de campo fallida en {} {}: {}={}",
                request.getMethod(), request.getRequestURI(), ex.getField(), ex.getMessage());
        ApiErrorResponseDto body = ApiErrorResponseDto.ofValidation(
                HttpStatus.BAD_REQUEST.value(),
                HttpStatus.BAD_REQUEST.getReasonPhrase(),
                resolve("error.validation"),
                Map.of(ex.getField(), ex.getMessage()));
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body);
    }

    /**
     * Recursos no encontrados por id (p. ej. usuario inexistente).
     */
    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ApiErrorResponseDto> handleNotFound(
            ResourceNotFoundException ex, HttpServletRequest request) {
        log.warn("Recurso no encontrado en {} {}: {}",
                request.getMethod(), request.getRequestURI(), ex.getMessage());
        return buildResponse(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    /**
     * Conflictos de unicidad (p. ej. email ya registrado al crear o editar un usuario).
     */
    @ExceptionHandler(ConflictException.class)
    public ResponseEntity<ApiErrorResponseDto> handleConflict(
            ConflictException ex, HttpServletRequest request) {
        log.warn("Conflicto en {} {}: {}",
                request.getMethod(), request.getRequestURI(), ex.getMessage());
        return buildResponse(HttpStatus.CONFLICT, ex.getMessage());
    }

    /**
     * Violación de regla de negocio. El mapeo HTTP vive en {@link BusinessErrorCode}.
     */
    @ExceptionHandler(BusinessRuleException.class)
    public ResponseEntity<ApiErrorResponseDto> handleBusinessRule(
            BusinessRuleException ex, HttpServletRequest request) {
        HttpStatus status = ex.getCode() != null
                ? ex.getCode().httpStatus()
                : HttpStatus.BAD_REQUEST;
        log.warn("Regla de negocio violada en {} {} [{}]: {}",
                request.getMethod(), request.getRequestURI(), status.value(), ex.getMessage());
        return buildResponse(status, ex.getMessage());
    }

    /**
     * Credenciales inválidas (email inexistente o contraseña incorrecta) -> 401
     * con el mensaje exacto del contrato AUTH-01.
     */
    @ExceptionHandler(BadCredentialsException.class)
    public ResponseEntity<ApiErrorResponseDto> handleBadCredentials(
            BadCredentialsException ex, HttpServletRequest request) {
        log.warn("Credenciales inválidas en {} {}", request.getMethod(), request.getRequestURI());
        return buildResponse(HttpStatus.UNAUTHORIZED, resolve("auth.login.invalid-credentials"));
    }

    /**
     * Cuenta desactivada (status = INACTIVE) -> 403 con el mensaje exacto del contrato AUTH-01.
     */
    @ExceptionHandler(DisabledException.class)
    public ResponseEntity<ApiErrorResponseDto> handleDisabled(
            DisabledException ex, HttpServletRequest request) {
        log.warn("Intento de login con cuenta desactivada en {} {}",
                request.getMethod(), request.getRequestURI());
        return buildResponse(HttpStatus.FORBIDDEN, resolve("auth.login.account-disabled"));
    }

    /**
     * Sin permisos suficientes (rechazo de {@code @PreAuthorize}) -> 403.
     */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiErrorResponseDto> handleAccessDenied(
            AccessDeniedException ex, HttpServletRequest request) {
        log.warn("Acceso denegado en {} {}: {}",
                request.getMethod(), request.getRequestURI(), ex.getMessage());
        return buildResponse(HttpStatus.FORBIDDEN, resolve("auth.access-denied"));
    }

    /**
     * Fallback para cualquier otra {@link AuthenticationException} que escape
     * del {@code AuthenticationEntryPoint} (poco probable, pero se cubre para
     * no caer al handler genérico 500 y preservar el mensaje estándar de
     * sesión expirada).
     */
    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ApiErrorResponseDto> handleAuthentication(
            AuthenticationException ex, HttpServletRequest request) {
        log.warn("Excepción de autenticación en {} {}: {}",
                request.getMethod(), request.getRequestURI(), ex.getMessage());
        return buildResponse(HttpStatus.UNAUTHORIZED, resolve("auth.session.expired"));
    }

    /**
     * Fallo de infraestructura al escribir un archivo en disco -> 500 con mensaje contractual.
     */
    @ExceptionHandler(FileStorageException.class)
    public ResponseEntity<ApiErrorResponseDto> handleFileStorage(
            FileStorageException ex, HttpServletRequest request) {
        log.error("Fallo de almacenamiento en {} {}: {}",
                request.getMethod(), request.getRequestURI(), ex.getMessage(), ex);
        return buildResponse(HttpStatus.INTERNAL_SERVER_ERROR, ex.getMessage());
    }

    /**
     * Fallback de último recurso. Cualquier otra excepción es un bug: se logea
     * con stack trace completo pero al cliente solo se le devuelve el mensaje
     * genérico para no filtrar detalles internos.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponseDto> handleGeneric(
            Exception ex, HttpServletRequest request) {
        log.error("Error inesperado en {} {}: {}",
                request.getMethod(), request.getRequestURI(), ex.getMessage(), ex);
        return buildResponse(HttpStatus.INTERNAL_SERVER_ERROR, resolveInternalError());
    }

    private ResponseEntity<ApiErrorResponseDto> buildResponse(HttpStatus status, String message) {
        ApiErrorResponseDto body = ApiErrorResponseDto.of(
                status.value(),
                status.getReasonPhrase(),
                message);
        return ResponseEntity.status(status).body(body);
    }

    private String resolve(String key, Object... args) {
        return messageSource.getMessage(key, args, LocaleContextHolder.getLocale());
    }

    /**
     * Resuelve el mensaje del 500 con un fallback de último recurso si la clave
     * {@code error.internal-server} no existiera en {@code messages.properties}.
     * Es la única cadena que sobrevive como literal en el código.
     */
    private String resolveInternalError() {
        try {
            return resolve("error.internal-server");
        } catch (NoSuchMessageException ex) {
            return "Error inesperado del servidor";
        }
    }
}
