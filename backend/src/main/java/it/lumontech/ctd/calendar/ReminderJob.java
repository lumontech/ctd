package it.lumontech.ctd.calendar;

import it.lumontech.ctd.tenant.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Component
public class ReminderJob {

    private static final Logger log = LoggerFactory.getLogger(ReminderJob.class);
    private final CalendarService service;

    public ReminderJob(CalendarService service) {
        this.service = service;
    }

    @Scheduled(fixedDelayString = "PT1M", initialDelayString = "PT30S")
    public void run() {
        try {
            int sent = TenantContext.callAs(TenantContext.ROOT, () -> service.sendDueReminders(Instant.now()));
            if (sent > 0) log.info("Inviati {} promemoria calendario", sent);
        } catch (Exception e) {
            log.error("Errore job promemoria", e);
        }
    }
}
