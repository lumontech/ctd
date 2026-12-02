package it.lumontech.ctd.channel;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Ogni minuto importa le spedizioni dai canali PULL la cui frequenza di interrogazione è scaduta. */
@Component
public class ChannelSyncJob {

    private final ChannelService service;

    public ChannelSyncJob(ChannelService service) {
        this.service = service;
    }

    @Scheduled(fixedDelayString = "PT1M", initialDelayString = "PT45S")
    public void run() {
        service.syncDue();
    }
}
