package com.kshitiz.taskforge.auth.application;

import com.kshitiz.taskforge.auth.config.SecurityProperties;
import com.kshitiz.taskforge.auth.config.SecurityProperties.BootstrapAdmin;
import com.kshitiz.taskforge.common.exception.DuplicateResourceException;
import com.kshitiz.taskforge.common.security.Role;
import com.kshitiz.taskforge.user.application.UserService;
import com.kshitiz.taskforge.user.application.dto.CreateUserCommand;
import com.kshitiz.taskforge.user.domain.port.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link AdminBootstrap}: the first admin is created once, only when
 * configured, and a restart never creates a duplicate.
 */
@ExtendWith(MockitoExtension.class)
class AdminBootstrapTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private UserService userService;

    /** Builds the bootstrap with the given admin settings (other security settings are not used). */
    private AdminBootstrap bootstrap(BootstrapAdmin admin) {
        return new AdminBootstrap(new SecurityProperties(null, null, null, admin), userRepository, userService);
    }

    @Test
    void createsTheConfiguredAdminWhenNoneExists() {
        when(userRepository.countByRole(Role.ADMIN)).thenReturn(0L);

        bootstrap(new BootstrapAdmin("admin@test.dev", "admin12345", "Admin")).run(null);

        verify(userService).createUser(new CreateUserCommand("Admin", "admin@test.dev", "admin12345", Role.ADMIN));
    }

    @Test
    void doesNothingWhenAnAdminAlreadyExists() {
        when(userRepository.countByRole(Role.ADMIN)).thenReturn(1L);

        bootstrap(new BootstrapAdmin("admin@test.dev", "admin12345", "Admin")).run(null);

        verifyNoInteractions(userService);
    }

    @Test
    void doesNothingWhenNotConfigured() {
        bootstrap(new BootstrapAdmin("admin@test.dev", " ", "Admin")).run(null);
        bootstrap(null).run(null);

        verifyNoInteractions(userRepository, userService);
    }

    @Test
    void emailTakenByANonAdminIsLoggedNotFatal() {
        when(userRepository.countByRole(Role.ADMIN)).thenReturn(0L);
        when(userService.createUser(any())).thenThrow(new DuplicateResourceException("taken"));

        assertThatCode(() -> bootstrap(new BootstrapAdmin("admin@test.dev", "admin12345", "Admin")).run(null))
                .doesNotThrowAnyException();
    }
}
