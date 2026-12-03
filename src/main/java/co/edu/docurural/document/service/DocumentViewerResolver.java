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
     * Devuelve el visor actual. El permiso de aprobar se consulta en la base en cada llamada para
     * ADMIN y EDITOR, y no se toma del JWT, para que retirarlo surta efecto de inmediato (HU-32). Un
     * ADMIN sin la casilla no puede aprobar (HU-37). Un READER nunca es aprobador y no se consulta.
     *
     * @throws IllegalStateException si no hay un usuario autenticado
     */
    public DocumentViewer current() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof CustomUserPrincipal principal)) {
            throw new IllegalStateException("No hay un usuario autenticado");
        }
        boolean activeApprover = principal.getRole() != UserRole.READER
                && userService.isActiveApprover(principal.getId());
        return new DocumentViewer(principal.getId(), principal.getRole(), activeApprover);
    }
}
