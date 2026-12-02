package it.lumontech.ctd.channel;

/**
 * Tipi di canale:
 * <ul>
 *   <li>PUSH_API: un sistema esterno invia spedizioni alle nostre API /api/v1 con una chiave dedicata al canale.</li>
 *   <li>PULL_API: l'applicazione interroga periodicamente un'API esterna e importa le spedizioni.</li>
 *   <li>EMAIL_PROVIDER: server IMAP/SMTP (es. Aruba, Aruba Business) che gli utenti scelgono per la propria casella.</li>
 * </ul>
 */
public enum ChannelKind { PUSH_API, PULL_API, EMAIL_PROVIDER }
