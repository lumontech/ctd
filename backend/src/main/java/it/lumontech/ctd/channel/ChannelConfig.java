package it.lumontech.ctd.channel;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Configurazione non segreta del canale, salvata come JSON. I campi usati dipendono dal {@link ChannelKind};
 * le credenziali (token, password) sono salvate cifrate a parte.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ChannelConfig {

    // --- PULL_API ---
    public String url;
    /** GET o POST. */
    public String method;
    /** NONE, BEARER, HEADER (chiave in un header personalizzato), BASIC. */
    public String authType;
    /** Nome dell'header per authType=HEADER (es. X-Api-Key). */
    public String authHeader;
    /** Utente per authType=BASIC (la password è la credenziale cifrata). */
    public String username;
    public Map<String, String> headers = new LinkedHashMap<>();
    public String body;
    /** JSON Pointer all'array di elementi nella risposta, es. /data/items. Vuoto = la risposta è l'array. */
    public String itemsPath;

    // --- PUSH_API e PULL_API ---
    /** JSON Pointer dell'identificativo esterno dell'elemento, es. /id. */
    public String externalIdPath;

    // --- EMAIL_PROVIDER ---
    /** ARUBA, ARUBA_BUSINESS, ARUBA_PEC, CUSTOM. */
    public String preset;
    public String imapHost;
    public Integer imapPort;
    /** SSL, STARTTLS, NONE. */
    public String imapSecurity;
    public String smtpHost;
    public Integer smtpPort;
    public String smtpSecurity;
    /** Cartella posta inviata, se il server non la segnala (vuoto = automatico). */
    public String sentFolder;
}
