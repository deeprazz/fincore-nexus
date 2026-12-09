package com.fincore.core_banking_services.transaction;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.YearMonth;

@RestController
@RequestMapping("/api/admin/statements")
public class AdminStatementController {

    private final StatementEmailService statementEmailService;

    public AdminStatementController(StatementEmailService statementEmailService) {
        this.statementEmailService = statementEmailService;
    }

    @PostMapping("/month-end")
    public ResponseEntity<StatementEmailService.MonthEndBatchResult> triggerMonthEndStatements(
            @RequestParam(required = false) String month,
            Authentication authentication
    ) {
        YearMonth targetMonth = YearMonth.now();
        if (month != null && !month.isBlank()) {
            try {
                targetMonth = YearMonth.parse(month.trim());
            } catch (Exception ex) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "month must be in YYYY-MM format");
            }
        }
        String actor = authentication != null ? authentication.getName() : "admin";
        StatementEmailService.MonthEndBatchResult result = statementEmailService.dispatchMonthEndStatements(
                targetMonth, "MONTH_END_ADMIN_TRIGGER", false, actor);
        return ResponseEntity.accepted().body(result);
    }
}
