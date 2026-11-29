package net.javaguides.ems.security;

import net.javaguides.ems.controllers.AuthController;
import net.javaguides.ems.controllers.CorporateCardController;
import net.javaguides.ems.controllers.EmployeeController;
import net.javaguides.ems.controllers.LedgerController;
import net.javaguides.ems.controllers.WalletController;
import net.javaguides.ems.dto.AuthResponseDto;
import net.javaguides.ems.dto.PaymentResponseDto;
import net.javaguides.ems.services.AuthService;
import net.javaguides.ems.services.CorporateCardService;
import net.javaguides.ems.services.EmployeeService;
import net.javaguides.ems.services.LedgerService;
import net.javaguides.ems.services.WalletService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.User;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Who may do what. Staff (ADMIN, FINANCE) run payroll, cards and the ledger;
 * an EMPLOYEE only sees and moves money from wallets they own. Only the web
 * front end's own origin may call the API with credentials.
 */
@WebMvcTest(controllers = {WalletController.class, AuthController.class, EmployeeController.class,
        LedgerController.class, CorporateCardController.class})
@Import(SecurityConfig.class)
class RoleAccessTest {

    private static final String TRANSFER = "{\"sourceWalletId\":10,\"targetWalletId\":20,\"amount\":100,\"currency\":\"USDT\"}";

    @Autowired private MockMvc mvc;
    @MockitoBean private WalletService walletService;
    @MockitoBean private AuthService authService;
    @MockitoBean private EmployeeService employeeService;
    @MockitoBean private LedgerService ledgerService;
    @MockitoBean private CorporateCardService corporateCardService;
    @MockitoBean private JwtTokenProvider tokenProvider;
    @MockitoBean private CustomUserDetailsService userDetailsService;

    /** Signs a request in as `email` with `role`. */
    private MockHttpServletRequestBuilder as(String role, String email, MockHttpServletRequestBuilder request) {
        String token = "token-" + role;
        when(tokenProvider.validateToken(token)).thenReturn(true);
        when(tokenProvider.getUsername(token)).thenReturn(email);
        when(userDetailsService.loadUserByUsername(email)).thenReturn(
                User.withUsername(email).password("unused").authorities(role).build());
        return request.header("Authorization", "Bearer " + token);
    }

    @Test
    void employeeCannotReachStaffApis() throws Exception {
        mvc.perform(as("ROLE_EMPLOYEE", "e@workpay.io", get("/api/employees"))).andExpect(status().isForbidden());
        mvc.perform(as("ROLE_EMPLOYEE", "e@workpay.io", get("/api/ledger/journals"))).andExpect(status().isForbidden());
        mvc.perform(as("ROLE_EMPLOYEE", "e@workpay.io", get("/api/cards"))).andExpect(status().isForbidden());
    }

    @Test
    void staffCanReachStaffApis() throws Exception {
        when(employeeService.getAllEmployee()).thenReturn(List.of());
        mvc.perform(as("ROLE_ADMIN", "a@workpay.io", get("/api/employees"))).andExpect(status().isOk());
        mvc.perform(as("ROLE_FINANCE", "f@workpay.io", get("/api/ledger/journals"))).andExpect(status().isOk());
    }

    @Test
    void onlyAdminDeletesEmployees() throws Exception {
        mvc.perform(as("ROLE_FINANCE", "f@workpay.io", delete("/api/employees/1"))).andExpect(status().isForbidden());
        mvc.perform(as("ROLE_ADMIN", "a@workpay.io", delete("/api/employees/1"))).andExpect(status().isOk());
    }

    @Test
    void employeeSeesOnlyOwnWallets() throws Exception {
        when(walletService.getWalletsForUser("e@workpay.io")).thenReturn(List.of());
        mvc.perform(as("ROLE_EMPLOYEE", "e@workpay.io", get("/api/wallets"))).andExpect(status().isOk());
        verify(walletService).getWalletsForUser("e@workpay.io");
        verify(walletService, never()).getAllWallets();
    }

    @Test
    void employeeCannotOpenSomeoneElsesWallet() throws Exception {
        when(walletService.isOwnedBy(20L, "e@workpay.io")).thenReturn(false);
        mvc.perform(as("ROLE_EMPLOYEE", "e@workpay.io", get("/api/wallets/20"))).andExpect(status().isForbidden());
    }

    @Test
    void employeeCannotTransferFromSomeoneElsesWallet() throws Exception {
        when(walletService.isOwnedBy(10L, "e@workpay.io")).thenReturn(false);
        mvc.perform(as("ROLE_EMPLOYEE", "e@workpay.io", post("/api/wallets/transfer"))
                        .contentType(MediaType.APPLICATION_JSON).content(TRANSFER))
                .andExpect(status().isForbidden());
        verify(walletService, never()).transferFunds(any(), any());
    }

    @Test
    void employeeCanTransferFromOwnWallet() throws Exception {
        when(walletService.isOwnedBy(10L, "e@workpay.io")).thenReturn(true);
        when(walletService.transferFunds(any(), any())).thenReturn(new PaymentResponseDto());
        mvc.perform(as("ROLE_EMPLOYEE", "e@workpay.io", post("/api/wallets/transfer"))
                        .contentType(MediaType.APPLICATION_JSON).content(TRANSFER))
                .andExpect(status().isOk());
    }

    @Test
    void staffTransfersWithoutOwnership() throws Exception {
        when(walletService.transferFunds(any(), any())).thenReturn(new PaymentResponseDto());
        mvc.perform(as("ROLE_FINANCE", "f@workpay.io", post("/api/wallets/transfer"))
                        .contentType(MediaType.APPLICATION_JSON).content(TRANSFER))
                .andExpect(status().isOk());
        verify(walletService, never()).isOwnedBy(anyLong(), anyString());
    }

    @Test
    void unknownOriginGetsNoCorsGrant() throws Exception {
        mvc.perform(options("/api/auth/refresh-token")
                        .header("Origin", "https://evil.example")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    }

    @Test
    void frontendOriginIsAllowed() throws Exception {
        mvc.perform(options("/api/auth/refresh-token")
                        .header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"));
    }

    @Test
    void refreshTokenOnlyTravelsInTheHttpOnlyCookie() throws Exception {
        AuthResponseDto dto = AuthResponseDto.authenticated("access", 900L, "e@workpay.io", "E", "ROLE_EMPLOYEE", "ok");
        dto.setRefreshToken("refresh-secret");
        when(authService.verifyOtp(any())).thenReturn(dto);
        mvc.perform(post("/api/auth/verify-otp").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"e@workpay.io\",\"otpCode\":\"123456\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string("Set-Cookie", org.hamcrest.Matchers.containsString("refreshToken=refresh-secret")))
                .andExpect(jsonPath("$.refreshToken").doesNotExist())
                .andExpect(jsonPath("$.accessToken").value("access"));
    }

    @Test
    void demoLoginIsPublicAndSetsTheCookie() throws Exception {
        AuthResponseDto dto = AuthResponseDto.authenticated("access", 900L, "demo-finance@workpay.io", "Demo", "ROLE_FINANCE", "ok");
        dto.setRefreshToken("refresh-demo");
        when(authService.demoLogin("FINANCE")).thenReturn(dto);
        mvc.perform(post("/api/auth/demo-login").contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"FINANCE\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string("Set-Cookie", org.hamcrest.Matchers.containsString("refreshToken=refresh-demo")))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("refresh-demo"))));
    }
}
