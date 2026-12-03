package co.edu.docurural.document.service;

import co.edu.docurural.shared.security.CustomUserPrincipal;
import co.edu.docurural.user.enums.UserRole;
import co.edu.docurural.user.service.UserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DocumentViewerResolverTest {

    private static final Long USER_ID = 10L;

    @Mock
    UserService userService;

    @InjectMocks
    DocumentViewerResolver resolver;

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    private void authenticateAs(UserRole role) {
        CustomUserPrincipal principal = CustomUserPrincipal.fromJwtClaims(USER_ID, "user@docurural.edu.co", role);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
    }

    @Test
    void current_queriesApproverFlag_whenEditor() {
        authenticateAs(UserRole.EDITOR);
        when(userService.isActiveApprover(USER_ID)).thenReturn(true);

        DocumentViewer viewer = resolver.current();

        assertThat(viewer.userId()).isEqualTo(USER_ID);
        assertThat(viewer.role()).isEqualTo(UserRole.EDITOR);
        assertThat(viewer.activeApprover()).isTrue();
    }

    @Test
    void current_queriesApproverPermission_whenAdmin() {
        authenticateAs(UserRole.ADMIN);
        when(userService.isActiveApprover(USER_ID)).thenReturn(true);

        DocumentViewer viewer = resolver.current();

        assertThat(viewer.isAdmin()).isTrue();
        assertThat(viewer.activeApprover()).isTrue();
        verify(userService).isActiveApprover(USER_ID);
    }

    @Test
    void current_returnsAdminWithoutApproval_whenAdminLacksPermission() {
        authenticateAs(UserRole.ADMIN);
        when(userService.isActiveApprover(USER_ID)).thenReturn(false);

        DocumentViewer viewer = resolver.current();

        assertThat(viewer.isAdmin()).isTrue();
        assertThat(viewer.activeApprover()).isFalse();
    }

    @Test
    void current_doesNotQueryUserService_whenReader() {
        authenticateAs(UserRole.READER);

        DocumentViewer viewer = resolver.current();

        assertThat(viewer.activeApprover()).isFalse();
        verify(userService, never()).isActiveApprover(USER_ID);
    }

    @Test
    void current_reflectsRevokedPermission_onNextCall() {
        authenticateAs(UserRole.EDITOR);
        when(userService.isActiveApprover(USER_ID)).thenReturn(true, false);

        assertThat(resolver.current().activeApprover()).isTrue();
        assertThat(resolver.current().activeApprover()).isFalse();
    }

    @Test
    void current_throwsIllegalState_whenNoAuthentication() {
        assertThatThrownBy(() -> resolver.current())
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void current_throwsIllegalState_whenPrincipalIsNotCustomUserPrincipal() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("anonymous", null));

        assertThatThrownBy(() -> resolver.current())
                .isInstanceOf(IllegalStateException.class);
    }
}
