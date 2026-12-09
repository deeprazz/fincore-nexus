package com.fincore.core_banking_services.transaction;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;

/**
 * Automatically dispatches month-end PDF account statements on the last day of each month.
 */
@Component
public class MonthEndStatementScheduler {

    private static final Logger log = LoggerFactory.getLogger(MonthEndStatementScheduler.class);

    private final StatementEmailService statementEmailService;
    private final ZoneId zoneId;

    public MonthEndStatementScheduler(
            StatementEmailService statementEmailService,
            @Value("${fincore.statements.timezone:Asia/Kolkata}") String timezone
    ) {
        this.statementEmailService = statementEmailService;
        this.zoneId = ZoneId.of(timezone);
    }

    @Scheduled(
            cron = "${fincore.statements.month-end-cron:0 55 23 28-31 * *}",
            zone = "${fincore.statements.timezone:Asia/Kolkata}"
    )
    public void runIfLastDayOfMonth() {
        runForDate(LocalDate.now(zoneId));
    }

    public boolean runForDate(LocalDate date) {
        YearMonth ym = YearMonth.from(date);
        if (!date.equals(ym.atEndOfMonth())) {
            return false;
        }
        log.info("Last day of month detected ({}). Triggering automated month-end statement emails.", date);
        statementEmailService.dispatchMonthEndStatements(ym, "MONTH_END_AUTO", true, "scheduler");
        return true;
    }
}
