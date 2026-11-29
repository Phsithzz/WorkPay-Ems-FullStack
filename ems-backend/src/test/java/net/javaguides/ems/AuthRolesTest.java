package net.javaguides.ems;

import net.javaguides.ems.dto.AuthResponseDto;
import net.javaguides.ems.dto.RegisterRequestDto;
import net.javaguides.ems.entity.RefreshToken;
import net.javaguides.ems.entity.User;
import net.javaguides.ems.repository.UserRepository;
import net.javaguides.ems.security.JwtTokenProvider;
import net.javaguides.ems.services.EmailService;
import net.javaguides.ems.services.OtpService;
import net.javaguides.ems.services.RefreshTokenService;
import net.javaguides.ems.services.impl.AuthServiceImpl;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Nobody can make themselves an admin, and demo sign-in only exists when switched on. */
class AuthRolesTest {

    private final UserRepository users = mock(UserRepository.class);
    private final PasswordEncoder encoder = mock(PasswordEncoder.class);
    private final JwtTokenProvider jwt = mock(JwtTokenProvider.class);
    private final RefreshTokenService refreshTokens = mock(RefreshTokenService.class);

    private AuthServiceImpl service(boolean demoEnabled) {
        return new AuthServiceImpl(users, encoder, mock(OtpService.class), mock(EmailService.class),
                jwt, refreshTokens, demoEnabled);
    }

    @Test
    void registrationAlwaysCreatesAnEmployee() {
        when(users.existsByEmail(anyString())).thenReturn(false);
        when(encoder.encode(anyString())).thenReturn("hash");
        RegisterRequestDto dto = new RegisterRequestDto();
        dto.setName("Mallory");
        dto.setEmail("mallory@example.com");
        dto.setPassword("pw-123456");
        dto.setRole("ROLE_ADMIN");

        service(false).register(dto);

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(users).save(saved.capture());
        assertThat(saved.getValue().getRole()).isEqualTo("ROLE_EMPLOYEE");
    }

    @Test
    void demoLoginSignsInTheSeededDemoAccountForThatRole() {
        User finance = new User();
        finance.setEmail("demo-finance@workpay.io");
        finance.setName("Demo Finance");
        finance.setRole("ROLE_FINANCE");
        when(users.findByEmail("demo-finance@workpay.io")).thenReturn(Optional.of(finance));
        when(jwt.generateToken("demo-finance@workpay.io", "Demo Finance", "ROLE_FINANCE")).thenReturn("access");
        RefreshToken refresh = new RefreshToken();
        refresh.setToken("refresh");
        when(refreshTokens.createRefreshToken(finance)).thenReturn(refresh);

        AuthResponseDto response = service(true).demoLogin("finance");

        assertThat(response.getAccessToken()).isEqualTo("access");
        assertThat(response.getRole()).isEqualTo("ROLE_FINANCE");
        assertThat(response.getRefreshToken()).isEqualTo("refresh");
    }

    @Test
    void demoLoginIsRefusedWhenDisabled() {
        assertThatThrownBy(() -> service(false).demoLogin("ADMIN")).isInstanceOf(IllegalStateException.class);
        verify(users, never()).findByEmail(any());
    }

    @Test
    void demoLoginRejectsUnknownRoles() {
        assertThatThrownBy(() -> service(true).demoLogin("SUPERUSER")).isInstanceOf(IllegalArgumentException.class);
    }
}
