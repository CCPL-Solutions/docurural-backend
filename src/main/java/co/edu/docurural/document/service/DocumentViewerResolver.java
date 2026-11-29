package co.edu.docurural.document.service;

import co.edu.docurural.shared.security.CustomUserPrincipal;
import co.edu.docurural.user.enums.UserRole;
import co.edu.docurural.user.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * Arma el {@link DocumentViewer} del usuario autenticado en cada solicitud (HU-42).
 */
@Component
@RequiredArgsConstructor
public class DocumentViewerResolver {

    private final UserService userService;

    /**
     * Devuelve el visor actual. El permiso de aprobar se consulta en la base en cada llamada y no se
     * toma del JWT, para que retirarlo surta efecto de inmediato (HU-32). Solo un EDITOR necesita la
     * consulta: el ADMIN ve todo y un READER nunca puede ser aprobador.
     *
     * @throws IllegalStateException si no hay un usuario autenticado
     */
    public DocumentViewer current() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof CustomUserPrincipal principal)) {
            throw new IllegalStateException("No hay un usuario autenticado");
        }
        boolean activeApprover = principal.getRole() == UserRole.EDITOR
                && userService.isActiveApprover(principal.getId());
        return new DocumentViewer(principal.getId(), principal.getRole(), activeApprover);
    }
}
