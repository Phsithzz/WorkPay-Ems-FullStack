package net.javaguides.ems.security;

import net.javaguides.ems.controllers.AuthController;
import net.javaguides.ems.controllers.WalletController;
import net.javaguides.ems.services.AuthService;
import net.javaguides.ems.services.WalletService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.User;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The money APIs must not be reachable without a valid access token; only the
 * login / registration flow is public.
 */
@WebMvcTest(controllers = {WalletController.class, AuthController.class})
@Import(SecurityConfig.class)
class ApiSecurityTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private WalletService walletService;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private JwtTokenProvider tokenProvider;

    @MockitoBean
    private CustomUserDetailsService userDetailsService;

    @Test
    void walletsRequireLogin() throws Exception {
        mvc.perform(get("/api/wallets")).andExpect(status().isUnauthorized());
    }

    @Test
    void transferRequiresLogin() throws Exception {
        mvc.perform(post("/api/wallets/transfer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fromWalletId\":1,\"toWalletId\":2,\"amount\":100}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void invalidTokenIsRejected() throws Exception {
        when(tokenProvider.validateToken("forged")).thenReturn(false);
        mvc.perform(get("/api/wallets").header("Authorization", "Bearer forged"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void validTokenIsAccepted() throws Exception {
        when(tokenProvider.validateToken("good")).thenReturn(true);
        when(tokenProvider.getUsername("good")).thenReturn("admin@workpay.io");
        when(userDetailsService.loadUserByUsername("admin@workpay.io")).thenReturn(
                User.withUsername("admin@workpay.io").password("unused").authorities("ROLE_ADMIN").build());
        when(walletService.getAllWallets()).thenReturn(List.of());

        mvc.perform(get("/api/wallets").header("Authorization", "Bearer good"))
                .andExpect(status().isOk());
    }

    @Test
    void loginStaysPublic() throws Exception {
        int code = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"someone@workpay.io\",\"password\":\"secret\"}"))
                .andReturn().getResponse().getStatus();
        assertThat(code).isNotIn(401, 403);
    }
}
