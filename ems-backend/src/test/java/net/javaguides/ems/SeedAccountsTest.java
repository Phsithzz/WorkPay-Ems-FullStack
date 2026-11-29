package net.javaguides.ems;

import net.javaguides.ems.entity.User;
import net.javaguides.ems.repository.CorporateCardRepository;
import net.javaguides.ems.repository.EmployeeRepository;
import net.javaguides.ems.repository.UserRepository;
import net.javaguides.ems.repository.WalletRepository;
import net.javaguides.ems.security.DataInitializer;
import net.javaguides.ems.services.LedgerService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The admin password is never a value written in the code, and an existing
 * admin is never reset on startup (it used to be set to "admin123" every boot).
 */
class SeedAccountsTest {

    private final UserRepository users = mock(UserRepository.class);
    private final PasswordEncoder encoder = mock(PasswordEncoder.class);

    private DataInitializer initializer(String adminPassword, boolean demoEnabled) {
        when(users.findByEmail(anyString())).thenReturn(Optional.empty());
        when(users.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        when(encoder.encode(anyString())).thenAnswer(inv -> "hash:" + inv.getArgument(0));
        return new DataInitializer(users, mock(EmployeeRepository.class), mock(WalletRepository.class),
                mock(CorporateCardRepository.class), mock(LedgerService.class), encoder, adminPassword, demoEnabled);
    }

    private List<User> savedUsers() {
        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(users, atLeastOnce()).save(captor.capture());
        return captor.getAllValues();
    }

    @Test
    void existingAdminIsLeftAlone() {
        DataInitializer seed = initializer("", false);
        User admin = new User();
        admin.setEmail("admin@workpay.io");
        admin.setPassword("hash:previous");
        when(users.findByEmail("admin@workpay.io")).thenReturn(Optional.of(admin));

        seed.seedUsers();

        assertThat(admin.getPassword()).isEqualTo("hash:previous");
        verify(encoder, never()).encode("admin123");
    }

    @Test
    void newAdminUsesTheConfiguredPassword() {
        initializer("from-env-secret", false).seedUsers();
        User admin = savedUsers().stream().filter(u -> "admin@workpay.io".equals(u.getEmail())).findFirst().orElseThrow();
        assertThat(admin.getPassword()).isEqualTo("hash:from-env-secret");
        assertThat(admin.getRole()).isEqualTo("ROLE_ADMIN");
    }

    @Test
    void withoutAConfiguredPasswordTheAdminGetsARandomOne() {
        initializer("", false).seedUsers();
        User admin = savedUsers().stream().filter(u -> "admin@workpay.io".equals(u.getEmail())).findFirst().orElseThrow();
        assertThat(admin.getPassword()).isNotEqualTo("hash:admin123").startsWith("hash:").hasSizeGreaterThan(30);
    }

    @Test
    void demoAccountsExistForEveryRoleWhenDemoIsOn() {
        initializer("x", true).seedUsers();
        assertThat(savedUsers()).extracting(User::getRole)
                .contains("ROLE_ADMIN", "ROLE_FINANCE", "ROLE_EMPLOYEE");
        assertThat(savedUsers()).extracting(User::getEmail)
                .contains("demo-admin@workpay.io", "demo-finance@workpay.io", "demo-employee@workpay.io");
    }

    @Test
    void noDemoAccountsWhenDemoIsOff() {
        initializer("x", false).seedUsers();
        assertThat(savedUsers()).extracting(User::getEmail).noneMatch(e -> e.startsWith("demo-"));
    }
}
