package net.javaguides.ems.security;

import net.javaguides.ems.entity.*;
import net.javaguides.ems.repository.*;
import net.javaguides.ems.services.LedgerService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.util.Base64;
import java.time.LocalDateTime;

@Component
public class DataInitializer implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataInitializer.class);

    private final UserRepository userRepository;
    private final EmployeeRepository employeeRepository;
    private final WalletRepository walletRepository;
    private final CorporateCardRepository corporateCardRepository;
    private final LedgerService ledgerService;
    private final PasswordEncoder passwordEncoder;
    private final String adminPassword;
    private final boolean demoEnabled;

    public DataInitializer(
            UserRepository userRepository,
            EmployeeRepository employeeRepository,
            WalletRepository walletRepository,
            CorporateCardRepository corporateCardRepository,
            LedgerService ledgerService,
            PasswordEncoder passwordEncoder,
            @Value("${app.admin.password:}") String adminPassword,
            @Value("${app.demo.enabled:false}") boolean demoEnabled
    ) {
        this.adminPassword = adminPassword;
        this.demoEnabled = demoEnabled;
        this.userRepository = userRepository;
        this.employeeRepository = employeeRepository;
        this.walletRepository = walletRepository;
        this.corporateCardRepository = corporateCardRepository;
        this.ledgerService = ledgerService;
        this.passwordEncoder = passwordEncoder;
    }

    /**
     * Creates the admin when missing, with app.admin.password (ADMIN_PASSWORD) or a random password,
     * and never touches an existing admin. It used to reset the admin to "admin123" on every boot.
     * With app.demo.enabled it also creates one demo account per role; they get random passwords
     * because they are only reachable through POST /api/auth/demo-login.
     */
    public User seedUsers() {
        User admin = userRepository.findByEmail("admin@workpay.io").orElse(null);
        if (admin == null) {
            boolean configured = adminPassword != null && !adminPassword.isBlank();
            admin = newUser("WorkPay System Admin", "admin@workpay.io", "ROLE_ADMIN",
                    configured ? adminPassword : randomSecret());
            if (!configured) {
                log.warn("[SEED] ADMIN_PASSWORD is not set; admin@workpay.io got a random password. Set ADMIN_PASSWORD to sign in as admin.");
            }
        }
        if (demoEnabled) {
            for (String[] demo : new String[][]{
                    {"Demo Admin", "demo-admin@workpay.io", "ROLE_ADMIN"},
                    {"Demo Finance", "demo-finance@workpay.io", "ROLE_FINANCE"},
                    {"Demo Employee", "demo-employee@workpay.io", "ROLE_EMPLOYEE"}}) {
                if (userRepository.findByEmail(demo[1]).isEmpty()) {
                    newUser(demo[0], demo[1], demo[2], randomSecret());
                }
            }
        }
        return admin;
    }

    private User newUser(String name, String email, String role, String rawPassword) {
        User user = new User();
        user.setName(name);
        user.setEmail(email);
        user.setPassword(passwordEncoder.encode(rawPassword));
        user.setRole(role);
        user.setEnabled(true);
        log.info("[SEED] created {} ({})", email, role);
        return userRepository.save(user);
    }

    private static String randomSecret() {
        byte[] bytes = new byte[24];
        new SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** The demo employee owns Alice's compensation wallet, so "only your own wallet" has something to show. */
    private void linkDemoEmployeeWallet() {
        if (!demoEnabled) {
            return;
        }
        userRepository.findByEmail("demo-employee@workpay.io").ifPresent(demo ->
                walletRepository.findByAccountNumber("WAL-EMP-1001").ifPresent(wallet -> {
                    if (wallet.getUser() == null) {
                        wallet.setUser(demo);
                        walletRepository.save(wallet);
                    }
                }));
    }

    @Override
    @Transactional
    public void run(String... args) {
        // 1. Seed the admin (and the demo accounts when demo mode is on)
        User admin = seedUsers();

        // 2. Seed Default Employees if none exist
        Employee emp1 = null;
        Employee emp2 = null;
        if (employeeRepository.count() == 0) {
            emp1 = new Employee(null, "Alice", "Smith", "alice.smith@workpay.io");
            emp2 = new Employee(null, "Bob", "Jones", "bob.jones@workpay.io");
            Employee emp3 = new Employee(null, "Charlie", "Davis", "charlie.davis@workpay.io");
            emp1 = employeeRepository.save(emp1);
            emp2 = employeeRepository.save(emp2);
            employeeRepository.save(emp3);
            log.info("🎉 [SEED] Default employees created");
        } else {
            emp1 = employeeRepository.findAll().get(0);
        }

        // 3. Seed Default Wallets
        if (walletRepository.count() == 0) {
            Wallet treasury = new Wallet();
            treasury.setAccountNumber("WAL-MAIN-TREASURY");
            treasury.setWalletName("WorkPay Corporate Treasury Reserve");
            treasury.setCurrency("USDT");
            treasury.setBalance(new BigDecimal("1000000.0000"));
            treasury.setLockedBalance(BigDecimal.ZERO);
            treasury.setStatus("ACTIVE");
            treasury.setUser(admin);
            treasury = walletRepository.save(treasury);

            Wallet opsPayroll = new Wallet();
            opsPayroll.setAccountNumber("WAL-OPS-PAYROLL");
            opsPayroll.setWalletName("Global Operations & Payroll Pool");
            opsPayroll.setCurrency("USDT");
            opsPayroll.setBalance(new BigDecimal("250000.0000"));
            opsPayroll.setLockedBalance(BigDecimal.ZERO);
            opsPayroll.setStatus("ACTIVE");
            opsPayroll.setUser(admin);
            opsPayroll = walletRepository.save(opsPayroll);

            Wallet empWallet1 = new Wallet();
            empWallet1.setAccountNumber("WAL-EMP-1001");
            empWallet1.setWalletName("Alice Smith - Compensation Wallet");
            empWallet1.setCurrency("USDT");
            empWallet1.setBalance(new BigDecimal("6500.0000"));
            empWallet1.setLockedBalance(BigDecimal.ZERO);
            empWallet1.setStatus("ACTIVE");
            empWallet1.setEmployee(emp1);
            empWallet1 = walletRepository.save(empWallet1);

            Wallet empWallet2 = new Wallet();
            empWallet2.setAccountNumber("WAL-EMP-1002");
            empWallet2.setWalletName("Bob Jones - Compensation Wallet");
            empWallet2.setCurrency("USDT");
            empWallet2.setBalance(new BigDecimal("8200.0000"));
            empWallet2.setLockedBalance(BigDecimal.ZERO);
            empWallet2.setStatus("ACTIVE");
            empWallet2.setEmployee(emp2);
            walletRepository.save(empWallet2);

            // Post initial balancing double-entry ledger journals
            ledgerService.recordDoubleEntry(
                    null,
                    "CAPITAL_INJECTION",
                    "Initial Treasury Liquidity Allocation",
                    treasury,
                    opsPayroll,
                    new BigDecimal("250000.0000")
            );

            log.info("🎉 [SEED] Default wallets and initial balanced ledger journals created");

            // 4. Seed Corporate Cards
            CorporateCard card1 = new CorporateCard();
            card1.setCardNumber("4532 •••• •••• 9821");
            card1.setCardHolderName("Alice Smith");
            card1.setEmployee(emp1);
            card1.setWallet(empWallet1);
            card1.setExpiryMonth(12);
            card1.setExpiryYear(2028);
            card1.setCvvHash(passwordEncoder.encode("382"));
            card1.setCardType("WORKPAY_BLACK_VIRTUAL");
            card1.setCardStatus("ACTIVE");
            card1.setDailyLimit(new BigDecimal("5000.00"));
            card1.setDailySpent(new BigDecimal("350.00"));
            card1.setMonthlyLimit(new BigDecimal("50000.00"));
            card1.setMonthlySpent(new BigDecimal("1200.00"));
            card1.setCreatedAt(LocalDateTime.now().minusDays(10));
            corporateCardRepository.save(card1);

            CorporateCard card2 = new CorporateCard();
            card2.setCardNumber("5214 •••• •••• 4172");
            card2.setCardHolderName("WorkPay Treasury Executive");
            card2.setEmployee(null);
            card2.setWallet(treasury);
            card2.setExpiryMonth(8);
            card2.setExpiryYear(2029);
            card2.setCvvHash(passwordEncoder.encode("889"));
            card2.setCardType("WORKPAY_PLATINUM_DEBIT");
            card2.setCardStatus("ACTIVE");
            card2.setDailyLimit(new BigDecimal("20000.00"));
            card2.setDailySpent(BigDecimal.ZERO);
            card2.setMonthlyLimit(new BigDecimal("200000.00"));
            card2.setMonthlySpent(BigDecimal.ZERO);
            card2.setCreatedAt(LocalDateTime.now().minusDays(5));
            corporateCardRepository.save(card2);

            log.info("🎉 [SEED] Virtual Corporate Cards initialized successfully");
        }

        linkDemoEmployeeWallet();
    }
}
