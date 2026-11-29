package net.javaguides.ems.controllers;

import net.javaguides.ems.dto.PaymentResponseDto;
import net.javaguides.ems.dto.TransferRequestDto;
import net.javaguides.ems.dto.WalletDto;
import net.javaguides.ems.services.WalletService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/wallets")
public class WalletController {

    private final WalletService walletService;

    public WalletController(WalletService walletService) {
        this.walletService = walletService;
    }

    /** ADMIN and FINANCE run payroll for everyone; anyone else only sees and moves their own money. */
    private static boolean isStaff(Authentication auth) {
        return auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()) || "ROLE_FINANCE".equals(a.getAuthority()));
    }

    @GetMapping
    public ResponseEntity<List<WalletDto>> getAllWallets(Authentication auth) {
        return ResponseEntity.ok(isStaff(auth) ? walletService.getAllWallets() : walletService.getWalletsForUser(auth.getName()));
    }

    @GetMapping("/{id}")
    public ResponseEntity<WalletDto> getWalletById(@PathVariable("id") Long id, Authentication auth) {
        if (!isStaff(auth) && !walletService.isOwnedBy(id, auth.getName())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(walletService.getWalletById(id));
    }

    @PostMapping("/transfer")
    public ResponseEntity<PaymentResponseDto> transferFunds(
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestBody TransferRequestDto request,
            Authentication auth
    ) {
        if (!isStaff(auth) && !walletService.isOwnedBy(request.getSourceWalletId(), auth.getName())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        PaymentResponseDto response = walletService.transferFunds(request, idempotencyKey);
        return ResponseEntity.ok(response);
    }
}
