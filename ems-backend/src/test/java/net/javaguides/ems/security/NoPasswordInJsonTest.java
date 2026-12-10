package net.javaguides.ems.security;

import net.javaguides.ems.controllers.PaymentController;
import net.javaguides.ems.entity.PaymentTransaction;
import net.javaguides.ems.entity.User;
import net.javaguides.ems.entity.Wallet;
import net.javaguides.ems.repository.PaymentTransactionRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;

import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Some endpoints return JPA entities, and a transaction reaches a User through its
 * wallets. The password hash must never be part of that JSON: the demo's Finance
 * button is public, so anything a staff endpoint returns is readable by anyone.
 */
@WebMvcTest(controllers = PaymentController.class)
@Import(SecurityConfig.class)
class NoPasswordInJsonTest {

    private static final String HASH = "$2a$10$this-is-a-bcrypt-hash-that-must-not-leak";

    @Autowired private MockMvc mvc;
    @MockitoBean private PaymentTransactionRepository paymentTransactionRepository;
    @MockitoBean private JwtTokenProvider tokenProvider;
    @MockitoBean private CustomUserDetailsService userDetailsService;

    @Test
    void transactionsDoNotExposeTheOwnersPasswordHash() throws Exception {
        User owner = new User(1L, "Alice", "alice@workpay.io", HASH, "ROLE_EMPLOYEE", true);
        Wallet wallet = new Wallet();
        wallet.setId(10L);
        wallet.setAccountNumber("WP-0010");
        wallet.setWalletName("Alice");
        wallet.setCurrency("USDT");
        wallet.setUser(owner);
        PaymentTransaction txn = new PaymentTransaction();
        txn.setTransactionReference("TXN-1");
        txn.setSourceWallet(wallet);
        txn.setTargetWallet(wallet);
        txn.setAmount(new BigDecimal("10.00"));
        when(paymentTransactionRepository.findAllByOrderByCreatedAtDesc()).thenReturn(List.of(txn));

        String token = "token-finance";
        when(tokenProvider.validateToken(token)).thenReturn(true);
        when(tokenProvider.getUsername(token)).thenReturn("f@workpay.io");
        when(userDetailsService.loadUserByUsername("f@workpay.io")).thenReturn(
                org.springframework.security.core.userdetails.User.withUsername("f@workpay.io")
                        .password("unused").authorities("ROLE_FINANCE").build());

        mvc.perform(get("/api/payments/transactions").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                // The owner is still serialised, so this test really reaches the User...
                .andExpect(jsonPath("$[0].sourceWallet.user.email").value("alice@workpay.io"))
                // ...but the hash is not.
                .andExpect(jsonPath("$[0].sourceWallet.user.password").doesNotExist())
                .andExpect(content().string(not(containsString(HASH))));
    }
}
